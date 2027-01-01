#pragma once

#include <map>
#include <string>
#include <utility>
#include <vector>

// A scheme of double Pinyin that the user has made. Two keys spell a syllable: one for its beginning, one for the rest.
class DoublePinyin {
 public:
  // As DoublePinyin.kt writes it: "zh=v iu=q ing=; zero=o". The sounds of one letter are on their own keys. zero is the first
  // key of a syllable that begins with a vowel; without it that is the first letter: ah for ang.
  explicit DoublePinyin(const std::string& scheme);

  // The two keys for a syllable, and then other ways to type it, which must not get in the way of another syllable. Either
  // may be missing. Any combination of sounds will do: a fuzzy one need not be a syllable.
  std::pair<std::string, std::vector<std::string>> KeysFor(const std::string& pinyin) const;

  bool HasSemicolon() const;

 private:
  std::string KeyOf(const std::string& sound) const;
  std::map<std::string, std::string> keys_;
};
