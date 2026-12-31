#!/usr/bin/env python3
"""Writes app/src/main/assets/english.txt, the words that the keyboard offers in English.
Usage: tools/english-words.py <en_US_wordlist.combined.gz from platform/packages/inputmethods/LatinIME/dictionaries of AOSP>
Each line is a word and how common it is, in the order of the words in lower case, for English.kt to search in."""
import gzip
import re
import sys

words = {}
for line in gzip.open(sys.argv[1], "rt", encoding="utf-8"):
    found = re.match(r" word=([A-Za-z][A-Za-z']*),f=(\d+),flags=([^,]*)(.*)", line)
    if not found:
        continue
    word, common, flags, rest = found[1], int(found[2]), found[3], found[4]
    if common >= 60 and "offensive" not in flags and "not_a_word" not in rest:
        words[word] = common
with open("app/src/main/assets/english.txt", "w", encoding="ascii") as out:
    for word in sorted(words, key=lambda word: (word.lower(), -words[word], word)):
        out.write(f"{word} {words[word]}\n")
