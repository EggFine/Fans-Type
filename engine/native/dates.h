#pragma once

#include <ctime>

// Makes the filter in dates.cc known to librime, which forgets it whenever it is finalized.
void RegisterDates();

// For session_test.cc: what time it is from now on. Zero for the clock.
void SetTime(std::time_t time);
