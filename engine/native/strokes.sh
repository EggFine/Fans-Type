#!/usr/bin/env bash
# Prints the characters that a phone can show with their strokes, for strokes.cc: strokes, tab, character. The common ones
# come first, and an empty line is in front of those that are in no list of usual characters.
set -euo pipefail
cd "$(dirname "$0")"

# rime-stroke has no weights. Those for simplified characters are from rime-ice. A traditional one comes behind all that are
# about as common in simplified Chinese: it has the weight of its simplified form, divided by 100.
LC_ALL=C awk -F '\t' '
  FILENAME ~ /8105/ { if ($3 + 0 > weight[$1]) weight[$1] = $3 + 0; next }
  FILENAME ~ /TSCharacters/ { split($2, simplified, " "); if (!($1 in weight)) weight[$1] = weight[simplified[1]] / 100; next }
  $0 == "..." { is_list = 1; next }
  is_list && $2 ~ /^[hspnz]+$/ && ($1 < "\360" || weight[$1] > 0) { print weight[$1] + 0 "\t" $2 "\t" $1 }
' src/rime-ice/cn_dicts/8105.dict.yaml src/librime/deps/opencc/data/dictionary/TSCharacters.txt src/rime-stroke/stroke.dict.yaml |
  LC_ALL=C sort -t $'\t' -k1,1gr -k2,2 -k3,3 |
  awk -F '\t' '$1 == 0 && !is_rare { is_rare = 1; print "" } { print $2 "\t" $3 }'
