#include "pins.h"

#include "words.h"

#include <rime/component.h>
#include <rime/context.h>
#include <rime/engine.h>
#include <rime/filter.h>
#include <rime/registry.h>
#include <rime/translation.h>

#include <algorithm>
#include <deque>
#include <map>
#include <set>
#include <utility>

namespace {
constexpr size_t kNear = 40;        // about as many as are shown at first
constexpr size_t kFarthest = 1000;  // further down nobody has found a word to fix, and a single letter has 20,000 candidates

std::vector<Pin> pins;
std::vector<std::string> letters;  // of each of them

// Without the marks between syllables, which the user may have typed or not
std::string LettersOf(const std::string& pinyin) {
  std::string letters;
  for (char c : pinyin) {
    if (c != ' ' && c != '\'') letters += c;
  }
  return letters;
}

bool IsInPinyin(char c) { return c == ' ' || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'); }

// What was typed for a word. In double Pinyin librime shows it in full, and on nine keys it is in the comment. So it is in
// Zhuyin, whose signs are all the shown text has.
std::string PinyinOf(const rime::an<rime::Phrase>& word) {
  const auto typed = word->preedit(), comment = word->comment();
  const bool is_pinyin = !comment.empty() && std::all_of(comment.begin(), comment.end(), IsInPinyin);
  if (is_pinyin && !typed.empty() && typed[0] & 0x80) return comment;
  return is_pinyin ? SpellOut(typed, comment) : typed;
}

bool Moves(const Pin& pin, const rime::an<rime::Candidate>& candidate) {
  const auto word = WordOf(candidate);
  const bool is_same = word && (candidate->text() == pin.text || word->text() == pin.text);
  return is_same && LettersOf(PinyinOf(word)) == LettersOf(pin.pinyin);
}

// The candidates as they are, but among those for the same letters the pinned ones come first. These are first of all the
// candidates for everything that was typed, and then those for less and less of it.
class WithPins : public rime::Translation {
 public:
  WithPins(rime::an<rime::Translation> words, const std::string& input) : words_(words), input_(input) { Update(); }

  bool Next() override {
    if (exhausted()) return false;
    if (ahead_.empty()) {
      words_->Next();
    } else {
      ahead_.pop_front();
    }
    Update();
    return true;
  }

  rime::an<rime::Candidate> Peek() override {
    if (exhausted()) return nullptr;
    return ahead_.empty() ? words_->Peek() : ahead_.front();
  }

 private:
  void Update() {
    if (ahead_.empty() && !words_->exhausted()) {
      const auto next = words_->Peek();
      if (next && next->end() != end_) {
        end_ = next->end();
        LookAhead(next->start());
      }
    }
    set_exhausted(ahead_.empty() && words_->exhausted());
  }

  // Goes through the candidates for the same letters until all their pins are found. Most of the time there are none. One is
  // missing when it was fixed in traditional characters and these are off now.
  void LookAhead(size_t start) {
    const auto typed = LettersOf(input_.substr(start, end_ - start));
    const bool has_keys = std::any_of(typed.begin(), typed.end(), IsKey);
    std::set<size_t> missing;
    for (size_t i = 0; i < pins.size(); i++) {
      if (letters[i] == typed || (has_keys && KeysFor(letters[i]) == KeysFor(typed))) missing.insert(i);
    }
    std::map<size_t, rime::an<rime::Candidate>> found;
    std::string shown;
    for (size_t seen = 0; !words_->exhausted() && seen < (missing.empty() ? kNear : kFarthest); words_->Next(), seen++) {
      const auto candidate = words_->Peek();
      if (!candidate || candidate->end() != end_) break;
      const auto word = WordOf(candidate);
      // What was typed does not tell how it is read in double Pinyin, or with fuzzy sounds. The first word may be read in
      // another way than the others, or be English.
      if (const auto read = word ? LettersOf(PinyinOf(word)) : ""; seen < kNear && word && read != shown) {
        shown = read;
        for (size_t i = 0; i < pins.size(); i++) {
          if (letters[i] == shown && !found.count(i)) missing.insert(i);
        }
      }
      const auto pin = std::find_if(missing.begin(), missing.end(), [&](size_t i) { return Moves(pins[i], candidate); });
      if (pin == missing.end()) {
        ahead_.push_back(candidate);
      } else {
        found[*pin] = candidate;
        missing.erase(pin);
      }
    }
    for (auto pin = found.rbegin(); pin != found.rend(); ++pin) ahead_.push_front(pin->second);
  }

  rime::an<rime::Translation> words_;
  const std::string input_;
  std::deque<rime::an<rime::Candidate>> ahead_;
  size_t end_ = 0;
};

// In front of the uniquifier, which then drops the same word further down
class PinFilter : public rime::Filter {
 public:
  explicit PinFilter(const rime::Ticket& ticket) : Filter(ticket) {}

  rime::an<rime::Translation> Apply(rime::an<rime::Translation> words, rime::CandidateList*) override {
    return pins.empty() ? words : rime::New<WithPins>(words, engine_->context()->input());
  }
};
}  // namespace

void RegisterPins() {
  SetPins({});
  auto& registry = rime::Registry::instance();
  if (!registry.Find("pin_filter")) registry.Register("pin_filter", new rime::Component<PinFilter>);
}

void SetPins(const std::vector<Pin>& new_pins) {
  pins = new_pins;
  letters.clear();
  for (const auto& pin : pins) letters.push_back(LettersOf(pin.pinyin));
}

Pin PinFor(const rime::Segment& segment, size_t index) {
  const auto candidate = segment.GetCandidateAt(index);
  const auto pin = std::find_if(pins.begin(), pins.end(), [&](const Pin& pin) {
    if (!Moves(pin, candidate)) return false;
    if (candidate->text() == pin.text) return true;
    // A word may have two forms in traditional characters, and only the first one was moved
    for (size_t i = 0; i < index; i++) {
      if (Moves(pin, segment.GetCandidateAt(i))) return false;
    }
    return true;
  });
  if (pin != pins.end()) return *pin;
  const auto word = WordOf(candidate);
  if (!word) return {};
  auto pinyin = PinyinOf(word);
  std::replace(pinyin.begin(), pinyin.end(), '\'', ' ');
  while (!pinyin.empty() && pinyin.back() == ' ') pinyin.pop_back();
  const bool is_pinyin = !pinyin.empty() && std::all_of(pinyin.begin(), pinyin.end(), IsInPinyin);
  return is_pinyin ? Pin{pinyin, candidate->text()} : Pin{};
}
