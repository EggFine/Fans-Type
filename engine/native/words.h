#pragma once

#include <rime/candidate.h>
#include <rime/gear/translator_commons.h>

#include <string>

// What the candidates of librime stand for, and how they were typed.

// How the functions below understand what was typed. keys has the name of the key for each letter from a to z, where there are
// several letters on a key, and nothing otherwise. has_pairs is for a scheme of double Pinyin that librime cannot show in full.
void SetSpelling(const std::string& keys, bool has_pairs);
// Whether this is a key with several letters, as data/fanstype_nine.schema.yaml has them
bool IsKey(char c);
// The keys for some letters
std::string KeysFor(std::string letters);
// What was typed for a phrase, such as "MG GA", with the letters of its Pinyin, "ni hao", for the keys: "ni ha".
std::string SpellOut(const std::string& typed, const std::string& pinyin);
// The word that a candidate is, maybe in traditional characters. Null for what is none: an emoji, a date, or a phrase from
// custom_phrase.txt.
rime::an<rime::Phrase> WordOf(const rime::an<rime::Candidate>& candidate);
