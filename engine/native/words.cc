#include "words.h"

#include <algorithm>
#include <sstream>

namespace {
std::string key_names;
bool are_pairs = false;

// What the keys for one syllable of double Pinyin stand for: all of it, or its beginning
std::string OfPair(const std::string& keys, const std::string& syllable) {
  if (keys.size() > 1) return syllable;
  const bool is_whole = syllable.size() > 1 && syllable[1] == 'h';
  return is_whole ? syllable.substr(0, 2) : keys;
}
}  // namespace

void SetSpelling(const std::string& keys, bool has_pairs) {
  key_names = keys;
  are_pairs = has_pairs;
}

bool IsKey(char c) { return c >= 'A' && c <= 'Z'; }

std::string KeysFor(std::string letters) {
  for (char& c : letters) {
    if (c >= 'a' && c <= 'z' && !key_names.empty()) c = key_names[c - 'a'];
  }
  return letters;
}

std::string SpellOut(const std::string& typed, const std::string& pinyin) {
  std::istringstream syllables(pinyin);
  std::string out, syllable;
  for (size_t start = 0; start < typed.size();) {
    const size_t end = std::min(typed.find_first_of(" '", start), typed.size());
    if (end == start) {
      out += typed[start++];
      continue;
    }
    const auto keys = typed.substr(start, end - start);
    start = end;
    const bool is_read = static_cast<bool>(syllables >> syllable);
    if (is_read && are_pairs) {
      out += OfPair(keys, syllable);
    } else if (!is_read || !IsKey(keys[0])) {
      out += keys;  // letters already, as the user has picked them
    } else {
      // Fewer keys than letters when it is not complete, or abbreviated
      out += KeysFor(syllable).compare(0, keys.size(), keys) == 0 ? syllable.substr(0, keys.size()) : syllable;
    }
  }
  return out;
}

rime::an<rime::Phrase> WordOf(const rime::an<rime::Candidate>& candidate) {
  const auto phrase = rime::As<rime::Phrase>(rime::Candidate::GetGenuineCandidate(candidate));
  if (!phrase || phrase->type() == "user_table") return nullptr;
  // An emoji stands for a word as well. Traditional characters have the word as their comment.
  const bool is_word = phrase->text() == candidate->text() || candidate->comment() == "〔" + phrase->text() + "〕";
  return is_word ? phrase : nullptr;
}
