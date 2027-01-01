#include "double_pinyin.h"

#include <sstream>

namespace {
constexpr const char* kVowels = "aeiouv";
}

DoublePinyin::DoublePinyin(const std::string& scheme) {
  std::istringstream parts(scheme);
  for (std::string part; parts >> part;) {
    const size_t equals = part.find('=');
    if (equals != std::string::npos && equals + 2 == part.size()) keys_[part.substr(0, equals)] = part.substr(equals + 1);
  }
}

std::string DoublePinyin::KeyOf(const std::string& sound) const {
  const auto found = keys_.find(sound);
  if (found != keys_.end()) return found->second;
  return sound.size() == 1 ? sound : "";
}

bool DoublePinyin::HasSemicolon() const {
  for (const auto& [sound, key] : keys_) {
    if (key == ";") return true;
  }
  return false;
}

std::pair<std::string, std::vector<std::string>> DoublePinyin::KeysFor(const std::string& pinyin) const {
  const size_t vowel = pinyin.find_first_of(kVowels);
  if (vowel == std::string::npos) return {"", {pinyin}};  // n, ng, m, hm and hng have no second part
  const auto initial = pinyin.substr(0, vowel), rest = pinyin.substr(vowel);
  // In the dictionary, v is the ü of nü, and may be in front of another vowel
  const auto key = KeyOf(rest == "v" ? "ü" : rest[0] == 'v' ? "u" + rest.substr(1) : rest);
  if (!initial.empty()) {
    const auto first = KeyOf(initial);
    if (first.empty() || key.empty()) return {};
    const bool is_umlaut = rest == "u" && std::string("jqxy").find(initial) != std::string::npos;
    return {first + key, is_umlaut ? std::vector{first + KeyOf("ü")} : std::vector<std::string>{}};
  }
  const auto zero = KeyOf("zero"), letter = rest.substr(0, 1);
  if (!zero.empty()) {
    if (key.empty()) return {};
    return {zero + key, {letter + key}};
  }
  if (rest.size() == 2) return {rest, key.empty() ? std::vector<std::string>{} : std::vector{letter + key}};
  return {key.empty() ? "" : letter + key, {}};
}
