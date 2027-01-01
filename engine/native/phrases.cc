#include "phrases.h"

#include "put_in.h"
#include "words.h"

#include <rime/candidate.h>
#include <rime/component.h>
#include <rime/config.h>
#include <rime/context.h>
#include <rime/engine.h>
#include <rime/filter.h>
#include <rime/registry.h>
#include <rime/schema.h>
#include <rime/segmentation.h>

#include <algorithm>
#include <cctype>
#include <deque>
#include <string>
#include <utility>

namespace {
// The translator puts the phrases in front. But nine keys have a few combinations only: hd is typed as 个 is, and dh as 地.
// The Pinyin of the character has to have just these keys. G alone, for the shortcut h, is not how 个 is typed.
class PhraseFilter : public rime::Filter {
 public:
  explicit PhraseFilter(const rime::Ticket& ticket) : Filter(ticket) {
    if (auto* config = engine_->schema()->config()) config->GetBool(name_space_ + "/behind_character", &behind_character_);
  }

  bool AppliesToSegment(rime::Segment* segment) override {
    if (!behind_character_ || !segment->HasTag("abc")) return false;
    keys_ = engine_->context()->input().substr(segment->start, segment->end - segment->start);
    keys_.erase(keys_.find_last_not_of('\'') + 1);  // typed to end the syllable, which changes nothing here
    return keys_.size() > 1 && std::any_of(keys_.begin(), keys_.end(), [](unsigned char c) { return std::isupper(c); });  // not for letters
  }

  rime::an<rime::Translation> Apply(rime::an<rime::Translation> words, rime::CandidateList*) override {
    std::deque<rime::an<rime::Candidate>> phrases;
    for (; !words->exhausted() && words->Peek()->type() == "user_table"; words->Next()) phrases.push_back(words->Peek());
    // The comment is the Pinyin. One syllable means one character.
    const bool is_character = !phrases.empty() && !words->exhausted() && KeysFor(words->Peek()->comment()) == keys_;
    return rime::New<WithOthers>(words, std::move(phrases), is_character ? 1 : 0);
  }

 private:
  bool behind_character_ = false;
  std::string keys_;
};
}  // namespace

void RegisterPhrases() {
  auto& registry = rime::Registry::instance();
  if (!registry.Find("phrase_filter")) registry.Register("phrase_filter", new rime::Component<PhraseFilter>);
}
