#!/usr/bin/env bash
# Builds librime with its JNI bridge for Android, and compiles the dictionary. The result goes to engine/native/out,
# where Gradle picks it up. Needs the Android NDK, CMake, Ninja, and a C++ compiler for this computer (CC, CXX).
set -euo pipefail
cd "$(dirname "$0")"
root=$PWD
: "${ANDROID_HOME:?set it to the Android SDK}"
ndk=${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/29.0.14206865}
[ -d "$ndk" ] || { echo "No NDK at $ndk" >&2; exit 1; }
min_sdk=30
./fetch.sh

# build <name> <cmake options...>: the dependencies, librime and what CMakeLists.txt adds for this target
build() {
  local name=$1; shift
  cmake -S . -B "build/$name" -G Ninja -DCMAKE_BUILD_TYPE=Release "$@" > "build/$name.log" 2>&1 &&
    cmake --build "build/$name" >> "build/$name.log" 2>&1 ||
    { echo "Building for $name failed:" >&2; tail -n 60 "build/$name.log" >&2; return 1; }
  echo "built for $name"
}
android() {
  build "$1" -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$1" -DANDROID_PLATFORM=android-$min_sdk -DANDROID_STL=c++_static
}

mkdir -p build
build host
android arm64-v8a
android x86_64

out=$root/out.new
rm -rf "$out"
strip=$(echo "$ndk"/toolchains/llvm/prebuilt/*/bin/llvm-strip)
for abi in arm64-v8a x86_64; do
  mkdir -p "$out/jniLibs/$abi"
  "$strip" --strip-unneeded -o "$out/jniLibs/$abi/libfanstype.so" "build/$abi/libfanstype.so"
done

# The dictionary is compiled here: on a phone it would take minutes at the first start.
data=$root/build/data
rm -rf "$data" && mkdir -p "$data/user"
cp -r src/rime-ice/{cn_dicts,en_dicts,opencc,default.yaml,rime_ice.dict.yaml,rime_ice.schema.yaml,melt_eng.*.yaml,symbols_v.yaml,symbols_caps_v.yaml} "$data/"
cp data/*.yaml "$data/"
# Double Pinyin: the schema for full Pinyin with the spelling rules of each scheme
for scheme in abc flypy jiajia mspy sogou ziguang ziranma; do
  file=double_pinyin_$scheme.schema
  [ $scheme = ziranma ] && file=double_pinyin.schema # it has the name to itself
  cp "src/rime-ice/$file.yaml" "$data/"
  sed "s/@scheme@/$scheme/g; s/@file@/$file/g" data/double_pinyin.schema.yaml.in > "$data/fanstype_$scheme.schema.yaml"
done
(cd "$data" && "$root/build/host/rime_deployer" --build user . build) > build/data.log 2>&1 ||
  { echo "Compiling the dictionary failed:" >&2; tail -n 60 build/data.log >&2; exit 1; }
if grep '\[error\]' build/data.log >&2; then exit 1; fi

rime=$out/assets/rime
mkdir -p "$rime/build" "$rime/opencc"
cp "$data"/build/{default.yaml,fanstype*.schema.yaml,*.bin} "$rime/build/"
cp "$data"/opencc/{emoji.json,emoji.txt,others.txt} "$rime/opencc/"
./next_words.sh src/rime-ice/cn_dicts/base.dict.yaml "$out/assets/next_words.txt"
mkdir -p "$out/assets/licenses"
cp src/rime-ice/LICENSE "$out/assets/licenses/rime-ice.txt"
cp src/librime/LICENSE "$out/assets/licenses/librime.txt"
cp src/boost/LICENSE_1_0.txt "$out/assets/licenses/boost.txt"
cp src/librime/deps/leveldb/LICENSE "$out/assets/licenses/leveldb.txt"
cp src/librime/deps/marisa-trie/COPYING.md "$out/assets/licenses/marisa-trie.txt"
cp src/librime/deps/opencc/LICENSE "$out/assets/licenses/opencc.txt"
cp src/librime/deps/opencc/deps/darts-clone-0.32h/COPYING.md "$out/assets/licenses/darts-clone.txt"
cp src/librime/deps/yaml-cpp/LICENSE "$out/assets/licenses/yaml-cpp.txt"
cp rapidjson.LICENSE.txt "$out/assets/licenses/rapidjson.txt" # its sources only link to the text
sed '/^#ifndef/,$d' src/librime/include/utf8/core.h > "$out/assets/licenses/utf8cpp.txt"
sed '/\*\*\/$/q' src/librime/include/X11/keysymdef.h > "$out/assets/licenses/x11-keysyms.txt"
cp src/librime/deps/opencc/LICENSE "$out/assets/licenses/kotlin.txt" # the same licence, Apache-2.0
# What the app copies to its storage, and an identity that changes with the contents
(cd "$rime" && find . -type f ! -name files.txt | sed 's|^\./||' | sort > files.txt &&
  { cat files.txt; xargs sha256sum < files.txt; } | sha256sum | cut -c1-16 > version.txt)

echo "Trying the dictionary:"
rm -rf build/test-user && mkdir build/test-user
build/host/session_test "$rime" build/test-user

rm -rf out && mv "$out" out
du -sh out/jniLibs/* out/assets/rime
