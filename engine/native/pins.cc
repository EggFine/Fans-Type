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
#include <utility>

namespace {
constexpr size_t kFarthest = 2000;  // further down nobody has found a word to fix, and a single letter has 20,000 candidates

std::vector<Pin> pins;

// Without the marks between syllables, which the user may have typed or not
std::string LettersOf(const std::string& pinyin) {
  std::string letters;
  for (char c : pinyin) {
    if (c != ' ' && c != '\'') letters += c;
  }
  return letters;
}

bool IsInPinyin(char c) { return c == ' ' || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'); }

// What was typed for a word. In double Pinyin librime shows it in full, and on nine keys it is in the comment.
std::string PinyinOf(const rime::an<rime::Phrase>& word) {
  const auto typed = word->preedit(), comment = word->comment();
  const bool is_pinyin = !comment.empty() && std::all_of(comment.begin(), comment.end(), IsInPinyin);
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
        LookAhead(next);
      }
    }
    set_exhausted(ahead_.empty() && words_->exhausted());
  }

  // Goes through the candidates for the same letters until all their pins are found. Most of the time there are none. One is
  // missing when it was fixed in traditional characters and these are off now.
  void LookAhead(const rime::an<rime::Candidate>& next) {
    const auto typed = LettersOf(input_.substr(next->start(), end_ - next->start()));
    const auto word = WordOf(next);
    const auto shown = word ? LettersOf(PinyinOf(word)) : typed;
    const bool has_keys = std::any_of(typed.begin(), typed.end(), IsKey);
    std::vector<const Pin*> wanted;
    for (const auto& pin : pins) {
      const auto letters = LettersOf(pin.pinyin);
      if (letters == typed || letters == shown || (has_keys && KeysFor(letters) == KeysFor(typed))) wanted.push_back(&pin);
    }
    std::vector<rime::an<rime::Candidate>> found(wanted.size());
    for (size_t missing = wanted.size(); missing > 0 && ahead_.size() < kFarthest && !words_->exhausted(); words_->Next()) {
      const auto candidate = words_->Peek();
      if (!candidate || candidate->end() != end_) break;
      size_t at = 0;
      while (at < wanted.size() && (found[at] || !Moves(*wanted[at], candidate))) at++;
      if (at == wanted.size()) {
        ahead_.push_back(candidate);
      } else {
        found[at] = candidate;
        missing--;
      }
    }
    found.erase(std::remove(found.begin(), found.end(), nullptr), found.end());
    ahead_.insert(ahead_.begin(), found.begin(), found.end());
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
  pins.clear();
  auto& registry = rime::Registry::instance();
  if (!registry.Find("pin_filter")) registry.Register("pin_filter", new rime::Component<PinFilter>);
}

void SetPins(const std::vector<Pin>& new_pins) { pins = new_pins; }

Pin PinFor(const rime::an<rime::Candidate>& candidate) {
  const auto pin = std::find_if(pins.begin(), pins.end(), [&](const Pin& pin) { return Moves(pin, candidate); });
  if (pin != pins.end()) return *pin;
  const auto word = WordOf(candidate);
  if (!word) return {};
  auto pinyin = PinyinOf(word);
  std::replace(pinyin.begin(), pinyin.end(), '\'', ' ');
  while (!pinyin.empty() && pinyin.back() == ' ') pinyin.pop_back();
  const bool is_pinyin = !pinyin.empty() && std::all_of(pinyin.begin(), pinyin.end(), IsInPinyin);
  return is_pinyin ? Pin{pinyin, candidate->text()} : Pin{};
}
