#!/usr/bin/env bash
# Finds out from the dictionary how each character is read, for words that a user imports without their Pinyin.
# Usage: readings.sh <directory of rime-ice> <output>
# The output begins with one line for each syllable of the compiled dictionary, in the order of their bytes: the number of
# the line is what librime calls that syllable. Behind the syllable and a tab are the characters that are mostly read like
# that. An empty line follows, and then the words that are read in another way than their characters, each with a tab and
# its syllables. Words of which a part tells enough are left out.
set -euo pipefail
export LC_ALL=C # every usual Chinese character is three bytes long, in each version of awk
dicts=("$1"/rime_ice.dict.yaml "$1"/cn_dicts/{8105,base,ext,others}.dict.yaml) # tencent.dict.yaml has no Pinyin
work=$(mktemp -d)
trap 'rm -r "$work"' EXIT
entries() { awk -F'\t' 'FNR == 1 { inside = 0 } /^\.\.\./ { inside = 1; next } inside && !/^#/ && $2 ~ /[A-Za-z]/' "$@"; }
entries "${dicts[@]}" | awk -F'\t' '{ n = split($2, s, " "); for (i = 1; i <= n; i++) print s[i] }' | sort -u > "$work/syllables"
# In how many words a character is read in each way, and then the rare characters, which are in no word
{ entries "${dicts[@]}"; entries "$1/cn_dicts/41448.dict.yaml" | awk -F'\t' '{ print $1 "\t" $2 "\trare" }'; } | awk -F'\t' '
  FNR == NR { known[$1]; next }
  $1 !~ /^([\343-\351][\200-\277][\200-\277])+$/ { next }
  {
    n = split($2, s, " ")
    if (n * 3 != length($1)) next
    for (i = 1; i <= n; i++) if (s[i] in known) count[substr($1, i * 3 - 2, 3) "\t" s[i]] += $3 == "rare" ? 0.1 : 1
  }
  END { for (key in count) print key "\t" count[key] }' "$work/syllables" - |
  sort -t "$(printf '\t')" -k1,1 -k3,3gr -k2,2 | awk -F'\t' '$1 != last { print $1 "\t" $2; last = $1 }' > "$work/characters"
awk -F'\t' '
  FNR == NR { characters[$2] = characters[$2] $1; next }
  { print $1 "\t" characters[$1] }
  END { print "" }' "$work/characters" "$work/syllables" > "$2"
# The short ones first, as a longer one may be read like these. ReadingTable.kt looks for the longest word as well.
entries "$1/cn_dicts/base.dict.yaml" | awk -F'\t' '$3 >= 100 && $1 ~ /^([\343-\351][\200-\277][\200-\277])+$/ && length($1) >= 6 && length($1) <= 12 {
    print length($1) "\t" $1 "\t" $2 "\t" $3
  }' | sort -t "$(printf '\t')" -k1,1n -k2,2 -k4,4nr | awk -F'\t' '
  FNR == NR { reading[$1] = $2; next }
  $2 == last { next }
  {
    last = $2; read = ""
    for (i = 1; i <= $1; i += size) {
      for (size = 9; size > 3; size -= 3) if (substr($2, i, size) in words && i + size <= $1 + 1) break
      read = read " " (size > 3 ? words[substr($2, i, size)] : reading[substr($2, i, 3)])
    }
    if (read != " " $3) { words[$2] = $3; print $2 "\t" $3 }
  }' "$work/characters" - >> "$2"
