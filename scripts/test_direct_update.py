#!/usr/bin/env python3
"""Disposable emulator: actual app UI fetch, verify and install a published update.
Never run on a personal phone. Uses a synthetic note and Android installer consent.
"""
import re, subprocess, time, xml.etree.ElementTree as E
import base64, hashlib, hmac, struct, tempfile
from pathlib import Path

def adb(*args):
    return subprocess.check_output(["adb",*args],text=True,stderr=subprocess.STDOUT)

def xml():
    try:
        adb("shell","rm","-f","/sdcard/saha-update-ui.xml")
        adb("shell","uiautomator","dump","/sdcard/saha-update-ui.xml")
        return E.fromstring(adb("exec-out","cat","/sdcard/saha-update-ui.xml"))
    except (subprocess.CalledProcessError,E.ParseError):return E.Element("hierarchy")

def nodes(): return list(xml().iter("node"))

def wait_for(predicate,seconds=35):
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        match=next((n for n in nodes() if predicate(n)),None)
        if match is not None:return match
        time.sleep(1)
    print("Last synthetic test UI:", [(n.get("text"),n.get("resource-id"),n.get("package")) for n in nodes() if n.get("text") or n.get("resource-id")][:60],flush=True)
    raise RuntimeError("Expected UI element not found")

def tap(n):
    b=list(map(int,re.findall(r"\d+",n.attrib["bounds"])))
    adb("shell","input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2))

def matches(text,pkg=None):
    return lambda n:n.get("text","").casefold()==text.casefold() and (pkg is None or n.get("package")==pkg)

def visible(text,pkg=None):
    return next((n for n in nodes() if matches(text,pkg)(n)),None)

def scroll_find(text,pkg="org.saha.ai"):
    size=adb("shell","wm","size")
    w,h=map(int,re.findall(r"(\d+)x(\d+)",size)[-1])
    for _ in range(12):
        found=visible(text,pkg)
        if found is not None:return found
        adb("shell","input","swipe",str(w//2),str(int(h*.80)),str(w//2),str(int(h*.25)),"400")
    raise RuntimeError("Cannot find "+text)

def version():
    return int(re.search(r"\bversionCode=(\d+)",adb("shell","dumpsys","package","org.saha.ai")).group(1))

def launch():
    adb("shell","am","start","-n","org.saha.ai/.MainActivity")

def scroll_until(predicate,prefer_up=False):
    size=adb("shell","wm","size")
    w,h=map(int,re.findall(r"(\d+)x(\d+)",size)[-1])
    for up in (prefer_up,not prefer_up):
        for _ in range(12):
            match=next((n for n in nodes() if predicate(n)),None)
            if match is not None:return match
            start,end=(.25,.82) if up else (.82,.25)
            adb("shell","input","swipe",str(int(w*.92)),str(int(h*start)),str(int(w*.92)),str(int(h*end)),"400")
    print("Last dashboard UI:",[(n.get("text"),n.get("class"),n.get("package")) for n in nodes() if n.get("text")][:70],flush=True)
    raise RuntimeError("Expected dashboard element not found after scrolling")

def note(command,prefer_up=False):
    field=scroll_until(lambda n:n.get("class")=="android.widget.EditText" and n.get("package")=="org.saha.ai",prefer_up)
    tap(field);adb("shell","input","keyevent","KEYCODE_MOVE_END")
    # Invalid commands can intentionally leave the prior input in the composer.
    # Replace, rather than append, so each test exercises exactly its own command.
    existing=field.get("text","")
    if existing:
        # MOVE_END can stop at the end of the current wrapped line.
        count=min(2100,len(existing)+1)
        adb("shell","input","keyevent",*["KEYCODE_FORWARD_DEL"]*count)
        adb("shell","input","keyevent",*["KEYCODE_DEL"]*count)
    adb("shell","input","text",command.replace(" ","%s"))
    wait_for(lambda n:n.get("class")=="android.widget.EditText" and n.get("package")=="org.saha.ai" and n.get("text")==command)
    if "mInputShown=true" in adb("shell","dumpsys","input_method"):
        adb("shell","input","keyevent","KEYCODE_BACK")
    tap(scroll_until(matches("Run typed command","org.saha.ai")))

if "generic" not in adb("shell","getprop","ro.build.fingerprint") and "sdk_gphone" not in adb("shell","getprop","ro.build.fingerprint"):
    raise SystemExit("Disposable emulator only")
assert version()==10,"original final APK installed"
adb("shell","appops","set","org.saha.ai","REQUEST_INSTALL_PACKAGES","allow")
adb("shell","pm","grant","org.saha.ai","android.permission.POST_NOTIFICATIONS")
adb("shell","appops","set","org.saha.ai","SCHEDULE_EXACT_ALARM","allow")
time.sleep(3)
# Seed while offline (or dismiss the auto-check if it raced).
adb("shell","svc","wifi","disable");adb("shell","svc","data","disable")
launch()
# On some emulator images the auto-check can finish before the dashboard
# is visible to UIAutomator, despite Wi-Fi/mobile data being disabled.
# Dismiss only the update prompt, seed the synthetic note, then exercise
# the actual update button once the note is confirmed.
def dismiss_seed_update():
    later=visible("Later","org.saha.ai")
    if later is None:return False
    tap(later)
    wait_for(matches("Saha AI","org.saha.ai"))
    print("Dismissed automatic update prompt for synthetic pre-upgrade seeding.",flush=True)
    return True
wait_for(lambda n:matches("Saha AI","org.saha.ai")(n) or matches("Later","org.saha.ai")(n))
dismiss_seed_update()
try:
    note("note saha-live-upgrade-marker")
except RuntimeError:
    if not dismiss_seed_update():raise
    note("note saha-live-upgrade-marker")
try:
    scroll_until(lambda n:"I noted: saha-live-upgrade-marker" in n.get("text",""))
except RuntimeError:
    if not dismiss_seed_update():raise
    scroll_until(lambda n:"I noted: saha-live-upgrade-marker" in n.get("text",""))
# Extra data from the original last-manual-download version.
dismiss_seed_update()
note("shopping saha-direct-retain-shopping",prefer_up=True)
scroll_until(lambda n:"saha-direct-retain-shopping" in n.get("text",""),prefer_up=True)
dismiss_seed_update()
note("remind me tomorrow at 17:00 to saha-direct-retain-reminder",prefer_up=True)
scroll_until(lambda n:"Reminder set" in n.get("text",""),prefer_up=True)
print("Original manual APK seeded note, shopping item, and dated reminder before direct upgrade.",flush=True)
adb("shell","svc","wifi","enable");adb("shell","svc","data","enable")
time.sleep(6)
if visible("Saha AI update available","org.saha.ai") is None:
    tap(scroll_until(matches("Check for updates","org.saha.ai")))
wait_for(matches("Saha AI update available","org.saha.ai"),90)
print("Official release dialog detected.",flush=True)
tap(wait_for(lambda n:matches("Update","org.saha.ai")(n) and n.get("clickable")=="true"))
print("App update button accepted.",flush=True)
# Explicit confirmation in Android's package installer, not adb install.
approve=wait_for(lambda n:n.get("text","").casefold() in ("update","install") and "packageinstaller" in n.get("package","") and n.get("clickable")=="true",120)
print("Android installer confirmation displayed.",flush=True)
tap(approve)
end=time.monotonic()+120
while time.monotonic()<end and version()!=36:time.sleep(2)
assert version()==36,"new version installed through app"
print("Installed version 36 through Saha update dialog.",flush=True)
# Dismiss the installer success dialog before reopening the updated application.
try:
    done=wait_for(lambda n:n.get("text","").casefold()=="done" and "packageinstaller" in n.get("package",""),15)
    tap(done)
except RuntimeError:
    # Some Android builds dismiss completion automatically; only continue if no installer dialog remains.
    if any("packageinstaller" in n.get("package","") for n in nodes()):raise
# PackageInstaller can finish asynchronously and bring Home to the foreground.
# Wait for it to leave, then explicitly relaunch; retry if Home wins the race.
time.sleep(5)
for attempt in range(4):
    adb("shell","am","force-stop","org.saha.ai")
    result=adb("shell","am","start","-W","-a","android.intent.action.MAIN",
               "-c","android.intent.category.LAUNCHER","-n","org.saha.ai/.MainActivity")
    print("Relaunch attempt",attempt+1,result,flush=True)
    try:
        wait_for(matches("Saha AI","org.saha.ai"),12)
        break
    except RuntimeError:
        print("Activity state:",adb("shell","dumpsys","activity","activities")[-4000:],flush=True)
        if attempt==3:
            print("Crash logs:",adb("logcat","-d","-b","crash","-t","100"),flush=True)
            raise
        time.sleep(3)
for label in ("Recent chats","New chat","Memories","Plugins","Connections"):
    wait_for(matches(label,"org.saha.ai"))
wait_for(lambda n:n.get("text","").startswith("Workspace") and n.get("package")=="org.saha.ai")
wait_for(lambda n:"Local AI:" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Workspace summary and local AI availability confirmed.",flush=True)
tap(scroll_until(matches("Recent chats","org.saha.ai"),prefer_up=True))
wait_for(lambda n:"No saved AI chats yet" in n.get("text","") and n.get("package")=="org.saha.ai")
tap(wait_for(matches("Close","org.saha.ai")))
print("Empty recent-chat state correctly shown for a clean synthetic emulator.",flush=True)

tap(wait_for(matches("Memories","org.saha.ai")))
wait_for(lambda n:"saha-live-upgrade-marker" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Retained note verified in Memories screen.",flush=True)
wait_for(lambda n:"saha-direct-retain-shopping" in n.get("text","") and n.get("package")=="org.saha.ai")
wait_for(lambda n:"saha-direct-retain-reminder" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Original manual APK note, shopping and reminder all survived direct upgrade.",flush=True)
tap(wait_for(matches("Manage items","org.saha.ai")))
wait_for(matches("Manage private memory","org.saha.ai"))
tap(wait_for(matches("Notes","org.saha.ai")))
wait_for(lambda n:"saha-live-upgrade-marker" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Individual memory management displays retained note.",flush=True)
tap(wait_for(matches("Close","org.saha.ai")))
tap(scroll_until(matches("Local model setup","org.saha.ai"),prefer_up=True))
wait_for(matches("Local model setup","org.saha.ai"))
wait_for(lambda n:"Selected engine:" in n.get("text","") and "Available RAM:" in n.get("text","") and "Private storage free:" in n.get("text","") and n.get("package")=="org.saha.ai")
tap(wait_for(matches("Get recommended model","org.saha.ai")))
wait_for(matches("Download local model","org.saha.ai"))
wait_for(lambda n:"Qwen2.5-1.5B-Instruct Q3_K_M (recommended)" in n.get("text","") and n.get("checked")=="true" and n.get("package")=="org.saha.ai")
wait_for(lambda n:"Allow metered/mobile data" in n.get("text","") and n.get("checked")=="false" and n.get("package")=="org.saha.ai")
tap(wait_for(matches("Review download","org.saha.ai")))
wait_for(matches("Confirm model download","org.saha.ai"))
wait_for(lambda n:"Unmetered only" in n.get("text","") and "0.92 GB" in n.get("text","") and n.get("package")=="org.saha.ai")
tap(wait_for(matches("Cancel","org.saha.ai")))
print("Preselected Qwen2.5 and explicit unmetered confirmation verified; cancelled without downloading.",flush=True)
# Verify the changed import entry stays explicit, with no bundled model.
tap(scroll_until(matches("Connections","org.saha.ai"),prefer_up=True))
tap(wait_for(matches("Local engine","org.saha.ai")))
tap(wait_for(matches("Manage llama.cpp model","org.saha.ai")))
wait_for(matches("Local llama.cpp trial","org.saha.ai"))
wait_for(lambda n:"No model imported yet." in n.get("text","") and "Choose a compatible, licensed GGUF file" in n.get("text","") and n.get("package")=="org.saha.ai")
print("SAHA_LIVE_UPDATE_PASS direct version 10 -> 36; original note, shopping, reminder, dashboard model setup and consent verified; no model download")
