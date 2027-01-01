#include "mixed.h"

#include "put_in.h"
#include "words.h"

#include <rime/candidate.h>
#include <rime/component.h>
#include <rime/config.h>
#include <rime/context.h>
#include <rime/dict/dictionary.h>
#include <rime/dict/prism.h>
#include <rime/dict/table.h>
#include <rime/engine.h>
#include <rime/filter.h>
#include <rime/registry.h>
#include <rime/schema.h>
#include <rime/segmentation.h>
#include <rime/service.h>

#include <algorithm>
#include <cctype>
#include <deque>
#include <fstream>
#include <iterator>
#include <map>
#include <memory>
#include <sstream>
#include <string>
#include <utility>
#include <vector>

namespace {
// A letter, or else a syllable by its number in the dictionary
struct Part {
  char letter;
  rime::SyllableId syllable;
};

struct Word {
  std::string text, shown;
  std::vector<Part> parts;
};

// Of each line the word, and the Pinyin of its characters behind a tab
std::vector<Word> Load(const rime::Syllabary& syllabary) {
  std::vector<Word> words;
  std::ifstream lines(rime::Service::instance().deployer().shared_data_dir / "mixed.txt");
  for (std::string line; std::getline(lines, line);) {
    const size_t tab = line.find('\t');
    if (tab == std::string::npos) continue;
    Word word{line.substr(0, tab), "", {}};
    std::istringstream pinyin(line.substr(tab + 1));
    for (char c : word.text) {
      const auto byte = static_cast<unsigned char>(c);
      if (byte >= 0x80 && byte < 0xc0) continue;  // goes on with a character
      std::string shown(1, c);
      Part part{c, 0};
      if (byte >= 0xc0) {
        const auto syllable = pinyin >> shown ? syllabary.find(shown) : syllabary.end();
        if (syllable == syllabary.end()) {
          word.parts.clear();
          break;
        }
        part = {0, static_cast<rime::SyllableId>(std::distance(syllabary.begin(), syllable))};
        if (!word.shown.empty()) word.shown += ' ';
      } else if (!word.parts.empty() && !word.parts.back().letter) {
        word.shown += ' ';
      }
      word.shown += shown;
      word.parts.push_back(part);
    }
    if (!word.parts.empty()) words.push_back(std::move(word));
  }
  return words;
}

// Something that was typed, in whatever way of spelling the prism is for
class Typed {
 public:
  Typed(rime::Prism* prism, std::string keys) : prism_(prism), keys_(std::move(keys)) {}

  // Whether all of it is this word. Only whole syllables count: first letters would bring these words up everywhere.
  bool Is(const Word& word, size_t part = 0, size_t at = 0) {
    if (part > 0) at = std::min(keys_.find_first_not_of('\'', at), keys_.size());
    if (part == word.parts.size() || at == keys_.size()) return part == word.parts.size() && at == keys_.size();
    const auto [letter, syllable] = word.parts[part];
    if (letter) {
      const auto small = static_cast<char>(std::tolower(letter));
      const bool is_it = keys_[at] == letter || keys_[at] == small || keys_[at] == KeysFor(std::string(1, small))[0];
      return is_it && Is(word, part + 1, at + 1);
    }
    const auto& ends = EndsOf(at);
    const auto [first, last] = ends.equal_range(syllable);
    return std::any_of(first, last, [&](const auto& end) { return Is(word, part + 1, end.second); });
  }

  // Whether the letters are typed as they are in the word, with a capital among them
  bool HasCapitalsOf(const Word& word) const {
    std::string typed, letters;
    for (char c : keys_) {
      if (IsKey(c)) typed += c;
    }
    for (const auto& part : word.parts) {
      if (IsKey(part.letter)) letters += part.letter;
    }
    return !typed.empty() && typed == letters;
  }

 private:
  // Where the syllables that begin there end
  const std::multimap<rime::SyllableId, size_t>& EndsOf(size_t at) {
    const auto known = ends_.find(at);
    if (known != ends_.end()) return known->second;
    auto& ends = ends_[at];
    std::vector<rime::Prism::Match> matches;
    prism_->CommonPrefixSearch(std::string_view(keys_).substr(at), &matches);
    for (const auto& match : matches) {
      for (auto spelling = prism_->QuerySpelling(match.value); !spelling.exhausted(); spelling.Next()) {
        if (spelling.properties().type <= rime::kFuzzySpelling) ends.emplace(spelling.syllable_id(), at + match.length);
      }
    }
    return ends;
  }

  rime::Prism* const prism_;
  const std::string keys_;
  std::map<size_t, std::multimap<rime::SyllableId, size_t>> ends_;
};

// In front of the filters for emoji and traditional characters, which then do their part for these words as well.
// librime could look them up in a list for each way of spelling, as rime-ice does, but there is none for the user's own.
class MixedFilter : public rime::Filter {
 public:
  explicit MixedFilter(const rime::Ticket& ticket) : Filter(ticket) {
    if (auto* config = engine_->schema()->config()) config->GetInt(name_space_ + "/behind", &behind_);
    auto* dictionaries = dynamic_cast<rime::DictionaryComponent*>(rime::Dictionary::Require("dictionary"));
    if (behind_ < 0 || !dictionaries) return;
    dictionary_.reset(dictionaries->Create(rime::Ticket(engine_, "translator")));  // shares the files of the translator
    rime::Syllabary syllabary;
    if (dictionary_ && dictionary_->Load() && dictionary_->primary_table()->GetSyllabary(&syllabary)) words_ = Load(syllabary);
  }

  bool AppliesToSegment(rime::Segment* segment) override {
    found_.clear();
    is_first_ = false;
    if (words_.empty() || !segment->HasTag("abc")) return false;
    const auto keys = engine_->context()->input().substr(segment->start, segment->end - segment->start);
    Typed typed(dictionary_->prism().get(), keys);
    const bool has_letter_keys = KeysFor("b") != "b";  // where a capital is the name of a key
    for (const auto& word : words_) {
      if (!typed.Is(word)) continue;
      const auto candidate = rime::New<rime::SimpleCandidate>("mixed", segment->start, segment->end, word.text, "", word.shown);
      const bool is_meant = !has_letter_keys && typed.HasCapitalsOf(word);
      is_first_ |= is_meant;
      if (is_meant) {
        found_.push_front(candidate);
      } else {
        found_.push_back(candidate);
      }
    }
    return !found_.empty() || (!has_letter_keys && std::any_of(keys.begin(), keys.end(), [](unsigned char c) { return std::isupper(c); }));
  }

  // Called right after it applies to a segment
  rime::an<rime::Translation> Apply(rime::an<rime::Translation> words, rime::CandidateList*) override {
    if (!found_.empty()) return rime::New<WithOthers>(words, std::move(found_), is_first_ ? 0 : behind_);
    // By first letters they come from the dictionary, such as A面 for Am, and then belong behind an English word
    std::deque<rime::an<rime::Candidate>> short_ones;
    for (; !words->exhausted() && IsFromDictionary(*words->Peek()); words->Next()) short_ones.push_back(words->Peek());
    bool is_english = false;
    if (!short_ones.empty() && !words->exhausted() && words->Peek()->end() == short_ones.front()->end()) {
      const std::string next = words->Peek()->text();
      is_english = std::all_of(next.begin(), next.end(), [](unsigned char c) { return c < 0x80; });
    }
    return rime::New<WithOthers>(words, std::move(short_ones), is_english ? 1 : 0);
  }

 private:
  // One of these words, unless it has been learned
  bool IsFromDictionary(const rime::Candidate& candidate) const {
    return candidate.type() == "phrase" && std::any_of(words_.begin(), words_.end(), [&](const Word& word) { return word.text == candidate.text(); });
  }

  std::unique_ptr<rime::Dictionary> dictionary_;
  std::vector<Word> words_;
  std::deque<rime::an<rime::Candidate>> found_;
  bool is_first_ = false;
  int behind_ = 1;
};
}  // namespace

void RegisterMixed() {
  auto& registry = rime::Registry::instance();
  if (!registry.Find("mixed_filter")) registry.Register("mixed_filter", new rime::Component<MixedFilter>);
}
