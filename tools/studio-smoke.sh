set -eu
pkg=com.music.wavr.glasspreview
adb install WAVR-Test.apk
adb shell am start -W -n "$pkg/com.music.wavr.MainActivity"
sleep 15
adb shell pidof "$pkg"
adb shell am force-stop "$pkg"
echo "<map/>" > /tmp/wavr-settings.xml
adb shell run-as "$pkg" mkdir -p shared_prefs
python3 -c 'import xml.etree.ElementTree as ET; p="/tmp/wavr-settings.xml"; tree=ET.parse(p); r=tree.getroot(); [r.remove(n) for n in r if n.get("name")=="onboarding_complete"]; ET.SubElement(r,"boolean",name="onboarding_complete",value="true"); tree.write(p)'
adb shell -T run-as "$pkg" sh -c "'cat > shared_prefs/wavr_settings.xml'" < /tmp/wavr-settings.xml
adb shell am start -W -n "$pkg/com.music.wavr.MainActivity" --ez wavr_demo true
sleep 12
for t in Start Search Library Create Home; do
  adb shell uiautomator dump /sdcard/s.xml
  adb exec-out cat /sdcard/s.xml > /tmp/s.xml
  python3 - "$t" <<'PY'
import re,sys,subprocess,xml.etree.ElementTree as ET
nodes=[x.attrib for x in ET.parse('/tmp/s.xml').iter('node')]
print([x['text'] for x in nodes if x['text']][:10])
for x in nodes:
    if x['text']==sys.argv[1]:
        a,b,c,d=map(int,re.findall(r'\d+',x['bounds']))
        subprocess.run(['adb','shell','input','tap',str((a+c)//2),str((b+d)//2)],check=True)
        print('Tapped',sys.argv[1])
        break
PY
  sleep 3
  adb shell pidof "$pkg"
  if [ "$t" = Create ]; then adb shell input keyevent 4; sleep 2; fi
done
adb logcat -b crash -d
