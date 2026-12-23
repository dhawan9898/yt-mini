"""Playback of real local files through the app's own player, resume, offline, background, music player."""
from harness import *
from seed import seed

LONG = r"Test Long Video"


def open_downloads():
    ensure_mode("yt")
    tab("You")
    tap("Downloads", pause=3)


def setup():
    start(pause=10); seed(); start(pause=15)
    shot("home-seeded")
    scroll_down(); shot("home-seeded-2")


def play_download():
    fresh(); open_downloads(); shot("downloads")
    tap(LONG, pause=8); shot("playing")
    play_report("download playing", 8)
    w, h = size()
    tap_xy(w // 2, int(h * .18), 1.0); shot("controls")
    tap("Pause", secs=4, pause=2); play_report("after pause", 4)
    tap("Play", secs=4, pause=2); play_report("after play", 4)
    a = playback()
    d.double_click(int(w * .8), int(h * .18), 0.1); time.sleep(3)
    log(f"  double tap right: before={a} after={playback()}")
    scroll_down(); shot("watch-below"); scroll_up()


def controls_rotation():
    fresh(); open_downloads(); tap(LONG, pause=6)
    rotate(True); shot("landscape"); play_report("landscape", 5)
    w, h = size(); tap_xy(w // 2, h // 2, 1.0); shot("landscape-controls")
    rotate(False); shot("portrait-again"); play_report("portrait again", 4)
    tap("Fullscreen", secs=3) or (tap_xy(540, 430, 1) or tap("Fullscreen", secs=3)); time.sleep(3); shot("fullscreen-button")
    back(3); shot("after-back-from-fullscreen")
    back(3); shot("mini-player"); play_report("mini player", 5)
    tap(LONG, pause=4); shot("expanded-again")


def background():
    fresh(); open_downloads(); tap(LONG, pause=6)
    d.press("home"); time.sleep(5); shot("home-button")
    log("  pip:", "mInPictureInPictureMode=true" in sh("dumpsys activity activities") or "pinned" in sh("dumpsys activity activities | grep -i windowingMode=pinned | head -2"))
    play_report("in background", 8)
    sh("cmd statusbar expand-notifications"); time.sleep(3); shot("notification"); sh("cmd statusbar collapse")
    sh("input keyevent 127"); time.sleep(2); play_report("media key pause", 3)
    sh("input keyevent 126"); time.sleep(2); play_report("media key play", 3)
    start(pause=5); shot("back-in-app")
    sh("input keyevent 26"); time.sleep(8); play_report("screen off", 8); sh("input keyevent 26"); time.sleep(1); sh("wm dismiss-keyguard"); time.sleep(3); shot("screen-on")


def end_and_next():
    fresh(); open_downloads(); tap("Test Short Clip", pause=5)
    time.sleep(30); shot("after-short-ended"); log("  after end:", playback())


def restart_resume():
    fresh(); open_downloads(); tap(LONG, pause=5)
    log("  playing:", playback()); time.sleep(40)
    a = playback(); log("  before kill:", a)
    stop(); start(pause=12); shot("relaunched"); log("  relaunched:", playback())
    open_downloads(); tap(LONG, pause=8); b = playback(); log(f"  RESUME: killed at {a}, reopened at {b}"); shot("resumed")
    # Android killing the process in the background, then coming back from Recents
    d.press("home"); time.sleep(3); sh("input keyevent 127"); time.sleep(2)
    sh(f"am kill {PKG}"); time.sleep(3); start(pause=10); shot("after-am-kill"); log("  after am kill:", playback(), "pid", pid())


def offline_playback():
    fresh(); network(False); fresh(pause=10); shot("offline-home")
    open_downloads(); tap(LONG, pause=8); shot("offline-play"); play_report("offline download", 8)
    rotate(True); shot("offline-landscape"); rotate(False)
    back(3); shot("offline-mini")
    network(True)


def music_player():
    fresh(); ensure_mode("ytm"); tab("Library", 5); shot("ytm-library")
    tap("Test Song One", pause=8); shot("ytm-after-tap"); play_report("song", 6)
    tap(r"Test Song One", pause=4, area=lambda n: n["cy"] > size()[1] * .7); shot("music-player")
    tap("Pause", secs=3); play_report("song paused", 3); tap("Play", secs=3); play_report("song resumed", 3)
    if tap(r"Next.*", secs=3, pause=4):
        shot("after-next"); play_report("after next", 4)
    if tap(r"Previous.*", secs=3, pause=4):
        log("  after previous:", playback())
    for t in [r"Up next", r"Lyrics", r"Related"]:
        if tap(t, secs=3, pause=4):
            shot("panel-" + t)
    rotate(True); shot("music-landscape"); rotate(False); shot("music-portrait")
    back(2); back(2); shot("music-mini")
    stop(); start(pause=10); shot("music-after-restart"); log("  after restart:", playback())


def delete_then_history():
    fresh(); open_downloads()
    swipe_row("Test Short Clip") ; shot("download-swiped")
    time.sleep(8); tap("Back", secs=2); tab("You"); tap("History", pause=3); shot("history")
    tap("Test Short Clip", pause=15); shot("play-deleted-from-history"); log("  ", playback())


SCENARIOS = [("setup", setup), ("play_download", play_download), ("controls_rotation", controls_rotation),
             ("background", background), ("end_and_next", end_and_next), ("restart_resume", restart_resume),
             ("offline_playback", offline_playback), ("music_player", music_player), ("delete_then_history", delete_then_history)]
