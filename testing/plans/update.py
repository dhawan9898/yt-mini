"""Update in place from the released builds: data and settings must survive."""
import glob, os
from harness import *
from seed import seed

OWN_INSTALL = True
NEW = os.environ["APK"]
OLD = glob.glob(os.path.abspath("../apks/old/*.apk"))[0]
PREV = glob.glob(os.path.abspath("../apks/prev/*.apk"))[0]


def version():
    return " ".join(l.strip() for l in sh(f"dumpsys package {PKG}").splitlines() if "versionName" in l or "versionCode" in l)


def snapshot(tag):
    ensure_mode("yt"); tab("You"); shot(tag + "-you")
    for page in ["History", "Watch later", "Playlists", "Liked videos", "Downloads"]:
        if tap(page, secs=4, pause=3):
            shot(f"{tag}-{page}"); back()
    tab("Subscriptions", 10); shot(tag + "-subs"); tab("Home", 3)


def run_from(old, label):
    adb("uninstall", PKG)
    log(adb("install", "-g", old, timeout=300).strip())
    log("  old:", version())
    start(pause=15); seed(); start(pause=15)
    # settings a person would have changed
    ensure_mode("yt"); tab("You")
    for _ in range(3):
        if find("Settings"):
            break
        scroll_down()
    tap("Settings", pause=3); shot(label + "-old-settings"); tap("Dark", secs=3); tap("Settings", secs=1); back()
    tab("Home"); tap("Options", secs=8, pause=2); tap(r"Save to Watch later.*|Save to watch later", secs=3)
    snapshot(label + "-old")
    ensure_mode("ytm"); shot(label + "-old-music"); stop()
    out = adb("install", "-r", "-g", NEW, timeout=300).strip()
    log("  update:", out)
    log("  new:", version())
    start(pause=20); shot(label + "-new-first-launch")
    snapshot(label + "-new")
    for _ in range(3):
        tab("You")
        if find("Settings"):
            break
        scroll_down()
    scroll_down(); tap("Settings", secs=4, pause=3); shot(label + "-new-settings")
    for _ in range(8):
        if find("Check for updates"):
            break
        scroll_down()
    shot(label + "-new-about")
    if tap("Check for updates", secs=3, pause=10):
        shot(label + "-update-check")


def from_3_0_38():
    run_from(OLD, "from3038")


def from_3_1_0():
    run_from(PREV, "from310")


SCENARIOS = [("from_3_0_38", from_3_0_38), ("from_3_1_0", from_3_1_0)]
