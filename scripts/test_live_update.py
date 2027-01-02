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
assert version()==40,"old version installed"
adb("shell","appops","set","org.saha.ai","REQUEST_INSTALL_PACKAGES","allow")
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
while time.monotonic()<end and version()!=41:time.sleep(2)
assert version()==41,"new version installed through app"
print("Installed version 41 through Saha update dialog.",flush=True)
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
for label in ("Switch to dark theme","Dashboard","Chat","Assistant controls","Recent chats","New chat","Memories","Plugins","Connections"):
    scroll_until(matches(label,"org.saha.ai"),prefer_up=True)
scroll_until(lambda n:n.get("text","").startswith("Workspace") and n.get("package")=="org.saha.ai",prefer_up=True)
scroll_until(lambda n:"Local AI:" in n.get("text","") and n.get("package")=="org.saha.ai",prefer_up=True)
print("Workspace summary and local AI availability confirmed.",flush=True)
tap(scroll_until(matches("Recent chats","org.saha.ai"),prefer_up=True))
wait_for(lambda n:"No saved AI chats yet" in n.get("text","") and n.get("package")=="org.saha.ai")
tap(wait_for(matches("Close","org.saha.ai")))
print("Empty recent-chat state correctly shown for a clean synthetic emulator.",flush=True)

tap(scroll_until(matches("Memories","org.saha.ai"),prefer_up=True))
legacy=scroll_until(lambda n:"saha-live-upgrade-marker" in n.get("text","") and "Time not recorded" in n.get("text","") and n.get("package")=="org.saha.ai")
tap(legacy)
wait_for(lambda n:n.get("text","")=="saha-live-upgrade-marker" and n.get("package")=="org.saha.ai")
wait_for(matches("Time not recorded","org.saha.ai"))
tap(wait_for(matches("Close","org.saha.ai")))
print("Retained legacy note verified with unknown recording time and full detail.",flush=True)
tap(wait_for(matches("Manage items","org.saha.ai")))
wait_for(matches("Manage private memory","org.saha.ai"))
tap(wait_for(matches("Notes","org.saha.ai")))
wait_for(lambda n:"saha-live-upgrade-marker" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Individual memory management displays retained note.",flush=True)
tap(wait_for(matches("Close","org.saha.ai")))
tap(scroll_until(matches("Memories","org.saha.ai"),prefer_up=True))
tap(wait_for(matches("Manage items","org.saha.ai")))
tap(wait_for(matches("Reminders","org.saha.ai")))
wait_for(matches("Manage reminders","org.saha.ai"))
wait_for(matches("Add reminder","org.saha.ai"))
print("Direct reminder management and creation control visible.",flush=True)
tap(wait_for(matches("Close","org.saha.ai")))
scroll_until(matches("Ask local","org.saha.ai"))
print("Local chat control visible after in-app update.",flush=True)
tap(scroll_until(matches("Stop online AI request","org.saha.ai"),prefer_up=True))
scroll_until(matches("No online AI request is running.","org.saha.ai"),prefer_up=True)
print("Idle online Stop control verified without any network request.",flush=True)
# Fresh disposable signed install never requested RECORD_AUDIO.
# Do not grant it or start a microphone session; verify explicit refusal,
# and that the draft remains exactly as the owner typed it.
field=scroll_until(lambda n:n.get("class")=="android.widget.EditText" and n.get("package")=="org.saha.ai",prefer_up=True)
tap(field)
adb("shell","input","text","synthetic%sdraft")
wait_for(lambda n:n.get("class")=="android.widget.EditText" and n.get("package")=="org.saha.ai" and n.get("text")=="synthetic draft")
if "mInputShown=true" in adb("shell","dumpsys","input_method"):adb("shell","input","keyevent","KEYCODE_BACK")
tap(scroll_until(matches("Dictate to draft","org.saha.ai"),prefer_up=True))
scroll_until(lambda n:"Microphone permission is off." in n.get("text","") and n.get("package")=="org.saha.ai",prefer_up=True)
tap(scroll_until(matches("Cancel dictation","org.saha.ai"),prefer_up=True))
scroll_until(matches("No voice input is listening.","org.saha.ai"),prefer_up=True)
scroll_until(lambda n:n.get("class")=="android.widget.EditText" and n.get("package")=="org.saha.ai" and n.get("text")=="synthetic draft",prefer_up=True)
print("Voice dictation permission denied and idle cancel preserved typed draft; no microphone capture.",flush=True)

local_options=("Include recent local AI turns (local only)","Include recent notes and shopping (local only)")
def check_context(expected):
    for label in local_options:
        box=scroll_until(matches(label,"org.saha.ai"),prefer_up=True)
        assert box.get("checked")==expected, f"Unexpected consent state for {label}"
def opt_in_context():
    for label in local_options:
        box=scroll_until(matches(label,"org.saha.ai"),prefer_up=True)
        assert box.get("checked")=="false"
        tap(box)
    check_context("true")
check_context("false")
opt_in_context()
note("ask local",prefer_up=True)
check_context("false")
opt_in_context()
note("help",prefer_up=True)
check_context("false")
print("Local history/memory consent default off and reset on invalid/local tools requests.",flush=True)

scroll_until(matches("Installed apps","org.saha.ai"),prefer_up=True)
print("Installed apps control visible after in-app update.",flush=True)
scroll_until(matches("Settings & permissions","org.saha.ai"))
print("Settings toggle visible after in-app update.",flush=True)
tap(scroll_until(matches("Permission status","org.saha.ai"),prefer_up=True))
wait_for(matches("Permission and reliability status","org.saha.ai"))
wait_for(lambda n:"Floating overlay:" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Permission diagnostics show actual Android status fields.",flush=True)
tap(wait_for(matches("Close","org.saha.ai")))
note("ask local",prefer_up=True)
scroll_until(lambda n:"Enter a question after ask local" in n.get("text","") and n.get("package")=="org.saha.ai",prefer_up=True)
print("Typed local request validation verified without model or network.",flush=True)
note("please take a note: natural-command-marker",prefer_up=True)
scroll_until(lambda n:"I noted: natural-command-marker" in n.get("text","") and n.get("package")=="org.saha.ai",prefer_up=True)
print("Natural note command executed and confirmed.",flush=True)
note("add 1 kg carrot to my shopping list",prefer_up=True)
scroll_until(lambda n:"1 kg carrot" in n.get("text","") and n.get("package")=="org.saha.ai",prefer_up=True)
tap(scroll_until(matches("Memories","org.saha.ai"),prefer_up=True))
scroll_until(lambda n:"natural-command-marker" in n.get("text","") and re.search(r"\d{4}-\d{2}-\d{2} \d{2}:\d{2}",n.get("text","")) and n.get("package")=="org.saha.ai")
scroll_until(lambda n:"1 kg carrot" in n.get("text","") and n.get("package")=="org.saha.ai")
print("New natural-language note and shopping entry saved.",flush=True)
tap(wait_for(matches("Close","org.saha.ai")))
# Disposable emulator only: grant exact alarm scheduling and schedule a
# dated snapshot safely away from the test's immediate execution time.
adb("shell","pm","grant","org.saha.ai","android.permission.POST_NOTIFICATIONS")
adb("shell","appops","set","org.saha.ai","SCHEDULE_EXACT_ALARM","allow")
time.sleep(3)
note("remind me tomorrow at 18:00 to read shopping list",prefer_up=True)
scroll_until(lambda n:"I saved a snapshot of your current list with quantities." in n.get("text","") and n.get("package")=="org.saha.ai",prefer_up=True)
tap(scroll_until(matches("Memories","org.saha.ai"),prefer_up=True))
tap(wait_for(matches("Manage items","org.saha.ai")))
tap(wait_for(matches("Reminders","org.saha.ai")))
wait_for(matches("Manage reminders","org.saha.ai"))
record=wait_for(lambda n:"Shopping list (saved at scheduling time):" in n.get("text","") and "1 kg carrot" in n.get("text","") and n.get("package")=="org.saha.ai")
assert "natural-command-marker" not in record.get("text","")
print("Dated shopping reminder saved exact quantity and excluded unrelated note.",flush=True)
tap(wait_for(matches("Close","org.saha.ai")))
# Search only synthetic on-device shopping and scheduled reminder records.
note("find memory carrot",prefer_up=True)
typed=scroll_until(lambda n:"Shopping: 1 kg carrot" in n.get("text","") and "Reminder:" in n.get("text","") and "1 kg carrot" in n.get("text","") and n.get("package")=="org.saha.ai",prefer_up=True)
assert "natural-command-marker" not in typed.get("text","")
tap(scroll_until(matches("Memories","org.saha.ai"),prefer_up=True))
tap(wait_for(matches("Search private memory","org.saha.ai")))
q=wait_for(lambda n:n.get("class")=="android.widget.EditText" and n.get("package")=="org.saha.ai")
tap(q);adb("shell","input","text","carrot")
wait_for(lambda n:n.get("class")=="android.widget.EditText" and n.get("text")=="carrot" and n.get("package")=="org.saha.ai")
if "mInputShown=true" in adb("shell","dumpsys","input_method"):adb("shell","input","keyevent","KEYCODE_BACK")
tap(wait_for(matches("Search","org.saha.ai")))
wait_for(lambda n:"2 local matches; showing 2" in n.get("text","") and n.get("package")=="org.saha.ai")
found=wait_for(lambda n:"Shopping: 1 kg carrot" in n.get("text","") and "Reminder:" in n.get("text","") and "1 kg carrot" in n.get("text","") and n.get("package")=="org.saha.ai")
assert "natural-command-marker" not in found.get("text","")
tap(wait_for(matches("Close","org.saha.ai")));tap(wait_for(matches("Close","org.saha.ai")))
print("Typed and dialog private memory search found shopping quantity and reminder only.",flush=True)
# Separate synthetic reminder: exercise the actual edit UI; leave shopping snapshot intact.
note("remind me tomorrow at 19:10 to synthetic edit original",prefer_up=True)
tap(scroll_until(matches("Memories","org.saha.ai"),prefer_up=True))
tap(wait_for(matches("Manage items","org.saha.ai")))
tap(wait_for(matches("Reminders","org.saha.ai")))
wait_for(matches("Manage reminders","org.saha.ai"))
old=wait_for(lambda n:"19:10" in n.get("text","") and "synthetic edit original" in n.get("text","") and n.get("package")=="org.saha.ai")
tap(old)
wait_for(matches("Selected reminder","org.saha.ai"))
tap(wait_for(matches("Edit reminder","org.saha.ai")))
wait_for(matches("Edit local reminder","org.saha.ai"))
f=wait_for(lambda n:n.get("class")=="android.widget.EditText" and n.get("text")=="synthetic edit original" and n.get("package")=="org.saha.ai")
tap(f);adb("shell","input","keyevent","KEYCODE_MOVE_END",*["KEYCODE_DEL"]*len("synthetic edit original"))
adb("shell","input","text","synthetic%sedit%supdated")
wait_for(lambda n:n.get("class")=="android.widget.EditText" and n.get("text")=="synthetic edit updated" and n.get("package")=="org.saha.ai")
f=wait_for(lambda n:n.get("class")=="android.widget.EditText" and re.fullmatch(r"\d{4}-\d{2}-\d{2} 19:10",n.get("text","")) is not None and n.get("package")=="org.saha.ai")
edited_time=f.get("text","")[:-5]+"19:25"
tap(f);adb("shell","input","keyevent","KEYCODE_MOVE_END",*["KEYCODE_DEL"]*5)
adb("shell","input","text","19:25")
wait_for(lambda n:n.get("class")=="android.widget.EditText" and n.get("text")==edited_time and n.get("package")=="org.saha.ai")
if "mInputShown=true" in adb("shell","dumpsys","input_method"):adb("shell","input","keyevent","KEYCODE_BACK")
tap(wait_for(matches("Save changes","org.saha.ai")))
wait_for(matches("Manage reminders","org.saha.ai"))
wait_for(lambda n:edited_time in n.get("text","") and "synthetic edit updated" in n.get("text","") and n.get("package")=="org.saha.ai")
assert not any("synthetic edit original" in n.get("text","") for n in nodes())
wait_for(lambda n:"Shopping list (saved at scheduling time):" in n.get("text","") and "1 kg carrot" in n.get("text","") and n.get("package")=="org.saha.ai")
tap(wait_for(matches("Close","org.saha.ai")))
print("Edited selected reminder time and text in app; unrelated shopping reminder retained.",flush=True)

# Daily recurrence is a distinct explicit command and cancellable series.
clock_text=adb("shell","date","+%H:%M").strip()
hour,minute=map(int,clock_text.split(":"))
daily_time=f"{(hour+6)%24:02d}:{minute:02d}"
daily_label="synthetic daily routine"
note("remind me daily at "+daily_time+" to "+daily_label,prefer_up=True)
scroll_until(lambda n:"Daily reminder set at "+daily_time in n.get("text","") and n.get("package")=="org.saha.ai")
tap(scroll_until(matches("Memories","org.saha.ai"),prefer_up=True))
tap(wait_for(matches("Manage items","org.saha.ai")))
tap(wait_for(matches("Reminders","org.saha.ai")))
wait_for(matches("Manage reminders","org.saha.ai"))
daily_row=wait_for(lambda n:daily_label in n.get("text","") and "Daily "+daily_time in n.get("text","") and n.get("package")=="org.saha.ai")
tap(daily_row)
wait_for(matches("Selected reminder","org.saha.ai"))
tap(wait_for(matches("Cancel reminder","org.saha.ai")))
wait_for(matches("Cancel this reminder?","org.saha.ai"))
tap(wait_for(matches("Cancel reminder","org.saha.ai")))
wait_for(matches("Manage reminders","org.saha.ai"))
assert not any(daily_label in n.get("text","") for n in nodes())
tap(wait_for(matches("Close","org.saha.ai")))
print("Daily reminder persisted in app and cancel removed the entire series.",flush=True)

# Timer validation and action catalogue: never launch a real timer during this live regression.
note("timer 0 seconds",prefer_up=True)
scroll_until(lambda n:"Use a timer duration such as" in n.get("text","") and n.get("package")=="org.saha.ai")
# The new shared-theme dashboard can expose a partially clipped navigation
# row after the nested conversation scroll. Move the exact clickable button
# into the viewport before tapping; retry once only if the dialog is absent.
def open_timer_catalogue():
    w,h=map(int,re.findall(r"(\d+)x(\d+)",adb("shell","wm","size"))[-1])
    button=lambda n:matches("Device actions","org.saha.ai")(n) and n.get("clickable")=="true" and n.get("class")=="android.widget.Button"
    for attempt in range(2):
        target=scroll_until(button,prefer_up=True)
        for _ in range(4):
            bounds=list(map(int,re.findall(r"\d+",target.attrib["bounds"])))
            cy=(bounds[1]+bounds[3])//2
            if h*.24<cy<h*.76 and bounds[3]-bounds[1]>h*.025:break
            start=int(h*.5);end=int(max(h*.2,min(h*.8,start+(h*.5-cy))))
            adb("shell","input","swipe",str(int(w*.92)),str(start),str(int(w*.92)),str(end),"400")
            target=scroll_until(button,prefer_up=True)
        print("Device actions button bounds:",target.get("bounds"),flush=True)
        tap(target)
        try:
            wait_for(matches("Show timers","org.saha.ai"),12)
            return
        except RuntimeError:
            # If a catalog dialog is open but the last row is offscreen,
            # scroll only that list; otherwise retry the exact dashboard button.
            if visible("Open Calendar","org.saha.ai") is not None:
                scroll_until(matches("Show timers","org.saha.ai"))
                return
            if attempt==1:raise
open_timer_catalogue()
tap(wait_for(matches("Set timer","org.saha.ai")))
wait_for(lambda n:"Requests the countdown in Clock" in n.get("text","") and n.get("package")=="org.saha.ai")
wait_for(matches("Open Clock","org.saha.ai"))
tap(wait_for(matches("Cancel","org.saha.ai")))
print("Explicit Clock timer entry and invalid-duration rejection verified, no real timer started.",flush=True)

# Real deterministic arithmetic is a device command, not a model request.
note("calculate 17 plus 26",prefer_up=True)
scroll_until(lambda n:"Result: 43" in n.get("text","") and n.get("package")=="org.saha.ai")
note("calculate 1 divided by 3",prefer_up=True)
scroll_until(lambda n:"Approximate result: 0.333333333333" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Offline calculator returned exact and clearly approximate answers in the actual app.",flush=True)

# A model budget is a planning preference independent from the runtime and imported file.
tap(scroll_until(matches("Connections","org.saha.ai"),prefer_up=True))
tap(wait_for(matches("Local engine","org.saha.ai")))
tap(wait_for(matches("Choose model profile (RAM)","org.saha.ai")))
wait_for(matches("Model profile and device capacity","org.saha.ai"))
wait_for(lambda n:"English-first model evaluation" in n.get("text","") and "Suggested budget:" in n.get("text","") and "No model is bundled; download requires confirmation" in n.get("text","") and n.get("package")=="org.saha.ai")
wait_for(lambda n:"Primary default candidate: Qwen2.5" in n.get("text","") and "pending owner approval and phone testing" in n.get("text","") and "not activated" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Owner approval boundary for primary default candidate verified.",flush=True)
scroll_until(lambda n:"Qwen2.5-1.5B-Instruct Q3_K_M" in n.get("text","") and "Android unverified" in n.get("text","") and "0.92 GB file" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Lightweight candidate guidance reflects measured file; no model auto-loaded.",flush=True)
# Do not select a profile on a disposable low-RAM emulator or import any model.
tap(wait_for(matches("Close","org.saha.ai")))
print("Capacity advisory and separate English-first profile UI verified without loading/downloading a model.",flush=True)
# Direct dashboard model setup exposes actual device capacity before catalogue consent.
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
wait_for(matches("Choose model","org.saha.ai"))
tap(wait_for(matches("Cancel","org.saha.ai")))
print("Explicit private GGUF import entry available; no model bundled or downloaded.",flush=True)



tap(scroll_until(matches("Connections","org.saha.ai"),prefer_up=True))
wait_for(lambda n:"Device pairing • Not connected" in n.get("text","") and n.get("package")=="org.saha.ai")
tap(wait_for(matches("Device pairing","org.saha.ai")))
wait_for(matches("Pair another Saha device","org.saha.ai"))
tap(wait_for(matches("Begin pairing","org.saha.ai")))
wait_for(matches("Exchange public invitations","org.saha.ai"))
invite=wait_for(lambda n:n.get("text","").startswith("SAHA1.") and n.get("class")=="android.widget.TextView").get("text")
remote=base64.urlsafe_b64decode(invite[6:]+"="*((-len(invite[6:]))%4))
# Independent disposable test peer; derive the same code from public invitation
# using OpenSSL ECDH and Python HMAC, not Saha implementation or user keys.
with tempfile.TemporaryDirectory() as td:
    td=Path(td); remote_file=td/"remote.der"; remote_file.write_bytes(remote)
    key=td/"peer.pem"
    subprocess.run(["openssl","genpkey","-algorithm","EC","-pkeyopt","ec_paramgen_curve:P-256","-out",str(key)],check=True)
    pub=subprocess.check_output(["openssl","pkey","-in",str(key),"-pubout","-outform","DER"])
    secret=subprocess.check_output(["openssl","pkeyutl","-derive","-inkey",str(key),"-peerkey",str(remote_file),"-peerform","DER"])
    label=b"SahaDevicePair-v1"
    first,second=sorted([remote,pub])
    transcript=struct.pack(">H",len(label))+label+struct.pack(">I",len(first))+first+struct.pack(">I",len(second))+second
    prk=hmac.digest(hashlib.sha256(b"Saha paired memory v1").digest(),secret,"sha256")
    short=hmac.digest(prk,b"verify-code"+transcript+b"\x01","sha256")[:4].hex().upper()
    code=short[:4]+"-"+short[4:]
    peer_invite="SAHA1."+base64.urlsafe_b64encode(pub).decode().rstrip("=")
field=wait_for(lambda n:n.get("class")=="android.widget.EditText" and n.get("package")=="org.saha.ai")
tap(field)
adb("shell","input","text",peer_invite)
if "mInputShown=true" in adb("shell","dumpsys","input_method"):adb("shell","input","keyevent","KEYCODE_BACK")
tap(wait_for(matches("Compare code","org.saha.ai")))
wait_for(matches("Verify both device codes","org.saha.ai"))
wait_for(lambda n:code in n.get("text","") and n.get("package")=="org.saha.ai")
print("Independent test peer derived identical verification code.",flush=True)
tap(wait_for(matches("Codes match","org.saha.ai")))
tap(scroll_until(matches("Connections","org.saha.ai"),prefer_up=True))
wait_for(lambda n:"Device pairing • Locally confirmed peer" in n.get("text","") and n.get("package")=="org.saha.ai")
tap(wait_for(matches("Device pairing","org.saha.ai")))
wait_for(matches("Locally confirmed peer","org.saha.ai"))
for label in ("Export to peer (encrypted file)","Import from peer (encrypted file)","Send notes and lists over Wi-Fi","Receive notes and lists over Wi-Fi","Manage pairing"):
    wait_for(matches(label,"org.saha.ai"))
tap(wait_for(matches("Receive notes and lists over Wi-Fi","org.saha.ai")))
wait_for(matches("Receive from verified Wi-Fi peer","org.saha.ai"))
wait_for(matches("Start receiving","org.saha.ai"))
tap(wait_for(matches("Cancel","org.saha.ai")))
tap(scroll_until(matches("Connections","org.saha.ai"),prefer_up=True))
tap(wait_for(matches("Device pairing","org.saha.ai")))
tap(wait_for(matches("Send notes and lists over Wi-Fi","org.saha.ai")))
wait_for(matches("Send to verified Wi-Fi peer","org.saha.ai"))
wait_for(matches("Send encrypted memory","org.saha.ai"))
tap(wait_for(matches("Cancel","org.saha.ai")))
print("Wi-Fi send/receive UI consent controls verified; no network transfer attempted.",flush=True)
tap(scroll_until(matches("Connections","org.saha.ai"),prefer_up=True))
tap(wait_for(matches("Device pairing","org.saha.ai")))
tap(wait_for(matches("Manage pairing","org.saha.ai")))
tap(wait_for(matches("Disconnect peer","org.saha.ai")))
tap(wait_for(matches("Disconnect","org.saha.ai")))
tap(scroll_until(matches("Connections","org.saha.ai"),prefer_up=True))
wait_for(lambda n:"Device pairing • Not connected" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Pairing UI confirmed and disconnected synthetic peer.",flush=True)
tap(wait_for(matches("Close","org.saha.ai")))
tap(scroll_until(matches("Settings & permissions","org.saha.ai")))
tap(scroll_until(matches("Compare local engine quality","org.saha.ai")))
wait_for(matches("Synthetic local quality benchmark","org.saha.ai"))
tap(wait_for(matches("Saved benchmark reports","org.saha.ai")))
wait_for(matches("Saved synthetic comparison reports","org.saha.ai"))
tap(wait_for(matches("llama.cpp • no completed report","org.saha.ai")))
wait_for(lambda n:"No completed report yet" in n.get("text","") and n.get("package")=="org.saha.ai")
print("Saved engine report screen honestly shows no completed run.",flush=True)
print("SAHA_LIVE_UPDATE_PASS version 40 -> 41; retained notes, independent pairing, Wi-Fi consent, local context opt-in/reset benchmark history UI idle online Stop control shopping reminder snapshot voice draft consent boundary private memory search separate RAM model profile explicit private model import and exact reminder edit plus lightweight candidate guidance, offline calculator, primary candidate approval boundary model download consent, daily series cancellation dashboard model setup and Clock timer safety")
