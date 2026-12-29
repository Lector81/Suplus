adb logcat -c; adb logcat -v time > dziennik.txt & 
sleep 25
echo "STAN przed instalacja: $(adb shell ps | grep system_server | awk '{print $2}')"
grep -E "SYSTEM PROCESS|Fatal signal|WATCHDOG" dziennik.txt | head
sh narzedzia/proba_aktualizacji.sh proba/stara.apk proba/nowa.apk; K=$?
echo "STAN po: $(adb shell ps | grep system_server | awk '{print $2}') kod=$K"
echo "=== AWARIE"
grep -nE "SYSTEM PROCESS|Fatal signal|WATCHDOG|FATAL EXCEPTION|has died|crash_dump|ANR in" dziennik.txt | cut -c1-220 | head -40
L=$(grep -nE "SYSTEM PROCESS|Fatal signal" dziennik.txt | head -1 | cut -d: -f1)
[ -n "$L" ] && sed -n "$((L>15?L-15:1)),$((L+50))p" dziennik.txt | cut -c1-220
exit $K
