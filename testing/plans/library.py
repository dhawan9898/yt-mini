"""Library lists, swipe and Undo, reorder, playlists, subscriptions, settings."""
from harness import *
from seed import seed


def you(page):
    fresh(); ensure_mode("yt"); tab("You"); tap(page, pause=3)


def setup():
    start(pause=10); seed(); start(pause=15); ensure_mode("yt")
    shot("home-seeded"); tab("You"); shot("you-seeded")


def continue_watching():
    fresh(); ensure_mode("yt")
    for _ in range(3):
        if find("Continue watching"):
            break
        scroll_down()
    shot("continue-shelf")
    n = find("Continue watching")
    if n:
        long_tap("Test Long Video"); shot("continue-menu")
        if tap("Remove from Continue watching", secs=3, pause=1):
            shot("continue-removed"); tap("Undo", secs=3); shot("continue-undone")


def history():
    you("History"); shot("history")
    swipe_row("Sintel"); shot("history-swiped"); tap("Undo", secs=3); shot("history-undone")
    swipe_row("Sintel", to_left=False); shot("history-swiped-right"); tap("Undo", secs=2)
    tap("Search watch history", secs=3); d.send_keys("tears", clear=True); time.sleep(2); shot("history-search")
    swipe_row("Tears of Steel"); shot("history-search-swiped"); tap("Undo", secs=3); shot("history-search-undone")
    d.send_keys("zzzz", clear=True); time.sleep(2); shot("history-no-match"); back(); 
    you("History"); tap("Pause watch history", secs=3); shot("history-paused")
    tap("Turn on watch history", secs=3)
    tap("Clear watch history", secs=3); shot("history-clear-confirm"); tap("Clear", secs=3); shot("history-empty")
    back(); shot("you-after-clear")


def watch_later_and_liked():
    you("Watch later"); shot("watchlater")
    swipe_row("Sintel"); shot("wl-swiped"); tap("Undo", secs=3); shot("wl-undone")
    swipe_row("Sintel"); time.sleep(8); back(); tap("Watch later"); shot("wl-reopened")
    tap("Play all", pause=12); shot("wl-play-all"); 
    you("Liked videos"); shot("liked")
    for t in ["Big Buck Bunny", "Sintel", "Tears of Steel"]:
        if find(t):
            swipe_row(t)
    shot("liked-emptied")


def playlists():
    you("Playlists"); shot("playlists")
    tap("New playlist", secs=3); shot("new-playlist"); tap("Create", secs=3); shot("create-empty-name")
    if not find("New playlist"):
        log("  dialog closed after Create with empty name")
    else:
        d.send_keys("Road trip", clear=True); time.sleep(1); tap("Create", secs=3); shot("duplicate-name")
        tap("New playlist", secs=2); d.send_keys("A very long playlist name that goes on and on and on for testing", clear=True); tap("Create", secs=3)
    shot("playlists-after")
    tap("Road trip", pause=3); shot("playlist")
    # two copies of Sintel: remove one only
    swipe_row("Sintel"); shot("dup-removed"); tap("Undo", secs=3); shot("dup-undone")
    hs = sorted([n for n in nodes() if n["desc"] == "Drag to reorder"], key=lambda n: n["cy"])
    if len(hs) > 2:
        a, b = hs[0], hs[2]
        d.drag(a["cx"], a["cy"], b["cx"], b["cy"] + 20, duration=1.5); time.sleep(2); shot("after-drag")
        fresh(); ensure_mode("yt"); tab("You"); tap("Playlists"); tap("Road trip"); shot("order-after-restart")
    tap("Rename", secs=3); d.send_keys("Renamed list", clear=True); time.sleep(1); shot("rename"); tap("OK|Rename|Save", secs=3); shot("renamed")
    tap("Delete playlist", secs=3); shot("delete-confirm"); tap("Delete", secs=3); shot("after-delete")
    tap("Nothing yet", secs=3, pause=3); shot("empty-playlist"); tap("Play all", secs=2); shot("empty-playlist-playall")


def video_menu():
    fresh(); ensure_mode("yt")
    tap("Options", secs=10, pause=2); shot("menu")
    tap("Save to Watch later", secs=3, pause=1); shot("saved-notice"); tap("View", secs=3, pause=3); shot("view-watch-later")
    back(); tap("Options", secs=5); tap("Save to playlist", secs=3); shot("save-to-playlist"); back(); back()
    tap("Options", secs=5, nth=1); tap("Not interested", secs=3, pause=1); shot("not-interested"); tap("Undo", secs=3); shot("not-interested-undone")
    tap("Options", secs=5); tap("Add to queue", secs=3, pause=2); shot("add-to-queue-nothing-playing")
    tap("Options", secs=5); tap(r"Don't recommend.*", secs=3, pause=2); shot("dont-recommend")
    tap("Options", secs=5); tap("Share", secs=3, pause=4); shot("share-sheet"); back()


def subscriptions():
    fresh(); ensure_mode("yt"); tab("Subscriptions", 15); shot("subs")
    for chip in ["Today", "This week", "Unwatched"]:
        if tap(chip, secs=3):
            shot("subs-" + chip)
    network(False); fresh(pause=8); tab("Subscriptions", 12); shot("subs-offline")
    tab("Home", 3); tab("Subscriptions", 6); shot("subs-offline-again")
    network(True); tab("Home", 3); tab("Subscriptions", 8); shot("subs-back-online")


def settings_walk():
    fresh(); ensure_mode("yt"); tab("You")
    for _ in range(3):
        if find("Settings"):
            break
        scroll_down()
    tap("Settings", pause=3)
    for i in range(8):
        shot(f"settings-{i}")
        scroll_down()
    if tap("Check for updates", secs=3, pause=8):
        shot("update-check")


def time_watched_clips():
    you("Time watched"); shot("time-watched")
    you("Your clips"); shot("clips")
    you("Downloads"); shot("downloads-list")


SCENARIOS = [("setup", setup), ("continue_watching", continue_watching), ("video_menu", video_menu),
             ("watch_later_and_liked", watch_later_and_liked), ("playlists", playlists), ("history", history),
             ("subscriptions", subscriptions), ("settings_walk", settings_walk), ("time_watched_clips", time_watched_clips)]
