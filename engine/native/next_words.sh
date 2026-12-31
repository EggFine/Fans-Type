#!/usr/bin/env bash
# Finds out from the dictionary which words follow others: since 今天天气 is a word of its own, 今天 is often followed by 天气.
# Usage: next_words.sh <rime-ice dictionary with weights> <output>
# Each line of the output is what comes before, then what may follow, the likely ones first, separated by tabs. The lines
# are in the order of their bytes, for NextWords.kt to search in.
set -euo pipefail
export LC_ALL=C # every Chinese character here is three bytes long, in each version of awk
awk -F'\t' '
  /^\.\.\./ { inside = 1; next }
  !inside || /^#/ || $1 !~ /^([\343-\351][\200-\277][\200-\277])+$/ { next }
  { weight = $3 + 0; if (weight > weights[$1]) weights[$1] = weight }
  END {
    for (word in weights) {
      if (weights[word] < 1000) continue
      for (i = 3; i < length(word); i += 3) {
        before = substr(word, 1, i); after = substr(word, i + 1)
        if ((i == 3 || before in weights) && (length(after) == 3 || after in weights)) print before "\t" weights[word] "\t" after
      }
    }
  }' "$1" | sort -t "$(printf '\t')" -k1,1 -k2,2nr -k3,3 | awk -F'\t' '
  $1 != before { if (NR > 1) printf "\n"; before = $1; best = $2; count = 0; printf "%s", before }
  count < 8 && $2 * 50 >= best { printf "\t%s", $3; count++ }
  END { printf "\n" }' > "$2"
