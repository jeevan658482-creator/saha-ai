#!/usr/bin/env bash
# Build a standalone, separately signed open-source Android application.
# Requires a local Android SDK/NDK, JDK, Gradle, CMake and Ninja.
# Never installs tools, fetches trained model weights or accesses official signing secrets.
set -euo pipefail
cd "$(dirname "$0")/.."
abi=arm64-v8a
with_tests=false
while (($#)); do
  case "$1" in
    --abi) [[ $# -ge 2 ]] || { echo 'Missing --abi value' >&2; exit 2; }; abi="$2"; shift 2 ;;
    --with-tests) with_tests=true; shift ;;
    --help) echo 'Usage: scripts/build-local-android.sh [--abi arm64-v8a|x86_64|all] [--with-tests]'; exit 0 ;;
    *) echo "Unknown option: $1" >&2; exit 2 ;;
  esac
done
case "$abi" in
  arm64-v8a|x86_64) abis=("$abi") ;;
  all) abis=(arm64-v8a x86_64) ;;
  *) echo 'Choose arm64-v8a, x86_64 or all.' >&2; exit 2 ;;
esac
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk" ]]; then echo 'Set ANDROID_HOME or ANDROID_SDK_ROOT to your Android SDK.' >&2; exit 1; fi
ndk="$sdk/ndk/27.3.13750724"
if [[ ! -f "$ndk/build/cmake/android.toolchain.cmake" ]]; then
  echo 'Install the pinned Android NDK 27.3.13750724 through Android Studio SDK Manager.' >&2; exit 1
fi
for tool in java gradle cmake ninja unzip; do
  command -v "$tool" >/dev/null || { echo "Missing prerequisite: $tool" >&2; exit 1; }
done
stripper=""
for path in "$ndk"/toolchains/llvm/prebuilt/*/bin/llvm-strip; do
  if [[ -x "$path" ]]; then stripper="$path"; break; fi
done
[[ -x "$stripper" ]] || { echo 'Android NDK llvm-strip not found.' >&2; exit 1; }
mkdir -p build/local-android
out="$(mktemp -d "$PWD/build/local-android/work.XXXXXXXX")"
mkdir -p "$out/jni" "$out/licenses"
for arch in "${abis[@]}"; do
  cmake -S native/llama -B "$out/native-$arch" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$arch" -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static \
    -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON -DCMAKE_BUILD_TYPE=Release
  cmake --build "$out/native-$arch" --target saha_llama_trial -j "${SAHA_BUILD_JOBS:-2}"
  lib="$out/native-$arch/libsaha_llama_trial.so"
  test -s "$lib"
  "$stripper" --strip-unneeded "$lib"
  mkdir -p "$out/jni/$arch"
  cp "$lib" "$out/jni/$arch/"
done
cp native/llama/THIRD_PARTY_LICENSE "$out/licenses/LLAMA_CPP_LICENSE.txt"
tasks=(:app:assembleDebug)
if $with_tests; then tasks+=(:app:assembleDebugAndroidTest); fi
gradle "${tasks[@]}" -PsahaLocalBuild=true -PsahaStandardLlamaDir="$out/jni"
apk=app/build/outputs/apk/debug/app-debug.apk
test -s "$apk"
for arch in "${abis[@]}"; do unzip -l "$apk" "lib/$arch/libsaha_llama_trial.so" | grep -q "lib/$arch/libsaha_llama_trial.so"; done
unzip -l "$apk" assets/LLAMA_CPP_LICENSE.txt | grep -q assets/LLAMA_CPP_LICENSE.txt
if unzip -Z1 "$apk" | grep -E '\.(gguf|litertlm)$'; then echo 'Unexpected model weight in APK' >&2; exit 1; fi
cp "$apk" build/local-android/Saha-AI-local-debug.apk
if $with_tests; then cp app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk build/local-android/Saha-AI-local-test.apk; fi
echo "Built: $PWD/build/local-android/Saha-AI-local-debug.apk (org.saha.ai.local)"
