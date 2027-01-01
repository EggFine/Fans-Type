#pragma once

#include <rime/candidate.h>
#include <rime/translation.h>

#include <deque>
#include <utility>

// The candidates as they are, with others put in behind the first ones. Phrases of the user's own do not count as such.
class WithOthers : public rime::Translation {
 public:
  WithOthers(rime::an<rime::Translation> words, std::deque<rime::an<rime::Candidate>> others, int behind)
      : words_(words), others_(std::move(others)), behind_(behind) {
    Update();
  }

  bool Next() override {
    if (exhausted()) return false;
    if (IsOther()) {
      others_.pop_front();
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
    return IsOther() ? others_.front() : words_->Peek();
  }

 private:
  bool IsOther() const { return !others_.empty() && (behind_ <= 0 || words_->exhausted()); }
  void Update() { set_exhausted(others_.empty() && words_->exhausted()); }

  rime::an<rime::Translation> words_;
  std::deque<rime::an<rime::Candidate>> others_;
  int behind_;
};
