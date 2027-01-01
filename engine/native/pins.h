#pragma once

#include <rime/segmentation.h>

#include <string>
#include <vector>

// A word that the user has fixed to the first place. pinyin is what was typed for it: whole syllables such as "shi shi" or
// only letters of them, the same with 26 keys, nine keys and double Pinyin.
struct Pin {
  std::string pinyin, text;
};

// Makes the filter in pins.cc known to librime, which forgets it whenever it is finalized. Without any pins to begin with.
void RegisterPins();

// The one that comes first is the first in here as well. For what is typed from now on.
void SetPins(const std::vector<Pin>& pins);

// The pin that has moved the candidate at this position, or the one that would. Without a text when it is no word.
Pin PinFor(const rime::Segment& segment, size_t index);
