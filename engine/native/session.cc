#include "session.h"

#include <rime/algo/algebra.h>
#include <rime/config.h>
#include <rime/dict/prism.h>
#include <rime/dict/table.h>

#include <filesystem>
#include <iterator>

namespace {
constexpr int kNoKey = 0xffffff;  // XK_VoidSymbol

// What to add to the spelling rules for sounds that count as the same. "fuzz" ranks these below what was really typed.
// In the order of FuzzyPinyin in RimeEngine.kt.
constexpr const char* kFuzzy[][2] = {
    {"fuzz/^([zcs])h/$1/", "fuzz/^([zcs])([^h])/$1h$2/"},
    {"fuzz/^n/l/", "fuzz/^l/n/"},
    {"fuzz/^f/h/", "fuzz/^h/f/"},
    {"fuzz/^r/l/", "fuzz/^l/r/"},
    {"fuzz/ang$/an/", "fuzz/an$/ang/"},
    {"fuzz/eng$/en/", "fuzz/en$/eng/"},
    {"fuzz/ing$/in/", "fuzz/in$/ing/"},
};

// The rules are compiled into the prism, a small index from spellings to the syllables of the dictionary. librime
// prefers one in the user directory over the one that comes with the dictionary. Written anew at every start, so that it
// always belongs to the dictionary it is used with: that takes 25 to 50 ms on a computer.
bool BuildPrism(const std::filesystem::path& shared_build, const std::filesystem::path& file, unsigned fuzzy) {
  rime::Config schema;
  if (!schema.LoadFromFile(rime::path(shared_build / "fanstype.schema.yaml"))) return false;
  auto rules = schema.GetList("speller/algebra");
  if (!rules) return false;
  size_t position = 0;  // before the abbreviations, so that these also cover the added spellings
  for (size_t i = 0; i < std::size(kFuzzy); i++) {
    if (!(fuzzy >> i & 1)) continue;
    for (const char* rule : kFuzzy[i]) rules->Insert(position++, rime::New<rime::ConfigValue>(rule));
  }
  rime::Projection projection;
  rime::Table table(rime::path(shared_build / "rime_ice.table.bin"));
  rime::Syllabary syllables;
  if (!projection.Load(rules) || !table.Load() || !table.GetSyllabary(&syllables)) return false;
  rime::Script script;
  for (const auto& syllable : syllables) script.AddSyllable(syllable);
  rime::Prism prism{rime::path(file)};
  return projection.Apply(&script) && prism.Build(syllables, &script, table.dict_file_checksum()) && prism.Save();
}

void Append(std::string* out, const char* text) {
  if (text) *out += text;
  *out += '\0';
}
}  // namespace

Session* Session::Open(const char* shared_dir, const char* user_dir, unsigned fuzzy) {
  const auto prism = std::filesystem::path(user_dir) / "build" / "rime_ice.prism.bin";
  std::error_code ignored;
  std::filesystem::create_directories(prism.parent_path(), ignored);
  // Without the prism, for example when the storage is full, everything but the fuzzy sounds still works
  if (!fuzzy || !BuildPrism(std::filesystem::path(shared_dir) / "build", prism, fuzzy)) {
    std::filesystem::remove(prism, ignored);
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
  if (!id) return nullptr;
  Session* session = new Session(api, id);
  // A session without its dictionary still exists, but offers nothing
  for (char key : {'n', 'i'}) session->Process(key);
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

bool Session::Process(int key) { return api_->process_key(id_, key, 0); }

void Session::Select(int index) { api_->select_candidate(id_, index); }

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
