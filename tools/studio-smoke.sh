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
python3 - <<'PY'
import re,subprocess,time,xml.etree.ElementTree as ET
def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=32)
def nodes():
    adb("shell","uiautomator","dump","/sdcard/s.xml")
    return [x.attrib for x in ET.fromstring(adb("exec-out","cat","/sdcard/s.xml")).iter("node")]
def tap(label):
    for retry in range(3):
        rows=nodes()
        labels=[x["text"] for x in rows if x["text"]]
        print("Visible",labels[:16],flush=True)
        assert "Software Update" not in labels
        for x in reversed(rows):
            if x["text"] in (label,"Your "+label, "Your "+label.lower()):
                a,b,c,d=map(int,re.findall(r"\d+",x["bounds"]))
                adb("shell","input","tap",str((a+c)//2),str((b+d)//2))
                print("Tapped",label,flush=True)
                time.sleep(3)
                return
        if retry==0:
            adb("shell","input","keyevent","4")
        time.sleep(2)
    raise AssertionError(label)
tap("Home")
tap("Library")
rows=nodes()
if any(x["text"]=="Show list" for x in rows):
    tap("Show list")
    tap("Show grid")
tap("Create")
assert any("Create playlist" in x["text"] for x in nodes())
adb("shell","input","keyevent","4")
time.sleep(2)
tap("Search")
print("Search page",[x["text"] for x in nodes() if x["text"]][:14])
PY
adb shell pidof "$pkg"
adb logcat -b crash -d
