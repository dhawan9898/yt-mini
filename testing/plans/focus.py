"""Second look at what round two could not reach or showed as suspicious."""
from harness import *
from seed import seed


def you(page):
    fresh(); ensure_mode("yt"); tab("You"); tap(page, pause=3)


def setup():
    start(pause=10); seed(); start(pause=15)


def notifications_touch_through():
    fresh(); ensure_mode("yt"); shot("home-under")
    for i, fy in enumerate([.2, .3, .75]):
        fresh(); ensure_mode("yt")
        tap("Notifications", area=top_area, pause=3); shot(f"notifications-{i}")
        w, h = size(); tap_xy(w // 2, int(h * fy), 5); shot(f"after-empty-tap-{i}")
    fresh(); ensure_mode("yt"); tap("Notifications", area=top_area, pause=3); scroll_down(); scroll_up(); shot("notifications-after-scroll")


def theme_then_back():
    fresh(); ensure_mode("yt"); tab("You")
    for _ in range(3):
        if find("Settings"):
            break
        scroll_down()
    tap("Settings", pause=3); tap("Dark", secs=3, pause=3); shot("dark-chosen"); back(3); shot("back-once")
    tap("Settings", secs=3, pause=3); tap("System", secs=3); back(3); shot("back-after-system")


def playlists():
    you("Playlists"); shot("playlists")
    tap("New playlist", secs=3); tap("Create", secs=3); shot("create-empty-name")
    type_text("Road trip"); tap("Create", secs=3); shot("duplicate-name")
    tap("New playlist", secs=2); type_text("A very long playlist name that goes on and on and on for testing"); tap("Create", secs=3); shot("long-name")
    tap("Road trip", pause=3); shot("playlist")
    swipe_row("Sintel"); shot("dup-removed"); tap("Undo", secs=3); shot("dup-undone")
    hs = sorted([n for n in nodes() if n["desc"] == "Drag to reorder"], key=lambda n: n["cy"])
    if len(hs) > 2:
        d.drag(hs[0]["cx"], hs[0]["cy"], hs[2]["cx"], hs[2]["cy"] + 30, duration=1.5); time.sleep(2); shot("after-drag")
        you("Playlists"); tap("Road trip", pause=3); shot("order-after-restart")
    tap("Rename", secs=3); type_text("X"); shot("rename"); tap("OK|Rename|Save", secs=3); shot("renamed")
    tap("Delete playlist", secs=3); shot("delete-confirm"); tap("Delete", secs=3, pause=3); shot("after-delete")
    tap("Nothing yet", secs=3, pause=3); shot("empty-playlist"); tap("Play all", secs=2, pause=3); shot("empty-playlist-playall")


def history():
    you("View all"); shot("history")
    swipe_row("Sintel"); shot("history-swiped"); tap("Undo", secs=3); shot("history-undone")
    tap("Search watch history", secs=3); type_text("tears"); shot("history-search")
    swipe_row("Tears of Steel"); shot("history-search-swiped"); tap("Undo", secs=3); shot("history-search-undone")
    type_text("zzzz"); shot("history-no-match")
    you("View all"); tap("Pause watch history", secs=3); shot("history-paused"); tap("Turn on watch history", secs=3)
    tap("Clear watch history", secs=3); shot("history-clear-confirm"); tap("Clear", secs=3); shot("history-empty")
    fresh(); ensure_mode("yt"); tab("You"); shot("you-after-clear")


def video_menu():
    fresh(); ensure_mode("yt")
    tap("Options", secs=10, pause=2); tap("Not interested", secs=3, pause=1); shot("not-interested"); tap("Undo", secs=3); shot("not-interested-undone")
    tap("Options", secs=5); tap("Add to queue", secs=3, pause=2); shot("add-to-queue-nothing-playing")
    fresh(); ensure_mode("yt"); tap("Options", secs=8); tap("Share", secs=3, pause=4); shot("share-sheet"); back()


def subscribe_blank_channel():
    # A video whose details never arrived has an empty channel name: what does Subscribe do then?
    fresh(); view("https://youtu.be/aqz-KE-bpKQ", pause=20); tap("Subscribe", secs=5, pause=3); shot("subscribed-blank")
    fresh(); ensure_mode("yt"); tab("Subscriptions", 10); shot("subs-after")


def delete_then_history():
    fresh(); ensure_mode("yt"); tab("You"); tap("Downloads", pause=3); tap("Test Short Clip", pause=6); log("  ", playback())
    back(3); shot("downloads-after-play")
    row = find("Test Short Clip")
    opts = sorted([n for n in nodes() if re.fullmatch("Options|More options|More", n["desc"] or "")], key=lambda n: abs(n["cy"] - (row["cy"] if row else 0)))
    if row and opts:
        d.click(opts[0]["cx"], opts[0]["cy"]); time.sleep(2); shot("download-menu")
        tap(r"(Delete|Remove).*", secs=3); shot("after-delete")
        tap("Delete|Remove", secs=2)
    time.sleep(10)
    stop(); you("View all"); shot("history-after-delete")
    tap("Test Short Clip", pause=15); shot("play-deleted-from-history"); log("  ", playback())


def resume_mid_video():
    fresh(); you("Downloads"); tap("Test Long Video", pause=5)
    a = playback(); log("  start:", a)
    # seek back to the start so there is room to run
    d.double_click(int(size()[0] * .15), int(size()[1] * .18), 0.1); time.sleep(30)
    a = playback(); log("  before kill:", a); stop(); start(pause=12); shot("relaunched"); ensure_mode("yt")
    for _ in range(3):
        if find("Continue watching"):
            break
        scroll_down()
    shot("continue-shelf"); you("Downloads"); tap("Test Long Video", pause=6); log(f"  RESUME: before {a} after {playback()}")


def music_layouts():
    fresh(); ensure_mode("ytm"); tab("Library", 5); tap("Test Song One", pause=8)
    n = find("Test Song One", area=lambda n: n["cy"] > size()[1] * .7)
    if n:
        d.click(n["cx"], n["cy"]); time.sleep(4)
    shot("music-player")
    tap("Up next", secs=3, pause=3); shot("up-next"); swipe_row("Test Song Two"); shot("up-next-swiped"); tap("Undo", secs=3); shot("up-next-undone")
    rotate(True); shot("music-landscape-panel"); tap("Up next", secs=2); shot("music-landscape"); rotate(False)


SCENARIOS = [("setup", setup), ("notifications_touch_through", notifications_touch_through), ("theme_then_back", theme_then_back),
             ("playlists", playlists), ("history", history), ("video_menu", video_menu), ("delete_then_history", delete_then_history),
             ("resume_mid_video", resume_mid_video), ("music_layouts", music_layouts), ("subscribe_blank_channel", subscribe_blank_channel)]
