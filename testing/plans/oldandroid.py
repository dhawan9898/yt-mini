"""Android 8 to 13: does the home feed load, does search work, do streams resolve? New build and 3.1.0, full app log."""
import glob, os
from harness import *

OWN_INSTALL = True
NEW = os.environ["APK"]
PREV = glob.glob(os.path.abspath("../apks/prev/*.apk"))[0]


def dismiss():
    tap("Wait", secs=1) if find("Wait") else None


def probe(apk, label):
    adb("uninstall", PKG)
    log(adb("install", "-g", apk, timeout=300).strip())
    adb("logcat", "-c")
    start(pause=30); dismiss(); shot(label + "-home")
    view("https://youtu.be/aqz-KE-bpKQ", pause=30); shot(label + "-video")
    fresh(); ensure_mode("yt"); tap("Search", area=top_area, pause=3); type_text("kurzgesagt"); ime_search(); shot(label + "-search")
    full = adb("logcat", "-d", "-v", "time", timeout=180)
    app = pid().split()[0] if pid() else ""
    keep = [l for l in full.splitlines() if app and re.search(r"\(\s*%s\)" % app, l) and re.search(r" [WE]/|NoSuch|NoClassDef|Exception|^\s+at ", l)]
    keep += [l for l in full.splitlines() if re.search(r"NoSuchMethodError|NoClassDefFoundError|Stream resolution failed", l)]
    with open(os.path.join(OUT, label + "-log.txt"), "w") as f:
        f.write("\n".join(keep[:700]))
    for l in [l for l in full.splitlines() if re.search(r"NoSuchMethodError|NoClassDefFoundError|Stream resolution failed|No static method|No virtual method", l)][:6]:
        log("  " + l[:400])


def new_build():
    probe(NEW, "new")


def previous_release():
    probe(PREV, "v310")


SCENARIOS = [("new_build", new_build), ("previous_release", previous_release)]
