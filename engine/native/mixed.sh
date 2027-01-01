#!/usr/bin/env bash
# The words of rime-ice that are made of letters and characters, such as T恤, each with a tab and the Pinyin of its
# characters. rime-ice has them with all of their letters in one: Txu. Those with digits or signs in them are left out.
# Usage: mixed.sh <directory of rime-ice>
set -euo pipefail
export LC_ALL=C # every usual Chinese character is three bytes long, in each version of awk
awk -F'\t' '
  # The syllables in code, each behind a space, and a full stop. Nothing when code does not spell text.
  function spelled(text, code,   i, n, all, rest) {
    if (text == "") return code == "" ? "." : ""
    if (text ~ /^[A-Za-z]/) return substr(code, 1, 1) == substr(text, 1, 1) ? spelled(substr(text, 2), substr(code, 2)) : ""
    n = split(readings[substr(text, 1, 3)], all, " ")
    for (i = 1; i <= n; i++) {
      if (substr(code, 1, length(all[i])) != all[i]) continue
      rest = spelled(substr(text, 4), substr(code, length(all[i]) + 1))
      if (rest != "") return " " all[i] rest
    }
    return ""
  }
  FNR == 1 { inside = 0 }
  FNR == NR { if (inside) readings[$1] = readings[$1] " " $2; if ($0 == "...") inside = 1; next }
  /^#/ || NF < 2 || $1 in done || $1 !~ /^([A-Za-z]|[\343-\351][\200-\277][\200-\277])+$/ { next }
  { code = spelled($1, $2) }
  code != "" { done[$1]; print $1 "\t" substr(code, 2, length(code) - 2) }
' "$1/cn_dicts/8105.dict.yaml" "$1/en_dicts/cn_en.txt"
