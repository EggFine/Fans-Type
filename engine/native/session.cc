#include "session.h"

#include "dates.h"
#include "double_pinyin.h"
#include "mixed.h"
#include "phrases.h"
#include "pins.h"
#include "strokes.h"
#include "words.h"

#include <rime/algo/algebra.h>
#include <rime/algo/dynamics.h>
#include <rime/candidate.h>
#include <rime/config.h>
#include <rime/context.h>
#include <rime/dict/level_db.h>
#include <rime/dict/prism.h>
#include <rime/dict/table.h>
#include <rime/dict/user_db.h>
#include <rime/dict/user_dictionary.h>
#include <rime/gear/translator_commons.h>
#include <rime/schema.h>
#include <rime/service.h>

#include <algorithm>
#include <cctype>
#include <cstdint>
#include <exception>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <set>
#include <sstream>
#include <stdexcept>
#include <utility>

namespace {
// librime does not hand out the database behind the learned words. An explicit instantiation may name a private member.
template <auto kMember>
struct Reveal {
  friend std::shared_ptr<rime::Db> DatabaseOf(const rime::UserDictionary& words) { return words.*kMember; }
};
template struct Reveal<&rime::UserDictionary::db_>;
std::shared_ptr<rime::Db> DatabaseOf(const rime::UserDictionary& words);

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

// What spells a syllable in full Pinyin, by the keys for it in the user's own scheme
rime::Script InPairs(const rime::Script& script, const DoublePinyin& own) {
  rime::Script pairs, others;
  for (const auto& [pinyin, syllables] : script) {
    const auto [keys, more] = own.KeysFor(pinyin);  // the T of T恤 is a syllable as well, and its own key
    if (!keys.empty()) pairs.Merge(keys, rime::SpellingProperties(), syllables);
    for (const auto& other : more) others.Merge(other, rime::SpellingProperties(), syllables);
  }
  for (const auto& [keys, syllables] : others) {
    if (!pairs.count(keys)) pairs.Merge(keys, rime::SpellingProperties(), syllables);
  }
  return pairs;
}

// The rules are compiled into the prism, a small index from spellings to the syllables of the dictionary. librime
// prefers one in the user directory over the one that comes with the dictionary. Written anew at every start, so that it
// always belongs to the dictionary it is used with: that takes 25 to 50 ms on a computer.
// Returns whether there is one now, and throws when a file cannot be read or written.
// own is for the schema that OpenOwn has written: a scheme of the user's own in the place of rules.
bool BuildPrism(const std::filesystem::path& shared_build, const std::filesystem::path& user_build,
                const std::string& schema_id, unsigned fuzzy, const DoublePinyin* own = nullptr) {
  // The file is written through a memory mapping, where running out of space is a signal that ends the process
  if (std::filesystem::space(user_build).available < kPrismSpace) return false;
  rime::Config schema;
  if (!schema.LoadFromFile(rime::path((own ? user_build : shared_build) / (schema_id + ".schema.yaml")))) return false;
  std::string name = "rime_ice";
  schema.GetString("translator/prism", &name);
  auto rules = own ? rime::New<rime::ConfigList>() : schema.GetList("speller/algebra");
  if (!rules) return false;
  size_t position = 0;  // before the abbreviations, so that these also cover the added spellings
  for (size_t column = 0; column < 2; column++) {
    for (size_t i = 0; i < std::size(kFuzzy); i++) {
      if (fuzzy >> i & 1) rules->Insert(position++, rime::New<rime::ConfigValue>(kFuzzy[i][column]));
    }
  }
  rime::Projection projection;
  rime::Table table(rime::path(shared_build / "rime_ice.table.bin"));
  rime::Syllabary syllables;
  if (!projection.Load(rules) || !table.Load() || !table.GetSyllabary(&syllables)) return false;
  rime::Script script;
  for (const auto& syllable : syllables) script.AddSyllable(syllable);
  bool is_spelled = projection.Apply(&script);
  if (own) {
    script = InPairs(script, *own);
    is_spelled = !script.empty();
  }
  const auto file = user_build / (name + ".prism.bin");
  rime::Prism prism{rime::path(file)};
  if (is_spelled && prism.Build(syllables, &script, table.dict_file_checksum()) && prism.Save()) return true;
  throw std::runtime_error("cannot write the prism");
}

// Where there are several letters on a key: the name of the key for each letter from a to z, as the rules in the schema have it
std::string KeyNames(const std::string& schema) {
  if (schema == "fanstype_nine") return "AAADDDGGGJJJMMMPPPPTTTWWWW";
  if (schema == "fanstype_fourteen") return "ABCDEDGGUJJLMBOOQEATUCQZTZ";
  return "";
}

// A schema and a prism for the user's own scheme, both written anew at every start. Returns whether that has worked.
constexpr const char* kOwn = "fanstype_custom";
bool OpenOwn(const std::filesystem::path& shared_build, const std::filesystem::path& user_build, const std::string& scheme, unsigned fuzzy) {
  const DoublePinyin own(scheme);
  rime::Config schema;
  // Everything else is as in the schemes that come with the app, of which only some type a semicolon
  const auto like = shared_build / (own.HasSemicolon() ? "fanstype_mspy.schema.yaml" : "fanstype_flypy.schema.yaml");
  if (!schema.LoadFromFile(rime::path(like))) return false;
  schema.SetString("schema/schema_id", kOwn);
  schema.SetString("translator/prism", kOwn);
  // The Pinyin of a candidate as its comment, as on nine keys: the rules to show what is typed are for the other scheme
  schema.SetInt("translator/spelling_hints", 100);
  schema.SetBool("translator/always_show_comments", true);
  schema.SetItem("translator/comment_format", rime::New<rime::ConfigList>());
  schema.SetItem("translator/preedit_format", rime::New<rime::ConfigList>());
  return schema.SaveToFile(rime::path(user_build / (std::string(kOwn) + ".schema.yaml"))) &&
         BuildPrism(shared_build, user_build, kOwn, fuzzy, &own);
}

constexpr int kBackSpace = 0xff08;
constexpr int kLikely = 30;  // candidates, to look at their Pinyin
constexpr size_t kMostReadings = 24;
constexpr size_t kLongestSyllable = 6;
constexpr size_t kMostShort = 4;  // syllables of which some are only first letters, as in the schema

// Without those that data/fanstype_nine.schema.yaml erases
std::set<std::string> SyllablesOf(const std::filesystem::path& shared_build) {
  rime::Table table(rime::path(shared_build / "rime_ice.table.bin"));
  rime::Syllabary all;
  std::set<std::string> syllables;
  if (!table.Load() || !table.GetSyllabary(&all)) return syllables;
  for (const auto& syllable : all) {
    if (!IsKey(syllable[0])) syllables.insert(syllable);  // the T of T恤
  }
  for (const char* sound : {"hm", "m", "n", "ng"}) syllables.erase(sound);
  return syllables;
}

// What syllables begin with, where that is not a syllable itself: they may be abbreviated to it
std::set<std::string> InitialsOf(const std::set<std::string>& syllables) {
  std::set<std::string> initials;
  for (const auto& syllable : syllables) {
    for (size_t length : {1, 2}) {
      const auto initial = syllable.substr(0, length);
      if ((length == 1 || initial.back() == 'h') && !syllables.count(initial)) initials.insert(initial);
    }
  }
  return initials;
}

std::map<std::string, std::vector<std::string>> ByKeys(const std::set<std::string>& readings) {
  std::map<std::string, std::vector<std::string>> all;
  for (const auto& reading : readings) all[KeysFor(reading)].push_back(reading);
  return all;
}

rime::Context* ContextOf(RimeSessionId id) {
  auto session = rime::Service::instance().GetSession(id);
  return session ? session->context() : nullptr;
}

// The phrase behind a candidate, unless that is one from custom_phrase.txt, which has no Pinyin
rime::an<rime::Phrase> PinyinPhrase(const rime::an<rime::Candidate>& candidate) {
  auto phrase = rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(candidate));
  return phrase && phrase->type() != "user_table" ? phrase : nullptr;
}

std::vector<std::string> SplitAtDelimiters(const std::string& text) {
  std::vector<std::string> parts(1);
  for (char c : text) {
    if (c != ' ' && c != '\'') {
      parts.back() += c;
    } else if (!parts.back().empty()) {
      parts.emplace_back();
    }
  }
  if (parts.back().empty()) parts.pop_back();
  return parts;
}

// Where the first key is in the part of the input that is still open, or npos
size_t OpenKey(rime::Context* context) {
  if (!context || context->composition().empty()) return std::string::npos;
  const auto& input = context->input();
  const auto start = input.begin() + std::min(context->composition().back().start, input.size());
  const auto key = std::find_if(start, input.end(), IsKey);
  return key == input.end() ? std::string::npos : key - input.begin();
}

// In double Pinyin a semicolon can only be the second key of a syllable. Behind a whole one it is punctuation, but
// librime takes it for the beginning of the next. With other spellings librime does the same as this. A capital is whole by
// itself, as in T恤.
bool EndsWithSyllable(rime::Context* context) {
  if (!context || context->composition().empty()) return false;
  const auto& input = context->input();
  size_t letters = 0;
  for (size_t i = input.size(); i > context->composition().back().start && input[i - 1] != '\''; i--) letters += IsKey(input[i - 1]) ? 2 : 1;
  return letters % 2 == 0;
}

constexpr size_t kLongestCode = 4;  // in Wubi

// Of the phrases in custom_phrase.txt, those that go on behind a whole code
std::set<std::string> LongShortcuts(const std::filesystem::path& user_dir) {
  std::set<std::string> shortcuts;
  std::ifstream phrases(user_dir / "custom_phrase.txt");
  for (std::string line; std::getline(phrases, line);) {
    const size_t start = line.find('\t') + 1, end = line.find('\t', start);
    if (start > 0 && end != std::string::npos && end - start > kLongestCode) shortcuts.insert(line.substr(start, end - start));
  }
  return shortcuts;
}

// What is typed and not settled yet
std::string OpenInput(rime::Context* context) {
  if (!context || context->composition().empty()) return "";
  return context->input().substr(std::min(context->composition().back().start, context->input().size()));
}

bool HasCandidate(rime::Context* context, size_t index) {
  return context && !context->composition().empty() && context->composition().back().GetCandidateAt(index);
}

bool IsTone(int key) { return key >= '2' && key <= '5'; }  // in fanstype_zhuyin

// Not the delimiter, which is a part of the word
bool IsPunctuation(int key) { return key > ' ' && key < 0x7f && key != '\'' && !std::isalnum(key); }

void Append(std::string* out, const char* text) {
  if (text) *out += text;
  *out += '\0';
}

constexpr const char* kLearned = "rime_ice";  // where every schema keeps the learned words
constexpr char kMeta = '\x01';                // begins the keys in there that are no words
constexpr const char* kTick = "/tick";
constexpr rime::TickCount kMostChosen = 1000000000000;  // more than anyone could type, as in LearnedWords.kt

// Adds the words of a snapshot from Session::Words, all of them or none. How much a word counts fades with every word
// chosen after it, and the tick is the number of these. librime's UserDbMerger goes on from the higher one of the two:
// after a year of typing on another phone, the words learned here would count as not used for a year, or not at all.
// This moves the ticks of the words as well, so that all keep their age.
void Merge(rime::LevelDb* db, std::istream& snapshot) {
  std::map<std::string, rime::UserDbValue> words;
  rime::TickCount here = 0, there = 0;
  auto number = [](const std::string& text) { return std::strtoull(text.c_str(), nullptr, 10); };
  for (std::string line; std::getline(snapshot, line);) {
    const size_t end = line.rfind('\t');
    if (end == std::string::npos) continue;
    const auto key = line.substr(0, end), value = line.substr(end + 1);
    if (key == std::string("#@") + kTick) there = number(value);
    rime::UserDbValue word;
    if (key.find(" \t") == std::string::npos || !word.Unpack(value) || word.tick < 1 || word.tick > there) continue;
    words[key] = word;
  }
  if (words.empty() || there > kMostChosen) return;
  std::string value;
  if (db->MetaFetch(kTick, &value)) here = number(value);
  const auto now = std::max(here, there);
  // All at once: to look up a word during the transaction, librime goes through everything written in it so far
  std::map<std::string, rime::UserDbValue> known;
  const auto records = db->QueryAll();
  for (std::string key; records && records->GetNextRecord(&key, &value);) known.emplace(key, value);
  if (!records || records->failed() || !db->BeginTransaction()) return;
  for (auto& [key, word] : known) {
    if (now == here) break;
    word.tick += now - here;
    db->Update(key, word.Pack());
  }
  auto weight = [&](const rime::UserDbValue& word) { return rime::algo::formula_d(0, now, word.dee, word.tick); };
  for (auto& [key, word] : words) {
    word.tick += now - there;
    if (const auto found = known.find(key); found != known.end()) {
      const auto& old = found->second;
      const bool adds = std::abs(word.commits) > std::abs(old.commits) || weight(word) > weight(old);
      // Below zero for a word that was forgotten. Learned in one place and forgotten in the other, it stays as it is here.
      if (!adds || (old.commits < 0) != (word.commits < 0)) continue;
      if (std::abs(old.commits) > std::abs(word.commits)) word.commits = old.commits;
      word.dee = std::max(weight(old), weight(word));
      word.tick = now;
    }
    db->Update(key, word.Pack());
  }
  db->MetaUpdate(kTick, std::to_string(now));
  db->CommitTransaction();
}

// The snapshots that the app has put into this directory. Only while no session has the words open.
void MergeAll(const std::filesystem::path& directory) {
  std::error_code ignored;
  std::vector<std::filesystem::path> files;
  for (const auto& entry : std::filesystem::directory_iterator(directory, ignored)) files.push_back(entry.path());
  if (files.empty()) return;
  const std::unique_ptr<rime::Db> db(rime::UserDb::Require("userdb")->Create(kLearned));
  auto* words = dynamic_cast<rime::LevelDb*>(db.get());
  if (!words || !words->Open()) return;
  for (const auto& file : files) {
    std::ifstream snapshot(file);
    // It can still be read. If it could end the process, it must not do so at every start.
    std::filesystem::remove(file, ignored);
    Merge(words, snapshot);
  }
}
}  // namespace

Session* Session::Open(const char* shared_dir, const char* user_dir, const char* schema, unsigned fuzzy, const char* scheme) {
  // Holds nothing but a prism and its schema, which may be those of another way of typing or an older dictionary
  const auto shared_build = std::filesystem::path(shared_dir) / "build";
  const auto user_build = std::filesystem::path(user_dir) / "build";
  std::error_code ignored;
  std::filesystem::remove_all(user_build, ignored);
  std::filesystem::create_directories(user_build, ignored);
  const bool is_own = std::string(schema) == kOwn;
  bool is_built = false;
  try {
    if (is_own) {
      is_built = OpenOwn(shared_build, user_build, scheme, fuzzy);
    } else if (fuzzy) {
      is_built = BuildPrism(shared_build, user_build, schema, fuzzy);
    }
  } catch (const std::exception&) {
    // Without the prism, for example when the storage is full, everything but the fuzzy sounds still works
  }
  if (!is_built && (is_own || fuzzy)) std::filesystem::remove_all(user_build, ignored);
  if (is_own && !is_built) schema = "fanstype";  // better full Pinyin than nothing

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
  RegisterDates();
  RegisterMixed();
  RegisterPhrases();
  RegisterPins();
  RegisterStrokes();
  MergeAll(std::filesystem::path(user_dir) / "import");
  RimeSessionId id = api->create_session();
  if (!id || !api->select_schema(id, schema)) return nullptr;
  Session* session = new Session(api, id);
  if (auto* component = dynamic_cast<rime::UserDictionaryComponent*>(rime::UserDictionary::Require("user_dictionary"))) {
    const std::unique_ptr<rime::UserDictionary> words(component->Create(kLearned, "userdb"));  // shares its database
    words->Load();  // for the schemas that do not use them, or they could not be exported
    session->words_ = std::dynamic_pointer_cast<rime::LevelDb>(DatabaseOf(*words));
  }
  const auto names = KeyNames(schema);
  session->is_own_ = is_own && is_built;
  SetSpelling(names, session->is_own_);
  if (!names.empty()) {
    const auto syllables = SyllablesOf(shared_build);
    session->syllables_ = ByKeys(syllables);
    session->initials_ = ByKeys(InitialsOf(syllables));
  }
  // A session without its dictionary still exists, but offers nothing except for the user's own phrases
  std::string probe = "nihaonihaonihao";
  session->is_wubi_ = std::string(schema) == "fanstype_wubi";
  const auto loaded = rime::Service::instance().GetSession(id);
  if (loaded->schema()) {
    std::string delimiter;
    loaded->schema()->config()->GetString("speller/alphabet", &session->alphabet_);
    loaded->schema()->config()->GetString("speller/delimiter", &delimiter);
    session->alphabet_ += delimiter;
  }
  session->has_tones_ = std::string(schema) == "fanstype_zhuyin";
  if (std::string(schema) == "fanstype_stroke") probe = "hs";
  if (session->is_wubi_) probe = "gg";  // a fifth letter would commit it
  if (session->has_tones_) probe = "nihOnihO";
  if (session->is_wubi_) session->long_shortcuts_ = LongShortcuts(user_dir);
  for (char key : probe) session->Process(key);
  bool works = false;
  const rime::Context* context = ContextOf(id);
  for (size_t i = 0; context && !context->composition().empty() && !works; i++) {
    const auto candidate = context->composition().back().GetCandidateAt(i);
    if (!candidate) break;
    works = rime::Candidate::GetGenuineCandidate(candidate)->type() != "user_table";
  }
  session->Clear();
  if (works) return session;
  delete session;
  return nullptr;
}

Session::~Session() {
  words_.reset();
  api_->destroy_session(id_);
  api_->finalize();
}

// Whether a code in Wubi may have more letters than usual: for a phrase of the user's own, or a character by its Pinyin
bool Session::GoesOn(const std::string& code) {
  const auto longer = long_shortcuts_.lower_bound(code);
  return code[0] == 'z' || (longer != long_shortcuts_.end() && longer->compare(0, code.size(), code) == 0);
}

// Whether the next letter in Wubi begins another code
bool Session::IsWhole(const std::string& code, int key) {
  return code.size() >= kLongestCode && !GoesOn(code + static_cast<char>(key));
}

bool Session::Ends(int key) {
  if (alphabet_.find(static_cast<char>(key)) == std::string::npos || (!syllables_.empty() && IsPunctuation(key))) return true;
  rime::Context* context = ContextOf(id_);
  if (key == ';') return EndsWithSyllable(context);
  return is_wubi_ && IsWhole(OpenInput(context), key);
}

bool Session::Process(int key) {
  std::string before_pick;
  before_pick.swap(before_pick_);
  rime::Context* context = ContextOf(id_);
  const bool is_open = context && !context->composition().empty();
  if (is_open && !syllables_.empty()) {
    if (key == kBackSpace && !before_pick.empty()) {
      context->set_input(before_pick);
      return true;
    }
    // The delimiter behind a picked syllable goes together with its last letter
    const auto& input = context->input();
    if (key == kBackSpace && input.size() > 1 && input.back() == '\'' && std::islower(input[input.size() - 2]) &&
        context->composition().back().status < rime::Segment::kSelected) {
      api_->process_key(id_, key, 0);
    }
  }
  // librime adds to what is committed. On nine keys it would drop what the candidate leaves over.
  if (is_open && (syllables_.empty() ? key == ';' && EndsWithSyllable(context) : IsPunctuation(key))) Commit();
  // Another tone takes the place of the one before it. A Backspace could take back a choice instead.
  if (has_tones_ && is_open && IsTone(key) && !context->input().empty() && IsTone(context->input().back())) {
    context->set_input(context->input().substr(0, context->input().size() - 1) + static_cast<char>(key));
    return true;
  }
  // The speller of librime can commit whole codes as well, but would do so in the middle of a longer shortcut
  const bool is_letter = is_wubi_ && key >= 'a' && key <= 'z';
  if (is_letter && is_open) {
    if (IsWhole(OpenInput(context), key) && HasCandidate(context, 0)) Commit();
  }
  const bool is_used = api_->process_key(id_, key, 0);
  if (is_letter) {
    const auto code = OpenInput(context);
    if (code.size() == kLongestCode && !GoesOn(code) && HasCandidate(context, 0) && !HasCandidate(context, 1)) Commit();
  }
  // Going back to a word that was chosen, librime keeps the choice, but the keyboard shows the first one as chosen
  if (key == kBackSpace && context && !context->composition().empty()) {
    auto& segment = context->composition().back();
    if (segment.status < rime::Segment::kSelected) segment.selected_index = 0;
  }
  return is_used;
}

void Session::Select(int index) {
  before_pick_.clear();
  api_->select_candidate(id_, index);
}

bool Session::IsLearned(int index) {
  // The API does not tell where a candidate comes from
  rime::Context* context = ContextOf(id_);
  if (!context || context->composition().empty()) return false;
  const auto word = WordOf(context->composition().back().GetCandidateAt(index));
  // A word learned as a part of a sentence has no count of its own yet. A completion may be from either dictionary.
  return word && (word->type() == "user_phrase" || word->entry().commit_count > 0);
}

void Session::Forget(int index) { api_->delete_candidate(id_, index); }

std::string Session::PinAt(int index) {
  const rime::Context* context = ContextOf(id_);
  if (!context || context->composition().empty()) return "";
  const auto pin = PinFor(context->composition().back(), index);
  std::string out;
  if (pin.text.empty()) return out;
  Append(&out, pin.pinyin.c_str());
  Append(&out, pin.text.c_str());
  return out;
}

void Session::SetPins(const std::vector<std::string>& pins) {
  std::vector<Pin> all;
  for (size_t i = 0; i + 1 < pins.size(); i += 2) all.push_back({pins[i], pins[i + 1]});
  ::SetPins(all);
  before_pick_.clear();
  if (rime::Context* context = ContextOf(id_)) context->RefreshNonConfirmedComposition();
}

// The end of what librime can spell from there on, found in the same way as its Syllabifier does: with whole syllables as
// far as they go, and then the beginning of one if that takes all the rest
size_t Session::Reach(size_t from) {
  const auto& input = ContextOf(id_)->input();
  std::set<size_t> ends{from};
  for (auto end = ends.begin(); end != ends.end(); ++end) {
    for (size_t count = 1; count <= kLongestSyllable && *end + count <= input.size(); count++) {
      if (!syllables_.count(input.substr(*end, count))) continue;
      ends.insert(std::min(input.find_first_not_of('\'', *end + count), input.size()));
    }
  }
  const auto rest = input.substr(*ends.rbegin());
  const auto longer = syllables_.lower_bound(rest);
  const bool is_beginning = longer != syllables_.end() && longer->first.compare(0, rest.size(), rest) == 0;
  return is_beginning ? input.size() : *ends.rbegin();
}

std::vector<std::string> Session::Readings() {
  std::vector<std::string> readings;
  rime::Context* context = syllables_.empty() ? nullptr : ContextOf(id_);
  const size_t at = OpenKey(context);
  if (at == std::string::npos) return readings;
  const auto& input = context->input();
  size_t length = 0;
  while (at + length < input.size() && IsKey(input[at + length])) length++;
  const auto keys = input.substr(at, length);
  auto& segment = context->composition().back();
  const size_t picked = SplitAtDelimiters(input.substr(segment.start, at - segment.start)).size();
  // How far the input can be spelled behind a reading of that many letters
  std::map<size_t, size_t> reached;
  auto reach = [&](size_t letters) {
    const auto known = reached.find(letters);
    if (known != reached.end()) return known->second;
    const size_t from = input.find_first_not_of('\'', at + letters);
    const bool is_short = picked + 1 + std::count_if(input.begin() + at + letters, input.end(), IsKey) <= kMostShort;
    return reached[letters] = from == std::string::npos || is_short ? input.size() : Reach(from);
  };
  // Nothing is offered that would leave over more keys than the best of the whole syllables, or of the first letters if
  // no syllable fits
  size_t wanted = 0;
  for (const auto* all : {&syllables_, &initials_}) {
    for (size_t count = 1; wanted < input.size() && count <= keys.size(); count++) {
      if (all->count(keys.substr(0, count))) wanted = std::max(wanted, reach(count));
    }
    if (wanted > 0) break;
  }
  auto add = [&](const std::string& reading) {
    const auto is_in = [&](const std::map<std::string, std::vector<std::string>>& all) {
      const auto found = all.find(keys.substr(0, reading.size()));
      return found != all.end() && std::find(found->second.begin(), found->second.end(), reading) != found->second.end();
    };
    if ((!is_in(syllables_) && !is_in(initials_)) || reach(reading.size()) < wanted) return;
    if (readings.size() < kMostReadings && std::find(readings.begin(), readings.end(), reading) == readings.end()) {
      readings.push_back(reading);
    }
  };
  for (int i = 0; i < kLikely; i++) {
    const auto candidate = segment.GetCandidateAt(i);
    if (!candidate) break;
    const auto phrase = PinyinPhrase(candidate);
    if (!phrase) continue;
    const auto parts = SplitAtDelimiters(SpellOut(phrase->preedit(), phrase->comment()));
    if (picked >= parts.size()) continue;
    add(parts[picked]);
  }
  for (size_t count = keys.size(); count > 0; count--) {
    for (const auto* all : {&syllables_, &initials_}) {
      const auto found = all->find(keys.substr(0, count));
      if (found == all->end()) continue;
      for (const auto& reading : found->second) add(reading);
    }
  }
  return readings;
}

void Session::PickReading(int index) {
  const auto readings = Readings();
  if (index < 0 || static_cast<size_t>(index) >= readings.size()) return;
  rime::Context* context = ContextOf(id_);
  auto input = context->input();
  const auto& reading = readings[index];
  const size_t at = OpenKey(context), end = at + reading.size();
  const bool has_delimiter = end < input.size() && input[end] == '\'';
  before_pick_ = input;
  context->set_input(input.replace(at, reading.size(), has_delimiter ? reading : reading + "'"));
}

// The first candidate says how the keys read, and librime shows what that candidate has for them
void Session::ShowPinyin() {
  rime::Context* context = ContextOf(id_);
  if (!context || context->composition().empty()) return;
  auto& segment = context->composition().back();
  const auto first = segment.GetCandidateAt(0);
  const auto shown = rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(first));
  if (!shown) return;
  for (int i = 0; i < kLikely; i++) {
    const auto candidate = segment.GetCandidateAt(i);
    if (!candidate) return;
    const auto phrase = PinyinPhrase(candidate);
    if (!phrase || phrase->end() != first->end()) continue;
    shown->set_preedit(SpellOut(phrase->preedit(), phrase->comment()));
    if (is_own_) shown->set_comment("");  // or it would be spelled out again, with zh taken for two keys
    return;
  }
}

void Session::Commit() {
  std::string rest;
  rime::Context* context = syllables_.empty() ? nullptr : ContextOf(id_);
  if (context && !context->composition().empty()) {
    // librime would commit what the candidate leaves over as it is in the input, by the names of the keys
    const auto candidate = context->composition().back().GetSelectedCandidate();
    const size_t end = candidate ? candidate->end() : context->composition().back().start;
    if (end < context->input().size()) {
      for (char c : context->input().substr(end)) {
        if (c != '\'') rest += static_cast<char>(std::tolower(c));
      }
      if (candidate) context->ConfirmCurrentSelection();  // or fewer keys could bring another to the front
      context->set_input(context->input().substr(0, end));
    }
  }
  api_->commit_composition(id_);
  committed_ += TakeCommit() + rest;
}

std::string Session::TakeCommit() {
  std::string text;
  RIME_STRUCT(RimeCommit, commit);
  if (api_->get_commit(id_, &commit)) {
    if (commit.text) text = commit.text;
    api_->free_commit(&commit);
  }
  return text;
}

void Session::Clear() {
  before_pick_.clear();
  committed_.clear();
  api_->clear_composition(id_);
}

void Session::SetPrivate(bool is_private) { api_->set_option(id_, "private_mode", is_private); }

void Session::SetTraditional(bool is_traditional) {
  if (is_traditional == static_cast<bool>(api_->get_option(id_, "traditional"))) return;
  api_->set_option(id_, "traditional", is_traditional);
  const rime::Context* context = ContextOf(id_);
  if (!is_traditional || !context || !context->composition().empty()) return;
  // The first word loads the characters, which takes as long as dozens of keys: better now than while typing
  Process('n');
  Candidates(0, 1);
  Clear();
}

void Session::Flush() { Process(kNoKey); }

std::string Session::Words() {
  // From the database itself, which any thread may read. The cache in front of it is made for one.
  const auto records = words_ && words_->loaded() ? words_->rime::LevelDb::Query("") : nullptr;
  if (!records) return "";
  std::string out = "# Rime user dictionary\n";
  for (std::string key, value; records->GetNextRecord(&key, &value);) {
    out += key[0] == kMeta ? "#@" + key.substr(1) : key;
    out += '\t' + value + '\n';
  }
  return records->failed() ? "" : out;
}

std::string Session::Output(int count) {
  if (!syllables_.empty() || is_own_) ShowPinyin();
  std::string out;
  Append(&out, (committed_ + TakeCommit()).c_str());
  committed_.clear();
  RIME_STRUCT(RimeContext, context);
  if (api_->get_context(id_, &context)) {
    Append(&out, context.composition.preedit);
    api_->free_context(&context);
  } else {
    Append(&out, nullptr);
  }
  return out + Candidates(0, count);
}

std::string Session::ReadingList() {
  std::string out;
  for (const auto& reading : Readings()) Append(&out, reading.c_str());
  return out;
}

std::string Session::Candidates(int from, int count) {
  std::string out;
  RimeCandidateListIterator iterator = {};
  if (count <= 0 || !api_->candidate_list_from_index(id_, &iterator, from)) return out;
  while (count-- > 0 && api_->candidate_list_next(&iterator)) Append(&out, iterator.candidate.text);
  api_->candidate_list_end(&iterator);
  return out;
}
