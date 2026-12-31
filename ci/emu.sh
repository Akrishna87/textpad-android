set -ex
P=app.textpad
dump(){ for i in 1 2 3 4 5; do adb exec-out uiautomator dump /dev/tty > d.xml 2>/dev/null && grep -q hierarchy d.xml && return; sleep 2; done; }
tap(){ dump; python3 - "$1" <<'PY' > xy
import re,sys
s=open('d.xml',errors='replace').read()
for n in re.findall(r'<node[^>]*>',s):
    if 'text="%s"'%sys.argv[1] in n or 'content-desc="%s"'%sys.argv[1] in n:
        a,b,c,d=map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups()); print((a+c)//2,(b+d)//2); break
else: sys.exit('not found: '+sys.argv[1]+'\n'+s)
PY
adb shell input tap $(cat xy); sleep 2; }
start(){ adb shell am start -W -n $P/.MainActivity; sleep 4; }
check(){ dump; grep -q "$1" d.xml || { cat d.xml; adb logcat -d -t 200 AndroidRuntime:E '*:S'; exit 1; }; echo "FOUND $1"; }
trap 'adb logcat -d -t 100 *:E | tail -60' ERR
adb install v2.apk; start
tap New; tap "Start writing…"; adb shell input text 'keepme123'; sleep 1; check keepme123
adb shell input keyevent HOME; sleep 3
adb shell am kill $P; sleep 1; test -z "$(adb shell pidof $P)" && echo "PROCESS KILLED"
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $P/.MainActivity; sleep 4; check keepme123
adb shell input keyevent HOME; sleep 2
adb install -r v3.apk; adb shell dumpsys package $P | grep versionCode=3
start; check keepme123
if adb install -r other.apk; then echo "wrong key accepted"; exit 1; fi
adb logcat -d | grep "FATAL EXCEPTION" && exit 1
echo ALL OK
