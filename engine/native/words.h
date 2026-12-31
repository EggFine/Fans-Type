#pragma once

#include <rime/candidate.h>
#include <rime/gear/translator_commons.h>

#include <string>

// What the candidates of librime stand for, and how they were typed.

// Whether this is one of the nine keys, as data/fanstype_nine.schema.yaml has them
bool IsKey(char c);
// The keys for some letters
std::string KeysFor(std::string letters);
// What was typed for a phrase, such as "MG GA", with the letters of its Pinyin, "ni hao", for the keys: "ni ha".
std::string SpellOut(const std::string& typed, const std::string& pinyin);
// The word that a candidate is, maybe in traditional characters. Null for what is none: an emoji, a date, or a phrase from
// custom_phrase.txt.
rime::an<rime::Phrase> WordOf(const rime::an<rime::Candidate>& candidate);
