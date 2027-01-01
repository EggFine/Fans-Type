#include "dates.h"

#include <rime/candidate.h>
#include <rime/component.h>
#include <rime/config.h>
#include <rime/context.h>
#include <rime/engine.h>
#include <rime/filter.h>
#include <rime/registry.h>
#include <rime/schema.h>
#include <rime/segmentation.h>
#include <rime/translation.h>

#include <deque>
#include <string>
#include <vector>

namespace {
std::time_t fixed_time = 0;

std::string TwoDigits(int number) { return (number < 10 ? "0" : "") + std::to_string(number); }

// The usual ways to write the day, the time or the day of the week for rq, sj and xq, the first letters of 日期, 时间 and
// 星期. Nothing for other letters.
std::vector<std::string> DatesFor(const std::string& typed) {
  if (typed != "rq" && typed != "sj" && typed != "xq") return {};
  const std::time_t now = fixed_time ? fixed_time : std::time(nullptr);
  std::tm local = {};
  if (!localtime_r(&now, &local)) return {};
  const auto month = std::to_string(local.tm_mon + 1), day = std::to_string(local.tm_mday);
  const auto year = std::to_string(local.tm_year + 1900);
  const auto numbers = year + "-" + TwoDigits(local.tm_mon + 1) + "-" + TwoDigits(local.tm_mday);
  if (typed == "rq") return {year + "年" + month + "月" + day + "日", numbers, month + "月" + day + "日"};
  if (typed == "sj") {
    const int hour = local.tm_hour;
    const auto minutes = ":" + TwoDigits(local.tm_min);
    const char* part = hour < 6 ? "凌晨" : hour < 12 ? "上午" : hour < 13 ? "中午" : hour < 18 ? "下午" : "晚上";
    const auto time = TwoDigits(hour) + minutes;
    return {time, part + std::to_string(hour > 12 ? hour - 12 : hour) + minutes, numbers + " " + time};
  }
  constexpr const char* kDays[] = {"日", "一", "二", "三", "四", "五", "六"};
  const std::string weekday = kDays[local.tm_wday];
  return {"星期" + weekday, "周" + weekday, month + "月" + day + "日 星期" + weekday};
}

// The candidates as they are, with others put in behind the first ones. Phrases of the user's own do not count as such.
class WithDates : public rime::Translation {
 public:
  WithDates(rime::an<rime::Translation> words, std::deque<rime::an<rime::Candidate>> dates, int behind)
      : words_(words), dates_(std::move(dates)), behind_(behind) {
    Update();
  }

  bool Next() override {
    if (exhausted()) return false;
    if (IsDate()) {
      dates_.pop_front();
    } else {
      const auto word = words_->Peek();
      if (word && rime::Candidate::GetGenuineCandidate(word)->type() != "user_table") behind_--;
      words_->Next();
    }
    Update();
    return true;
  }

  rime::an<rime::Candidate> Peek() override {
    if (exhausted()) return nullptr;
    return IsDate() ? dates_.front() : words_->Peek();
  }

 private:
  bool IsDate() const { return !dates_.empty() && (behind_ <= 0 || words_->exhausted()); }
  void Update() { set_exhausted(dates_.empty() && words_->exhausted()); }

  rime::an<rime::Translation> words_;
  std::deque<rime::an<rime::Candidate>> dates_;
  int behind_;
};

// A filter and not a translator: the candidates of those are sorted by a weight, and these have a fixed place.
class DateFilter : public rime::Filter {
 public:
  explicit DateFilter(const rime::Ticket& ticket) : Filter(ticket) {
    if (auto* config = engine_->schema()->config()) {
      config->GetInt(name_space_ + "/behind", &behind_);
      config->GetString(name_space_ + "/time", &time_);
    }
  }

  bool AppliesToSegment(rime::Segment* segment) override {
    dates_.clear();
    if (!segment->HasTag("abc")) return false;
    const auto typed = engine_->context()->input().substr(segment->start, segment->end - segment->start);
    for (const auto& text : DatesFor(typed == time_ ? "sj" : typed == "sj" ? "" : typed)) {
      dates_.push_back(rime::New<rime::SimpleCandidate>("date", segment->start, segment->end, text));
    }
    return !dates_.empty();
  }

  // Called right after it applies to a segment
  rime::an<rime::Translation> Apply(rime::an<rime::Translation> words, rime::CandidateList*) override {
    return rime::New<WithDates>(words, std::move(dates_), behind_);
  }

 private:
  std::deque<rime::an<rime::Candidate>> dates_;
  int behind_ = 1;
  std::string time_ = "sj";  // what is typed for it: in Zhuyin 时 begins with another letter
};
}  // namespace

void RegisterDates() {
  auto& registry = rime::Registry::instance();
  if (!registry.Find("date_filter")) registry.Register("date_filter", new rime::Component<DateFilter>);
}

void SetTime(std::time_t time) { fixed_time = time; }
