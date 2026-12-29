#!/bin/sh
# Prawdziwa aktualizacja na emulatorze: bez zgody uzytkownika nic sie nie instaluje, po zgodzie nowa wersja sie instaluje i panel wraca na ekran.
# Uzycie: narzedzia/proba_aktualizacji.sh stara.apk nowa.apk   (wersje debug, nowa ma numer 9.9.9)
P=io.github.lector81.suplus.debug
wersja() { adb shell dumpsys package $P | sed -n 's/^ *versionName=//p' | head -1 | tr -d '\r'; }
# pidof na Androidzie 6 bywa zawodny; stare ps nie zna -A i samo pokazuje wszystko
pid() { { adb shell ps -A; adb shell ps; } 2>/dev/null | tr -d '\r' | awk -v p="$1" '$NF==p{print $2; exit}'; }
widac() { adb shell dumpsys activity activities | grep -E 'ResumedActivity' | grep -q "$P/"; }
koniec() {
  echo "::error::$1"
  adb shell ps | grep suplus; adb logcat -d -s DEBUG:V libc:V AudioRecord:V ActivityManager:W | tail -30
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'
  adb shell uiautomator dump /sdcard/o.xml
  adb exec-out cat /sdcard/o.xml | tr '>' '\n' | grep -oE '(text|package)="[^"]+"' | sort | uniq -c | head -40
  adb logcat -d -s Suplus:V PackageInstaller:V PackageInstallerSession:V InstallStaging:V ActivityTaskManager:V AndroidRuntime:E | tail -60
  adb exec-out screencap -p > proba.png
  exit 1
}
adb shell settings put global hide_error_dialogs 1            # zawieszony ekran startowy emulatora nie zaslania okien
adb shell settings put secure immersive_mode_confirmations confirmed   # podpowiedz Androida o pelnym ekranie zaslania okna
adb install -r "$1" || exit 1
adb shell appops set $P REQUEST_INSTALL_PACKAGES allow
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell settings put secure install_non_market_apps 1; adb shell settings put global install_non_market_apps 1   # Android 6 i 7: "nieznane zrodla"
adb push "$2" /data/local/tmp/nowa.apk && adb shell chmod 644 /data/local/tmp/nowa.apk
# swiezo uruchomiony emulator potrafi zaslonic aplikacje wlasnymi oknami, wiec uruchamiamy ja az zostanie na wierzchu
i=0; while [ $i -lt 6 ]; do adb shell am start -W -n $P/io.github.lector81.suplus.MainActivity; sleep 10; widac && break; i=$((i+1)); done
widac || koniec "aplikacja sie nie uruchomila"
echo "przed: $(wersja)"
adb shell run-as $P mkdir -p files
adb shell run-as $P cp /data/local/tmp/nowa.apk files/nowa.apk
# polaczenia szyfrowane z prawdziwymi serwerami: stary Android nie zna nowszych urzedow certyfikacji
adb shell am broadcast -n $P/io.github.lector81.suplus.ProbaReceiver --es siec tak
i=0; while [ $i -lt 40 ] && ! adb logcat -d -s Suplus:V | grep -q "SIEC koniec"; do sleep 3; i=$((i+1)); done
adb logcat -d -s Suplus:V | grep SIEC
adb logcat -d -s Suplus:V | grep "SIEC blad" | grep -qE "SSL|Cert" && koniec "certyfikat odrzucony"
echo "OK polaczenia szyfrowane"
# haslo "OK Supla": nagranie z haslem ma je wykryc, zwykla rozmowa nie
for w in haslo zwykle; do
  adb push narzedzia/$w.wav /data/local/tmp/$w.wav && adb shell chmod 644 /data/local/tmp/$w.wav
  adb shell run-as $P cp /data/local/tmp/$w.wav files/$w.wav
  adb shell am broadcast -n $P/io.github.lector81.suplus.ProbaReceiver --es wav $w.wav
done
sleep 15
adb logcat -d -s Suplus:V | grep HASLO
adb logcat -d -s Suplus:V | grep -q "haslo.wav trafien=1" || koniec "haslo OK Supla nie zostalo wykryte"
adb logcat -d -s Suplus:V | grep -q "zwykle.wav trafien=0" || koniec "falszywe wykrycie hasla"
echo "OK haslo dziala"
# nasluch w osobnym procesie: jego awaria nie moze zamknac panelu
adb shell pm grant $P android.permission.RECORD_AUDIO
widac || adb shell am start -W -n $P/io.github.lector81.suplus.MainActivity
PANEL=$(pid $P)
adb shell am broadcast -n $P/io.github.lector81.suplus.ProbaReceiver --es nasluch tak
i=0; N=""; while [ $i -lt 15 ] && [ -z "$N" ]; do sleep 2; N=$(pid $P:nasluch); i=$((i+1)); done
[ -n "$N" ] || koniec "nasluch nie ruszyl w osobnym procesie"
sleep 8
[ "$(pid $P:nasluch)" = "$N" ] || koniec "nasluch sam sie zamknal"
adb shell run-as $P cat shared_prefs/nasluch-osobno.xml
adb shell run-as $P kill -9 "$N"
sleep 2
# na niektorych obrazach run-as nie moze wyslac sygnalu: wtedy awarie wywoluje sam Android
[ -n "$(pid $P:nasluch)" ] && adb shell am crash "$N"
sleep 4
[ "$(pid $P)" = "$PANEL" ] || koniec "awaria nasluchu zamknela panel"
adb logcat -d -s Suplus:V | grep "NASLUCH padl" || koniec "panel nie zauwazyl awarii nasluchu"
echo "OK panel przetrwal awarie nasluchu"
adb logcat -c
adb shell am broadcast -n $P/io.github.lector81.suplus.ProbaReceiver
okno() { adb shell uiautomator dump /sdcard/o.xml >/dev/null 2>&1; adb exec-out cat /sdcard/o.xml | tr '>' '\n' | grep -E 'text="(Update|UPDATE|Install|INSTALL)"' | head -1; }
i=0; W=""; while [ $i -lt 20 ] && [ -z "$W" ]; do sleep 2; W=$(okno); i=$((i+1)); done
[ -n "$W" ] || koniec "Android nie zapytal o zgode"
sleep 20
case "$(wersja)" in 9.9.9*) koniec "wersja zainstalowala sie bez zgody";; esac
echo "OK czeka na zgode, nadal: $(wersja)"
adb shell input tap $(echo "$W" | sed 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}')
i=0; while [ $i -lt 60 ]; do case "$(wersja)" in 9.9.9*) break;; esac; i=$((i+1)); sleep 2; done
case "$(wersja)" in 9.9.9*) echo "OK po zgodzie: $(wersja)";; *) koniec "nowa wersja sie nie zainstalowala";; esac
i=0; while [ $i -lt 20 ]; do widac && { sleep 3; widac && echo "OK panel wrocil na ekran"; adb exec-out screencap -p > proba.png; exit 0; }; i=$((i+1)); sleep 2; done
koniec "panel nie wrocil na ekran po aktualizacji"
