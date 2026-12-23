"""Drives yt-mini on an emulator and records what a tester would see. Test-branch only, never merged."""
import io, os, re, subprocess, sys, time, traceback
import xml.etree.ElementTree as ET
import uiautomator2 as u2
from PIL import Image

PKG = "com.nexusstream.app"
OUT = os.environ.get("OUT", "test-results")
os.makedirs(OUT, exist_ok=True)
d = u2.connect()
d.settings["wait_timeout"] = 4.0
_report = open(os.path.join(OUT, "report.md"), "a")
_n = 0


def log(*a):
    line = " ".join(str(x) for x in a)
    print(line, flush=True)
    _report.write(line + "\n")
    _report.flush()


def adb(*a, timeout=120):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    return (r.stdout + r.stderr).decode("utf-8", "replace")


def sh(cmd, timeout=120):
    return adb("shell", cmd, timeout=timeout)


def nodes():
    out = []
    try:
        root = ET.fromstring(d.dump_hierarchy(compressed=False).encode())
    except Exception as e:
        log("  (no UI dump:", e, ")")
        return out
    for n in root.iter("node"):
        t, c = n.get("text", ""), n.get("content-desc", "")
        m = re.findall(r"-?\d+", n.get("bounds", ""))
        if len(m) != 4:
            continue
        x1, y1, x2, y2 = map(int, m)
        out.append(dict(text=t, desc=c, pkg=n.get("package", ""), box=(x1, y1, x2, y2),
                        cx=(x1 + x2) // 2, cy=(y1 + y2) // 2,
                        click=n.get("clickable") == "true", checked=n.get("checked") == "true",
                        selected=n.get("selected") == "true", cls=n.get("class", "")))
    return out


def texts(limit=70):
    seen = []
    for n in nodes():
        if n["pkg"] == "com.android.systemui":
            continue
        label = n["text"] or (("@" + n["desc"]) if n["desc"] else "")
        if not label:
            continue
        label = label.replace("\n", " ")[:60]
        seen.append(f"{label} [{n['cx']},{n['cy']}]")
    return " | ".join(seen[:limit])


def find(pattern, nth=0, area=None):
    """First node whose text or description fully matches the regex (case-insensitive)."""
    rx = re.compile(pattern, re.I | re.S)
    hits = []
    for n in nodes():
        if (n["text"] and rx.fullmatch(n["text"])) or (n["desc"] and rx.fullmatch(n["desc"])):
            x1, y1, x2, y2 = n["box"]
            if x2 <= x1 or y2 <= y1:
                continue
            if area and not area(n):
                continue
            hits.append(n)
    if not hits:
        return None
    return hits[nth] if -len(hits) <= nth < len(hits) else None


def wait(pattern, secs=20, **kw):
    end = time.time() + secs
    while True:
        n = find(pattern, **kw)
        if n or time.time() > end:
            return n
        time.sleep(1)


def tap(pattern, secs=8, nth=0, pause=2.0, **kw):
    n = wait(pattern, secs, nth=nth, **kw)
    if not n:
        log(f"  NOT FOUND: {pattern!r}")
        return False
    d.click(n["cx"], n["cy"])
    time.sleep(pause)
    return True


def tap_xy(x, y, pause=1.5):
    d.click(x, y)
    time.sleep(pause)


def long_tap(pattern, secs=8, **kw):
    n = wait(pattern, secs, **kw)
    if not n:
        log(f"  NOT FOUND (long press): {pattern!r}")
        return False
    d.long_click(n["cx"], n["cy"], 0.9)
    time.sleep(2)
    return True


def size():
    return d.window_size()


def swipe(fx1, fy1, fx2, fy2, secs=0.25, pause=1.5):
    w, h = size()
    d.swipe(int(w * fx1), int(h * fy1), int(w * fx2), int(h * fy2), duration=secs)
    time.sleep(pause)


def scroll_down(pause=1.5):
    swipe(.5, .75, .5, .3, .3, pause)


def scroll_up(pause=1.5):
    swipe(.5, .35, .5, .8, .3, pause)


def back(pause=2.0):
    d.press("back")
    time.sleep(pause)


def shot(name, dump=True):
    global _n
    _n += 1
    fname = f"{_n:03d}-{name}.jpg"
    try:
        im = d.screenshot().convert("RGB")
        w, h = im.size
        scale = 360 / min(w, h)
        im = im.resize((int(w * scale), int(h * scale)))
        im.save(os.path.join(OUT, fname), quality=60)
    except Exception as e:
        log("  (screenshot failed:", e, ")")
    log(f"- shot {fname}")
    if dump:
        log("  ui:", texts())


def playback():
    """(state, position seconds, description) of the app's media session, or None."""
    s = sh("dumpsys media_session")
    for block in re.split(r"\n\s*\n|(?=\n\s{4}\S+ com\.)", s):
        pass
    i = s.find("package=" + PKG)
    if i < 0:
        return None
    chunk = s[i:i + 2500]
    m = re.search(r"state=PlaybackState \{state=(\w+)(?:\((\d+)\))?, position=(\d+)", chunk)
    if not m:
        return None
    desc = re.search(r"metadata: size=\d+, description=(.*)", chunk)
    return (m.group(1), int(m.group(3)) / 1000.0, desc.group(1)[:90] if desc else "")


def play_report(label, secs=10):
    a = playback()
    time.sleep(secs)
    b = playback()
    log(f"  PLAYBACK {label}: before={a} after={b}")
    return a, b


_seen_crashes = set()


def check(label):
    """Crashes, freezes and a dead process since the last check."""
    buf = adb("logcat", "-d", "-v", "time", "AndroidRuntime:E", "ActivityManager:E", "*:S")
    bad = []
    for m in re.finditer(r"(FATAL EXCEPTION[^\n]*\n(?:.*\n){0,30})", buf):
        if PKG in m.group(1) and m.group(1)[:200] not in _seen_crashes:
            _seen_crashes.add(m.group(1)[:200])
            bad.append(m.group(1))
    for m in re.finditer(r"(ANR in " + re.escape(PKG) + r"[^\n]*\n(?:.*\n){0,12})", buf):
        if m.group(1)[:80] not in _seen_crashes:
            _seen_crashes.add(m.group(1)[:80])
            bad.append(m.group(1))
    for b in bad:
        log(f"  !!! CRASH/ANR after {label}:")
        log("```\n" + b[:3500] + "\n```")
    return not bad


def pid():
    return sh(f"pidof {PKG}").strip()


def stop():
    sh(f"am force-stop {PKG}")
    time.sleep(1)


def not_responding():
    """The emulator's own launcher sometimes hangs and covers the app."""
    if sh("dumpsys window | grep -i 'Application Not Responding'").strip():
        tap("Wait", secs=2)


def start(extra="", pause=8):
    sh(f"am start -W -n {PKG}/.MainActivity {extra}")
    time.sleep(pause)
    not_responding()


def view(url, pause=12):
    sh(f"am start -W -a android.intent.action.VIEW -d '{url}' {PKG}")
    time.sleep(pause)


def fresh(extra="", pause=10):
    """Relaunch keeping data."""
    stop()
    start(extra, pause)


def network(on):
    v = "enable" if on else "disable"
    sh(f"svc wifi {v}; svc data {v}")
    time.sleep(6 if on else 4)
    log(f"  network {'ON' if on else 'OFF'}")


def rotate(landscape):
    sh("settings put system accelerometer_rotation 0")
    sh(f"settings put system user_rotation {1 if landscape else 0}")
    time.sleep(4)


def scenario(name, fn):
    log(f"\n## {name}")
    t = time.time()
    try:
        fn()
    except Exception:
        log("  SCENARIO ERROR (harness):")
        log("```\n" + traceback.format_exc()[-1500:] + "\n```")
        try:
            shot(name + "-error")
        except Exception:
            pass
    ok = check(name)
    log(f"  ({name}: {'no crash' if ok else 'CRASHED'}, {int(time.time() - t)}s)")
    try:
        rotate(False)
        network(True) if "OFF" in sh("settings get global wifi_on; true").upper() else None
        d.press("home")
    except Exception:
        pass


def top_area(n):
    return n["cy"] < 300


def mode():
    if find("Premium", area=top_area):
        return "yt"
    if find("Music", area=top_area):
        return "ytm"
    return None


def ensure_mode(want):
    have = mode()
    if have and have != want:
        tap("Premium" if have == "yt" else "Music", area=top_area, pause=8)
    if mode() != want:
        log(f"  could not reach {want} (on {mode()})")


def tab(name, pause=4):
    h = size()[1]
    w = size()[0]
    # Bottom dock on phones, side rail on tablets.
    return tap(name, area=lambda n: n["cy"] > h * 0.90 or n["cx"] < w * 0.08, pause=pause)


def type_text(text):
    """Types like the on-screen keyboard does (no hardware Enter)."""
    sh("input text " + text.replace(" ", "%s"))
    time.sleep(3)


def ime_search():
    """The keyboard's Search key (the editor action, not a hardware Enter)."""
    d.send_action("search")
    time.sleep(8)
    return True


def swipe_row(pattern, to_left=True):
    n = wait(pattern, 6)
    if not n:
        log(f"  NOT FOUND (swipe): {pattern!r}")
        return False
    w, _ = size()
    y = n["cy"]
    if to_left:
        d.swipe(int(w * .85), y, int(w * .05), y, duration=0.25)
    else:
        d.swipe(int(w * .15), y, int(w * .95), y, duration=0.25)
    time.sleep(1.5)
    return True


def uid():
    return sh(f"stat -c %u {PKG.join(['/data/data/', ''])}").strip()
