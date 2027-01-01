#!/usr/bin/env bash
# Downloads the pinned sources of the engine and the dictionary into engine/native/src.
set -euo pipefail
cd "$(dirname "$0")"

librime_commit=5365634b5c127be7eff693669de5c6973df2e575 # 1.19.1
rime_ice_commit=1b6b7d8f02889df9a7fb17e6597bcb4b3835c8f9 # 2026-12
rime_stroke_commit=f82e1d854e8bed022a743e6bbdeb798b6193ce07 # 2026-12
rime_wubi_commit=3c3ae84262477f41dadb20aff6bc2b39fa3b38de # 2026-12
boost_version=1.92.0 # the version librime builds with; only its headers are used
boost_sha256=c4a3b310ddd2472416e091067166b0713be97c63f38c212c484ada022fd296ce

mkdir -p src
fetch_git() {
  local dir=src/$1 url=$2 commit=$3
  [ "$(git -C "$dir" rev-parse HEAD 2> /dev/null)" = "$commit" ] && [ -e "$dir/.complete" ] && return
  rm -rf "$dir"
  git init -q "$dir"
  git -C "$dir" fetch -q --depth 1 "$url" "$commit"
  git -C "$dir" -c advice.detachedHead=false checkout -q FETCH_HEAD
  git -C "$dir" submodule --quiet update --init --depth 1
  touch "$dir/.complete"
}
fetch_boost() {
  [ -e "src/boost-$boost_version/.complete" ] && return
  local name=boost_${boost_version//./_}
  curl -fsSL --retry 3 -o src/boost.tar.gz "https://archives.boost.io/release/$boost_version/source/$name.tar.gz"
  echo "$boost_sha256  src/boost.tar.gz" | sha256sum -c --quiet
  rm -rf "src/boost-$boost_version" && mkdir "src/boost-$boost_version"
  tar -xzf src/boost.tar.gz -C "src/boost-$boost_version" --strip-components=1 "$name/boost" "$name/LICENSE_1_0.txt"
  rm src/boost.tar.gz
  touch "src/boost-$boost_version/.complete"
}

pids=()
fetch_git librime https://github.com/rime/librime "$librime_commit" & pids+=($!)
fetch_git rime-ice https://github.com/iDvel/rime-ice "$rime_ice_commit" & pids+=($!)
fetch_git rime-stroke https://github.com/rime/rime-stroke "$rime_stroke_commit" & pids+=($!)
fetch_git rime-wubi https://github.com/rime/rime-wubi "$rime_wubi_commit" & pids+=($!)
fetch_boost & pids+=($!)
for pid in "${pids[@]}"; do wait "$pid"; done
ln -sfn "boost-$boost_version" src/boost
