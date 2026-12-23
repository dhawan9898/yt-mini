"""Speed and endurance measurements on a running emulator. usage: perf.py speed|endurance cand.apk base.apk"""
import json, random, re, statistics, subprocess, sys, time

PKG = "com.nexusstream.app"
ACT = PKG + "/.MainActivity"
IDS = ["jNQXAC9IVRw", "dQw4w9WgXcQ", "9bZkp7q19f0", "kJQP7kiw5Fk", "OPf0YbXqDm0", "fJ9rUzIMcZQ"]
mode, APKS = sys.argv[1], {"candidate": sys.argv[2], "release310": sys.argv[3]}


def adb(*a, timeout=120):
    try:
        return subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace", timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        print("TIMEOUT adb", a[:4], flush=True)
        return ""


def sh(c, timeout=120):
    return adb("shell", c, timeout=timeout)


def out(kind, **kw):
    print("PERF", json.dumps({"kind": kind, **kw}), flush=True)


def pid():
    return sh(f"pidof {PKG}").strip()


def nodes():
    for _ in range(2):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", timeout=40)
        x = sh("cat /sdcard/ui.xml")
        if "<node" in x:
            res = []
            for m in re.finditer(r'<node [^>]*?text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
                t, d, x1, y1, x2, y2 = m.groups()
                res.append((t, d, (int(x1) + int(x2)) // 2, (int(y1) + int(y2)) // 2))
            return res
        time.sleep(2)
    return []


def labels(tag):
    seen = [t or d for t, d, _, _ in nodes() if t or d]
    out("screen", at=tag, labels=seen[:18])


def find(label, lowest=False):
    hits = [(x, y) for t, d, x, y in nodes() if label.lower() in (t.lower(), d.lower())]
    if not hits:
        return None
    return max(hits, key=lambda p: p[1]) if lowest else hits[0]


W, H = 1080, 2400


def tap(p, wait=1.5):
    sh(f"input tap {p[0]} {p[1]}")
    time.sleep(wait)


def swipe(x1, y1, x2, y2, ms=250, wait=0.8):
    sh(f"input swipe {int(x1*W)} {int(y1*H)} {int(x2*W)} {int(y2*H)} {ms}")
    time.sleep(wait)


def up():
    swipe(.5, .75, .5, .3)


def down():
    swipe(.5, .35, .5, .8)


def back(wait=1.5):
    sh("input keyevent KEYCODE_BACK")
    time.sleep(wait)


def start(dest=None, wait=8):
    r = sh(f"am start -W -n {ACT}" + (f" --es destination {dest}" if dest else ""))
    time.sleep(wait)
    return r


def open_video(i, wait=10):
    sh(f"am start -W -a android.intent.action.VIEW -d 'https://www.youtube.com/watch?v={IDS[i % len(IDS)]}' {PKG}")
    time.sleep(wait)


def stop():
    sh(f"am force-stop {PKG}")
    time.sleep(2)


def install(apk):
    adb("uninstall", PKG)
    r = adb("install", "-g", apk, timeout=300)
    if "Success" not in r:
        sys.exit("install failed " + r)
    start(wait=30)
    out("installed", apk=apk, version=re.findall(r"version(?:Name|Code)=\S+", sh(f"dumpsys package {PKG}"))[:2])
    stop()
    out("compile", result=sh(f"cmd package compile -m speed-profile -f {PKG}", timeout=600).strip())


def item(i, prefix):
    v = IDS[i % len(IDS)]
    return {"id": f"{prefix}{i:05d}xxxxxxxxx"[:11], "title": f"Saved video number {i} with a fairly long title for two lines",
            "artist": f"Channel {i % 40}", "videoUrl": f"https://www.youtube.com/watch?v={v}",
            "art": f"https://i.ytimg.com/vi/{v}/hqdefault.jpg?n={prefix}{i}", "duration": 200000 + i,
            "views": f"{i}K views", "date": "1 year ago", "source": f"https://www.youtube.com/watch?v={v}",
            "c1": -12000000, "c2": -14000000, "chUrl": f"https://www.youtube.com/channel/UC{i % 40:022d}"}


def seed():
    """A heavy user's library, written straight into the app's preferences (needs a rooted emulator)."""
    esc = lambda s: s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;")
    lists = {"history": [item(i, "h") for i in range(500)], "liked": [item(i, "l") for i in range(500)],
             "saved": [item(i, "s") for i in range(300)],
             "playlists": [{"id": f"p{n}", "name": f"Playlist {n}", "items": [item(i, f"p{n}_") for i in range(60)]} for n in range(20)]}
    xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n" + "".join(
        f'<string name="{k}">{esc(json.dumps(v))}</string>\n' for k, v in lists.items()) + "</map>\n"
    open("/tmp/nexus_library.xml", "w").write(xml)
    stop()
    adb("push", "/tmp/nexus_library.xml", "/data/local/tmp/lib.xml")
    d = f"/data/data/{PKG}"
    u = sh(f"stat -c %u {d}").strip()
    sh(f"mkdir -p {d}/shared_prefs; cp /data/local/tmp/lib.xml {d}/shared_prefs/nexus_library.xml; "
       f"chown -R {u}:{u} {d}/shared_prefs; restorecon -R {d}/shared_prefs")
    out("seeded", bytes=len(xml), uid=u, check=sh(f"ls -l {d}/shared_prefs/nexus_library.xml").strip()[:80])


def cold_starts(build, lib, n=8):
    times, skipped = [], []
    for _ in range(n):
        stop()
        sh("logcat -c")
        m = re.search(r"TotalTime: (\d+)", start(wait=7))
        if m:
            times.append(int(m.group(1)))
        skipped.append(sum(map(int, re.findall(r"Skipped (\d+) frames", sh(f"logcat -d --pid={pid() or 1}")))))
    out("cold_start", build=build, library=lib, ms=times, skipped_frames=skipped)


def frames(build, name, action):
    sh(f"dumpsys gfxinfo {PKG} reset")
    before = pid()
    action()
    time.sleep(1)
    g = sh(f"dumpsys gfxinfo {PKG}")
    num = lambda p: int(re.search(p, g).group(1)) if re.search(p, g) else None
    out("frames", build=build, scenario=name, total=num(r"Total frames rendered: (\d+)"),
        janky=num(r"Janky frames: (\d+)"), p50=num(r"50th percentile: (\d+)"), p90=num(r"90th percentile: (\d+)"),
        p95=num(r"95th percentile: (\d+)"), p99=num(r"99th percentile: (\d+)"),
        frozen=num(r"Number Frozen frames: (\d+)"), slow_ui=num(r"Number Slow UI thread: (\d+)"),
        restarted=before != pid())


def scenarios(build):
    start(wait=20)
    labels("home")
    frames(build, "home_scroll", lambda: [up() for _ in range(8)] + [down() for _ in range(8)])
    start(wait=3)
    tabs = [find(n, lowest=True) for n in ("Subscriptions", "You", "Home")]
    out("found", tabs=tabs)
    if all(tabs):
        frames(build, "tab_switching", lambda: [tap(t, 1.2) for _ in range(5) for t in tabs])
        tap(tabs[1], 3)
        h = find("History") or find("View all")
        if h:
            tap(h, 4)
            labels("history")
            frames(build, "history_scroll_500", lambda: [up() for _ in range(12)] + [down() for _ in range(6)])
            frames(build, "page_back_and_open", lambda: [(back(), tap(h, 2)) for _ in range(5)])
            back()
        tap(tabs[2])
    frames(build, "search_open_close", lambda: [(start("search", 2), back(), back()) for _ in range(4)])
    stop()
    start(wait=10)
    open_video(0, 15)
    labels("watch")
    out("media", state=re.findall(r"state=PlaybackState \{state=\w+\(?\d*\)?", sh("dumpsys media_session"))[:2])

    def minimise_expand():
        for _ in range(5):
            swipe(.5, .15, .5, .85, 300, 1.5)
            tap((int(W * .35), int(H * .86)), 1.5)
    frames(build, "player_minimise_expand", minimise_expand)
    labels("after_player")
    stop()
    start("music", 15)
    labels("music")
    frames(build, "music_scroll", lambda: [up() for _ in range(8)] + [down() for _ in range(8)])
    stop()
    start("shorts", 15)
    frames(build, "shorts_swipe", lambda: [swipe(.5, .75, .5, .2, 200, 2) for _ in range(8)])
    stop()


def mem(build, cycle):
    p = pid()
    if p:
        sh(f"kill -10 {p.split()[0]}")  # ART runs a GC on SIGUSR1
        time.sleep(4)
    m = sh(f"dumpsys meminfo {PKG}")
    num = lambda pat: int(re.search(pat, m).group(1)) if re.search(pat, m) else None
    out("mem", build=build, cycle=cycle, pid=p, pss_kb=num(r"TOTAL PSS:\s+(\d+)"), java_kb=num(r"Java Heap:\s+(\d+)"),
        native_kb=num(r"Native Heap:\s+(\d+)"), graphics_kb=num(r"Graphics:\s+(\d+)"), views=num(r"Views:\s+(\d+)"),
        activities=num(r"Activities:\s+(\d+)"), webviews=num(r"WebViews:\s+(\d+)"),
        threads=num_threads(p), fds=sh(f"ls /proc/{p.split()[0]}/fd | wc -l").strip() if p else None)


def num_threads(p):
    if not p:
        return None
    m = re.search(r"Threads:\s+(\d+)", sh(f"cat /proc/{p.split()[0]}/status"))
    return int(m.group(1)) if m else None


def long_session(build, cycles):
    start(wait=15)
    mem(build, 0)
    for c in range(1, cycles + 1):
        start("subscriptions", 4)
        up()
        start("shorts", 6)
        for _ in range(3):
            swipe(.5, .75, .5, .2, 200, 2)
        start("search", 3)
        back(); back()
        open_video(c, 10)
        up(); down()
        swipe(.5, .15, .5, .85, 300, 2)
        start("music", 6)
        up(); up()
        back()
        start(wait=2)
        you = find("You", lowest=True)
        if you:
            tap(you, 2)
            h = find("History") or find("View all")
            if h:
                tap(h, 3)
                for _ in range(5):
                    up()
                back()
        if c % 2 == 0:
            mem(build, c)


def monkey(build, seed_no, events):
    stop()
    start(["shorts", "music", "subscriptions", None, None][seed_no % 5], 8)
    t = time.time()
    r = sh(f"monkey -p {PKG} -s {1000 + seed_no} --throttle 100 --pct-syskeys 0 --pct-majornav 8 --pct-nav 4 "
           f"--pct-touch 45 --pct-motion 25 -v {events}", timeout=1500)
    done = re.search(r"Events injected: (\d+)", r)
    bad = [l for l in r.splitlines() if re.search(r"// CRASH|// NOT RESPONDING|// Short Msg|// Long Msg|aborted", l)]
    out("monkey", build=build, seed=1000 + seed_no, injected=done and int(done.group(1)), seconds=int(time.time() - t), problems=bad[:8])
    mem(build, f"monkey{seed_no}")


def report_log(build, path):
    log = open(path, errors="replace").read().splitlines()
    shown = 0
    for i, l in enumerate(log):
        if ("FATAL EXCEPTION" in l and any(PKG in x for x in log[i:i + 4])) or f"ANR in {PKG}" in l or \
                ("Fatal signal" in l and "nexusstream" in l) or "OutOfMemoryError" in l:
            shown += 1
            if shown <= 12:
                print(f"TRACE[{build}] ----")
                print("\n".join(f"TRACE[{build}] {x[:260]}" for x in log[i:i + 40]))
    skipped = [int(m.group(1)) for l in log for m in [re.search(r"Skipped (\d+) frames", l)] if m]
    davey = [int(m.group(1)) for l in log for m in [re.search(r"Davey! duration=(\d+)ms", l)] if m]
    out("log", build=build, crash_or_anr_blocks=shown, skipped_msgs=len(skipped), worst_skipped=max(skipped, default=0),
        davey=len(davey), worst_davey_ms=max(davey, default=0))


adb("wait-for-device")
adb("root")
time.sleep(5)
adb("wait-for-device")
W, H = map(int, re.search(r"(\d+)x(\d+)", sh("wm size")).groups())
out("device", size=[W, H], cpu=sh("nproc").strip(), mem=sh("grep MemTotal /proc/meminfo").strip())
adb("logcat", "-G", "16M")
time.sleep(60)  # let the fresh emulator settle: its own launcher can stall on first boot
sh("settings put global hide_error_dialogs 1")  # a system dialog over the app ruins frame numbers; ANRs still reach logcat


def logged(build, fn):
    sh("logcat -c")
    f = open(f"/tmp/{build}.log", "w")
    p = subprocess.Popen(["adb", "logcat", "-v", "time"], stdout=f, stderr=subprocess.STDOUT)
    try:
        fn()
    except Exception as e:  # keep what was measured
        out("error", build=build, error=repr(e))
    p.terminate()
    f.close()
    report_log(build, f"/tmp/{build}.log")


if mode == "speed":
    for rnd, order in enumerate((["release310", "candidate"], ["candidate", "release310"])):
        for build in order:
            out("round", n=rnd, build=build)
            install(APKS[build])
            cold_starts(build, "empty")
            seed()
            start(wait=15)
            cold_starts(build, "heavy")
            try:
                scenarios(build)
            except Exception as e:
                out("error", build=build, error=repr(e))
elif mode.startswith("leak"):
    build = "release310" if "release" in mode else "candidate"
    install(APKS[build])
    seed()

    def acts():
        return int((re.findall(r"Activities:\s+(\d+)", sh(f"dumpsys meminfo {PKG}")) or ["0"])[0])

    def run():
        long_session(build, 8)
        out("records", build=build, activities=acts(),
            tasks=[l.strip()[:200] for l in sh("dumpsys activity activities").splitlines() if "ActivityRecord{" in l and PKG in l][:12])
        out("a11y", state=sh("dumpsys accessibility | grep -iE 'uiautomation|Bound services|Enabled services'").strip()[:400])
        if acts() < 3:
            out("result", build=build, leaked=False)
            return
        p = pid().split()[0]
        sh(f"kill -10 {p}")
        time.sleep(5)
        sh(f"am dumpheap {p} /data/local/tmp/app.hprof", timeout=300)
        time.sleep(30)
        adb("pull", "/data/local/tmp/app.hprof", "app.hprof", timeout=300)
        r = subprocess.run(["shark-cli-2.14/bin/shark-cli", "--hprof", "app.hprof", "analyze"], capture_output=True, text=True, timeout=900)
        print("\n".join("SHARK " + l[:240] for l in (r.stdout + r.stderr).splitlines()[:600]), flush=True)
    logged(build, run)
else:
    build = {"endurance-candidate": "candidate", "endurance-release": "release310"}[mode]
    install(APKS[build])
    seed()

    def run():
        long_session(build, 30)
        stop()
        for s in range(5):
            monkey(build, s, 5000)
        start(wait=10)
        mem(build, "after_all")
    logged(build, run)
