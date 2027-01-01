#include "phrases.h"

#include "put_in.h"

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
class PhraseFilter : public rime::Filter {
 public:
  explicit PhraseFilter(const rime::Ticket& ticket) : Filter(ticket) {
    if (auto* config = engine_->schema()->config()) config->GetBool(name_space_ + "/behind_character", &behind_character_);
  }

  bool AppliesToSegment(rime::Segment* segment) override {
    if (!behind_character_ || !segment->HasTag("abc")) return false;
    const auto keys = engine_->context()->input().substr(segment->start, segment->end - segment->start);
    return std::any_of(keys.begin(), keys.end(), [](unsigned char c) { return std::isupper(c); });  // not for the letters of a connected keyboard
  }

  rime::an<rime::Translation> Apply(rime::an<rime::Translation> words, rime::CandidateList*) override {
    std::deque<rime::an<rime::Candidate>> phrases;
    for (; !words->exhausted() && words->Peek()->type() == "user_table"; words->Next()) phrases.push_back(words->Peek());
    bool is_character = false;
    if (!phrases.empty() && !words->exhausted() && words->Peek()->end() == phrases.front()->end()) {
      const std::string text = words->Peek()->text();
      is_character = std::count_if(text.begin(), text.end(), [](unsigned char c) { return c < 0x80 || c >= 0xc0; }) == 1;
    }
    return rime::New<WithOthers>(words, std::move(phrases), is_character ? 1 : 0);
  }

 private:
  bool behind_character_ = false;
};
}  // namespace

void RegisterPhrases() {
  auto& registry = rime::Registry::instance();
  if (!registry.Find("phrase_filter")) registry.Register("phrase_filter", new rime::Component<PhraseFilter>);
}
