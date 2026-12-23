"""Search, channels, Shorts, links from other apps, rotation, large text, dark theme."""
from harness import *


def search():
    start(pause=15); ensure_mode("yt")
    tap("Search", area=top_area); d.send_keys("kurzgesagt", clear=True); time.sleep(3); shot("suggest")
    if not ime_search():
        log("  keyboard search key not found")
    shot("results")
    tap("Kurzgesagt.*", secs=5, pause=8); shot("channel")
    for t in ["Videos", "Shorts", "Playlists"]:
        if tap(t, secs=3, pause=6):
            shot("channel-" + t)
    back(); back(); back(); shot("after-backs")


def search_hardware_enter():
    fresh(); ensure_mode("yt")
    tap("Search", area=top_area); d.send_keys("big buck bunny", clear=True); time.sleep(3)
    sh("input keyevent 66"); time.sleep(8); shot("hardware-enter"); log("  mode after hardware Enter:", mode())


def overlay_touch_through():
    fresh(); ensure_mode("yt")
    tap("Notifications", area=top_area, pause=3); shot("notifications")
    w, h = size()
    tap_xy(w // 2, int(h * .3), 6); shot("tap-empty-area-of-notifications")
    fresh(); ensure_mode("yt"); tap("Search", area=top_area); back(1); 
    shot("search-empty"); tap_xy(w // 2, int(h * .45), 5); shot("tap-empty-area-of-search")
    fresh(); ensure_mode("yt"); tab("You"); tap("Watch later"); tap_xy(w // 2, int(h * .25), 6); shot("tap-empty-area-of-empty-watchlater")


def shorts():
    fresh(); ensure_mode("yt"); tab("Shorts", 15); shot("shorts"); log("  ", playback())
    swipe(.5, .75, .5, .2, .2, 6); shot("shorts-next")
    swipe(.5, .75, .5, .2, .2, 6); shot("shorts-next-2")
    rotate(True); shot("shorts-landscape"); rotate(False); shot("shorts-portrait")
    if tap(r"Comments.*", secs=3):
        shot("shorts-comments"); back()
    tab("Home"); shot("home-after-shorts")


def links():
    for name, url in [("youtu.be", "https://youtu.be/aqz-KE-bpKQ?t=30"), ("shorts-link", "https://www.youtube.com/shorts/jNQXAC9IVRw"),
                      ("music-link", "https://music.youtube.com/watch?v=9bZkp7q19f0"), ("no-id-link", "https://www.youtube.com/watch?x=1"),
                      ("bad-id", "https://www.youtube.com/watch?v=00000000000")]:
        stop(); view(url, pause=18); shot("cold-" + name)
        log("  playback:", playback())
    view("https://youtu.be/eRsGyueVLvQ", pause=12); shot("warm-second-link")
    back(3); shot("back-after-link")
    stop(); sh(f"am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'hello no link here' {PKG}/.MainActivity"); time.sleep(5); shot("share-plain-text")
    stop(); sh(f"am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'look https://youtu.be/aqz-KE-bpKQ' {PKG}/.MainActivity"); time.sleep(12); shot("share-link-text")
    stop(); sh(f"am start -W -a android.media.action.MEDIA_PLAY_FROM_SEARCH --es query 'daft punk' {PKG}/.MainActivity"); time.sleep(20); shot("voice-play"); log("  ", playback())
    for dest in ["search", "subscriptions", "shorts", "music"]:
        stop(); start(f"--es destination {dest}", pause=10); shot("shortcut-" + dest)
    stop(); start(pause=8); ensure_mode("yt")


def music_browse():
    fresh(); ensure_mode("ytm"); shot("ytm")
    tap("Search", area=top_area); d.send_keys("daft punk", clear=True); time.sleep(3); shot("ytm-suggest")
    ime_search(); shot("ytm-results")
    for t in ["Songs", "Videos", "Albums", "Artists", "Playlists"]:
        if tap(t, secs=2, pause=5):
            shot("ytm-filter-" + t)
    tap("Artists", secs=2); tap("Daft Punk", secs=4, pause=8); shot("ytm-artist"); scroll_down(); shot("ytm-artist-2")
    back(); back(); back()
    fresh(); ensure_mode("ytm"); tab("Explore", 8); tap("Charts", secs=4, pause=8); shot("ytm-charts"); back()
    tap("Moods & genres", secs=4, pause=8); shot("ytm-moods"); back()
    tap("New releases", secs=4, pause=8); shot("ytm-newreleases"); 
    tap("Profile", area=top_area, pause=4); shot("ytm-profile")


def appearance():
    fresh(); ensure_mode("yt")
    sh("cmd uimode night yes"); time.sleep(4); shot("dark-home"); fresh(); shot("dark-home-restarted"); tab("You"); shot("dark-you")
    sh("cmd uimode night no"); time.sleep(3)
    sh("settings put system font_scale 1.5"); time.sleep(3); fresh()
    shot("font-home"); tab("Subscriptions"); shot("font-subs"); tab("You"); shot("font-you")
    tap("Settings", secs=3) or (scroll_down() or tap("Settings", secs=3)); shot("font-settings")
    ensure_mode("yt"); fresh(); ensure_mode("ytm"); shot("font-ytm"); ensure_mode("yt")
    sh("settings put system font_scale 1.0")


def rotation_pages():
    fresh(); ensure_mode("yt")
    rotate(True); shot("land-home"); tab("Subscriptions") or tap("Subscriptions", secs=2); shot("land-subs")
    tap("You", secs=3); shot("land-you"); tap("Search", secs=3); shot("land-search"); back(); back()
    rotate(False)


SCENARIOS = [("search", search), ("search_hardware_enter", search_hardware_enter), ("overlay_touch_through", overlay_touch_through),
             ("shorts", shorts), ("links", links), ("music_browse", music_browse), ("appearance", appearance), ("rotation_pages", rotation_pages)]
