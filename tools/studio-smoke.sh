set -eu
pkg=com.music.wavr.currentpreview
adb shell wm size 720x1520
adb shell wm density 320
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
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
    for attempt in range(4):
        path="/sdcard/window%d.xml"%time.time_ns()
        try:
            output=adb("shell","uiautomator","dump",path)
            rows=[x.attrib for x in ET.fromstring(adb("exec-out","cat",path)).iter("node")]
            for x in rows:
                if not x["text"]: x["text"]=x.get("content-desc","")
            print("Visible",[x["text"] for x in rows if x["text"]][:22],flush=True)
            return rows
        except Exception as e:
            print("Retrying UI dump",str(e),flush=True)
            time.sleep(3)
    raise AssertionError("Cannot inspect window")
def capture(name):
    with open("current-"+name+".png","wb") as out:
        out.write(adb("exec-out","screencap","-p"))
def tap(label,expect):
    rows=nodes()
    for retry in range(3):
        if expect(rows): return
        for x in reversed(rows):
            if x["text"] in (label,"Your "+label, "Your "+label.lower()):
                a,b,c,d=map(int,re.findall(r"\d+",x["bounds"]))
                print("Target",label, x["bounds"],x["clickable"],flush=True)
                tx,ty=str((a+c)//2),str((b+d)//2)
                if retry==1:
                    adb("shell","input","swipe",tx,ty,tx,ty,"160")
                else:
                    adb("shell","input","tap",tx,ty)
                print("Tapped",label,flush=True)
                break
        time.sleep(5)
        rows=nodes()
        if expect(rows):
            print("Verified",label,flush=True)
            return
    print(adb("shell","dumpsys","window","windows").decode(errors="ignore").split("mCurrentFocus=")[-1][:130])
    raise AssertionError(label)
def shows(title):
    return lambda rows:any(title.lower()==x["text"].lower() for x in rows)
time.sleep(12)
capture("Home")
tap("Open preferences", shows("Playback"))
capture("Settings")
tap("Playback",lambda rows: not shows("Appearance")(rows) and shows("Playback")(rows))
adb("shell","input","keyevent","4")
time.sleep(3)
if not shows("Audiobooks")(nodes()): adb("shell","input","keyevent","4")
time.sleep(3)
tap("Library", shows("Show list"))
capture("Library")
tap("Show list",shows("Show grid"))
tap("Show grid",shows("Show list"))
tap("Home",shows("Audiobooks"))

time.sleep(2)
tap("Search",lambda rows:any(x["class"].endswith("EditText") for x in rows))
capture("Search")
PY
adb shell pidof "$pkg"
adb logcat -b crash -d
