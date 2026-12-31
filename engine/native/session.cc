#include "session.h"

#include <rime/algo/algebra.h>
#include <rime/candidate.h>
#include <rime/config.h>
#include <rime/context.h>
#include <rime/dict/prism.h>
#include <rime/dict/table.h>
#include <rime/gear/translator_commons.h>
#include <rime/service.h>

#include <cstdint>
#include <exception>
#include <filesystem>
#include <iterator>
#include <stdexcept>

namespace {
constexpr int kNoKey = 0xffffff;  // XK_VoidSymbol
constexpr std::uintmax_t kPrismSpace = 4 << 20;  // far more than a prism takes

// What to add to the spelling rules for sounds that count as the same, in the order of FuzzyPinyin in RimeEngine.kt.
// "fuzz" halves the weight of a match, so between two words that are about as common the one really typed comes first.
// Each rule also applies to what the rules before it have added. All rules of the first column therefore come before
// those of the second: otherwise n = l and r = l together would make r = n.
constexpr const char* kFuzzy[][2] = {
    {"fuzz/^([zcs])([^h])/$1h$2/", "fuzz/^([zcs])h/$1/"},
    {"fuzz/^l/n/", "fuzz/^n/l/"},
    {"fuzz/^h/f/", "fuzz/^f/h/"},
    {"fuzz/^l/r/", "fuzz/^r/l/"},
    {"fuzz/an$/ang/", "fuzz/ang$/an/"},
    {"fuzz/en$/eng/", "fuzz/eng$/en/"},
    {"fuzz/in$/ing/", "fuzz/ing$/in/"},
};

// The rules are compiled into the prism, a small index from spellings to the syllables of the dictionary. librime
// prefers one in the user directory over the one that comes with the dictionary. Written anew at every start, so that it
// always belongs to the dictionary it is used with: that takes 25 to 50 ms on a computer.
// Throws when a file cannot be read or written.
void BuildPrism(const std::filesystem::path& shared_build, const std::filesystem::path& user_build,
                const std::string& schema_id, unsigned fuzzy) {
  // The file is written through a memory mapping, where running out of space is a signal that ends the process
  if (std::filesystem::space(user_build).available < kPrismSpace) return;
  rime::Config schema;
  if (!schema.LoadFromFile(rime::path(shared_build / (schema_id + ".schema.yaml")))) return;
  std::string name = "rime_ice";
  schema.GetString("translator/prism", &name);
  auto rules = schema.GetList("speller/algebra");
  if (!rules) return;
  size_t position = 0;  // before the abbreviations, so that these also cover the added spellings
  for (size_t column = 0; column < 2; column++) {
    for (size_t i = 0; i < std::size(kFuzzy); i++) {
      if (fuzzy >> i & 1) rules->Insert(position++, rime::New<rime::ConfigValue>(kFuzzy[i][column]));
    }
  }
  rime::Projection projection;
  rime::Table table(rime::path(shared_build / "rime_ice.table.bin"));
  rime::Syllabary syllables;
  if (!projection.Load(rules) || !table.Load() || !table.GetSyllabary(&syllables)) return;
  rime::Script script;
  for (const auto& syllable : syllables) script.AddSyllable(syllable);
  const auto file = user_build / (name + ".prism.bin");
  rime::Prism prism{rime::path(file)};
  if (projection.Apply(&script) && prism.Build(syllables, &script, table.dict_file_checksum()) && prism.Save()) return;
  throw std::runtime_error("cannot write the prism");
}

rime::Context* ContextOf(RimeSessionId id) {
  auto session = rime::Service::instance().GetSession(id);
  return session ? session->context() : nullptr;
}

// In double Pinyin a semicolon can only be the second key of a syllable. Behind a whole one it is punctuation, but
// librime takes it for the beginning of the next. With other spellings librime does the same as this.
bool EndsWithSyllable(rime::Context* context) {
  if (!context || context->composition().empty()) return false;
  const auto& input = context->input();
  size_t letters = 0;
  for (size_t i = input.size(); i > context->composition().back().start && input[i - 1] != '\''; i--) letters++;
  return letters % 2 == 0;
}

void Append(std::string* out, const char* text) {
  if (text) *out += text;
  *out += '\0';
}
}  // namespace

Session* Session::Open(const char* shared_dir, const char* user_dir, const char* schema, unsigned fuzzy) {
  // Holds nothing but a prism, which may be that of another schema or an older dictionary
  const auto user_build = std::filesystem::path(user_dir) / "build";
  std::error_code ignored;
  std::filesystem::remove_all(user_build, ignored);
  std::filesystem::create_directories(user_build, ignored);
  try {
    if (fuzzy) BuildPrism(std::filesystem::path(shared_dir) / "build", user_build, schema, fuzzy);
  } catch (const std::exception&) {
    // Without the prism, for example when the storage is full, everything but the fuzzy sounds still works
    std::filesystem::remove_all(user_build, ignored);
  }

  RimeApi* api = rime_get_api();
  RIME_STRUCT(RimeTraits, traits);
  traits.shared_data_dir = shared_dir;
  traits.user_data_dir = user_dir;
  traits.distribution_name = "Fan's Type";
  traits.distribution_code_name = "fanstype";
  traits.distribution_version = "1";
  traits.app_name = "rime.fanstype";
  traits.min_log_level = 2;
  traits.log_dir = "";
  static bool is_set_up = false;
  if (!is_set_up) api->setup(&traits);
  is_set_up = true;
  api->initialize(&traits);
  RimeSessionId id = api->create_session();
  if (!id || !api->select_schema(id, schema)) return nullptr;
  Session* session = new Session(api, id);
  // A session without its dictionary still exists, but offers nothing except for the user's own phrases: this is longer
  // than any of their shortcuts
  for (char key : std::string("nihaonihaonihao")) session->Process(key);
  bool works = !session->Candidates(0, 1).empty();
  session->Clear();
  if (works) return session;
  delete session;
  return nullptr;
}

Session::~Session() {
  api_->destroy_session(id_);
  api_->finalize();
}

bool Session::Process(int key) {
  if (key == ';' && EndsWithSyllable(ContextOf(id_))) api_->commit_composition(id_);  // librime adds to what is committed
  return api_->process_key(id_, key, 0);
}

void Session::Select(int index) { api_->select_candidate(id_, index); }

bool Session::IsLearned(int index) {
  // The API does not tell where a candidate comes from
  rime::Context* context = ContextOf(id_);
  if (!context || context->composition().empty()) return false;
  auto candidate = context->composition().back().GetCandidateAt(index);
  auto phrase = rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(candidate));
  if (!phrase || phrase->text() != candidate->text()) return false;  // an emoji stands for a word, but is not learned
  if (phrase->type() == "user_table") return false;  // a phrase from custom_phrase.txt, which is only read
  // A word learned as a part of a sentence has no count of its own yet. A completion may be from either dictionary.
  return phrase->type() == "user_phrase" || phrase->entry().commit_count > 0;
}

void Session::Forget(int index) { api_->delete_candidate(id_, index); }

void Session::Commit() { api_->commit_composition(id_); }

void Session::Clear() { api_->clear_composition(id_); }

void Session::SetPrivate(bool is_private) { api_->set_option(id_, "private_mode", is_private); }

void Session::Flush() { Process(kNoKey); }

std::string Session::Output(int count) {
  std::string out;
  RIME_STRUCT(RimeCommit, commit);
  if (api_->get_commit(id_, &commit)) {
    Append(&out, commit.text);
    api_->free_commit(&commit);
  } else {
    Append(&out, nullptr);
  }
  RIME_STRUCT(RimeContext, context);
  if (api_->get_context(id_, &context)) {
    Append(&out, context.composition.preedit);
    api_->free_context(&context);
  } else {
    Append(&out, nullptr);
  }
  return out + Candidates(0, count);
}

std::string Session::Candidates(int from, int count) {
  std::string out;
  RimeCandidateListIterator iterator = {};
  if (count <= 0 || !api_->candidate_list_from_index(id_, &iterator, from)) return out;
  while (count-- > 0 && api_->candidate_list_next(&iterator)) Append(&out, iterator.candidate.text);
  api_->candidate_list_end(&iterator);
  return out;
}
