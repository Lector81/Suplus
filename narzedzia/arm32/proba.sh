#!/bin/bash
# Uruchamia 32-bitowa biblioteke "OK Supla" (armeabi-v7a) na emulatorze procesora ARM, z prawdziwymi plikami systemu Android.
# Emulatory Androida w testach sa 64-bitowe i tego nie sprawdza. Uzycie: proba.sh WERSJA...
set -e
cd "$(dirname "$0")"; P=$PWD; R=$P/../..; W=$(mktemp -d); cd "$W"
sudo apt-get update -qq; sudo apt-get install -y -qq qemu-user e2fsprogs >/dev/null
OBRAZ="system-images;android-25;google_apis;armeabi-v7a"
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "$OBRAZ" >/dev/null
IMG=$ANDROID_HOME/system-images/android-25/google_apis/armeabi-v7a/system.img; file "$IMG"
sudo mkdir -p /system/bin /system/lib
for f in bin/linker lib/libc.so lib/libm.so lib/libdl.so lib/libc++.so; do debugfs -R "dump /$f $W/plik" "$IMG" 2>/dev/null; sudo cp plik /system/$f; sudo chmod 755 /system/$f; rm plik; done
ls -la /system/bin /system/lib
CC=$(ls -d "$ANDROID_HOME"/ndk/*/toolchains/llvm/prebuilt/linux-x86_64/bin | sort -V | tail -1)
$CC/armv7a-linux-androideabi24-clang++ -O1 -std=c++17 -static-libstdc++ "$P/proba.cpp" -o proba -ldl
$CC/armv7a-linux-androideabi24-clang -shared -fPIC -w "$P/udawane.c" -Wl,-soname,libandroid.so -o libandroid.so
$CC/armv7a-linux-androideabi24-clang -shared -fPIC -w "$P/udawane.c" -Wl,-soname,liblog.so -o liblog.so
cp -r "$R/app/src/main/assets/haslo" .
[ $# -gt 0 ] || set -- $(grep -o 'onnxruntime:[0-9.]*' "$R/app/build.gradle.kts" | cut -d: -f2)   # bez parametru: wersja z aplikacji
for v in "$@"; do
  mkdir "$v"; curl -sL -o "$v/b.zip" "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$v/sherpa-onnx-static-link-onnxruntime-$v.aar"
  unzip -qo "$v/b.zip" 'jni/armeabi-v7a/*' -d "$v"
  for n in haslo zwykle; do
    set +e; qemu-arm -cpu cortex-a15 -E LD_LIBRARY_PATH="$W" ./proba "$W/$v/jni/armeabi-v7a/libsherpa-onnx-jni.so" "$R/narzedzia/$n.wav" >o.txt 2>&1; K=$?; set -e
    grep -v "Config(" o.txt | tail -8 | cut -c1-300; echo "WYNIK $v $n kod=$K $(grep -o 'ETAP.*' o.txt | tail -1)"
  done
done | tee wynik.txt
for v in "$@"; do
  grep -q "WYNIK $v haslo kod=0 .*HASLO" wynik.txt && grep -q "WYNIK $v zwykle kod=0 .*cisza" wynik.txt || { echo "::error::OK Supla nie dziala na 32 bitach: $v"; exit 1; }
done
