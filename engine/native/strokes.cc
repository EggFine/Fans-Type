#include "strokes.h"

#include <rime/candidate.h>
#include <rime/component.h>
#include <rime/deployer.h>
#include <rime/registry.h>
#include <rime/segmentation.h>
#include <rime/service.h>
#include <rime/translation.h>
#include <rime/translator.h>

#include <algorithm>
#include <fstream>
#include <iterator>
#include <memory>
#include <string>
#include <string_view>
#include <utility>
#include <vector>

namespace {
constexpr char kAny = 'x';  // stands for any stroke

struct Character {
  std::string_view strokes, text;
};

// The common ones first
struct Characters {
  std::string file;
  std::vector<Character> all;
  size_t usual = 0;  // so many of them are
};

std::shared_ptr<const Characters> Load() {
  auto characters = std::make_shared<Characters>();
  std::ifstream stream(rime::Service::instance().deployer().shared_data_dir / "strokes.txt", std::ios::binary);
  characters->file.assign(std::istreambuf_iterator<char>(stream), {});
  const std::string_view file = characters->file;
  for (size_t start = 0, end; (end = file.find('\n', start)) != std::string_view::npos; start = end + 1) {
    const auto line = file.substr(start, end - start);
    const size_t tab = line.find('\t');
    if (tab == std::string_view::npos) {
      characters->usual = characters->all.size();
    } else {
      characters->all.push_back({line.substr(0, tab), line.substr(tab + 1)});
    }
  }
  return characters;
}

bool BeginsWith(std::string_view strokes, const std::string& typed) {
  return strokes.size() >= typed.size() &&
         std::equal(typed.begin(), typed.end(), strokes.begin(), [](char key, char stroke) { return key == kAny || key == stroke; });
}

// The usual characters with just these strokes, then those with more, and the same for the rare ones. Looks for the next
// one only when that is asked for, as a single stroke has thousands.
class Matches : public rime::Translation {
 public:
  Matches(std::shared_ptr<const Characters> characters, std::string typed, size_t start, size_t end)
      : characters_(std::move(characters)), typed_(std::move(typed)), start_(start), end_(end) {
    Find();
  }

  bool Next() override {
    if (exhausted()) return false;
    at_++;
    Find();
    return true;
  }

  rime::an<rime::Candidate> Peek() override {
    if (exhausted()) return nullptr;
    return rime::New<rime::SimpleCandidate>("stroke", start_, end_, std::string(characters_->all[at_].text), "", typed_);
  }

 private:
  void Find() {
    for (; pass_ < 4; pass_++, at_ = pass_ < 2 ? 0 : characters_->usual) {
      const bool has_more = pass_ % 2 == 1;
      const size_t last = pass_ < 2 ? characters_->usual : characters_->all.size();
      for (; at_ < last; at_++) {
        const auto strokes = characters_->all[at_].strokes;
        if ((strokes.size() > typed_.size()) == has_more && BeginsWith(strokes, typed_)) return;
      }
    }
    set_exhausted(true);
  }

  const std::shared_ptr<const Characters> characters_;
  const std::string typed_;
  const size_t start_, end_;
  int pass_ = 0;
  size_t at_ = 0;
};

class StrokeTranslator : public rime::Translator {
 public:
  explicit StrokeTranslator(const rime::Ticket& ticket) : Translator(ticket), characters_(Load()) {}

  rime::an<rime::Translation> Query(const std::string& input, const rime::Segment& segment) override {
    return segment.HasTag("abc") ? rime::New<Matches>(characters_, input, segment.start, segment.end) : nullptr;
  }

 private:
  const std::shared_ptr<const Characters> characters_;
};
}  // namespace

void RegisterStrokes() {
  auto& registry = rime::Registry::instance();
  if (!registry.Find("stroke_translator")) registry.Register("stroke_translator", new rime::Component<StrokeTranslator>);
}
