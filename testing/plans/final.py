"""Release retest: taps on blank pages, the keyboard's Search key, back swipe and scrolling."""
from harness import *


def blank_taps(label, title):
    w, h = size()
    shot(label)
    for fy in (.2, .35, .75):
        tap_xy(w // 2, int(h * fy), 3)
        still = find(title, area=top_area) is not None
        log(f"  {label}: tap at {fy} -> {'stayed on page' if still else 'LEFT THE PAGE'}")
        if not still:
            shot(label + "-left")
            break


def empty_pages():
    start(pause=20); ensure_mode("yt")
    tap("Notifications", area=top_area, pause=3); blank_taps("notifications", "Notifications")
    for page, title in [("Watch later", "Watch later"), ("Playlists", "Playlists"), ("Downloads", "Downloads"), ("Liked videos", "Liked videos"), ("Time watched", "Time watched")]:
        fresh(); ensure_mode("yt"); tab("You"); tap(page, pause=3); blank_taps(page.replace(" ", "-"), title)


def back_and_scroll():
    fresh(); ensure_mode("yt"); tab("You")
    for _ in range(3):
        if find("Settings"):
            break
        scroll_down()
    tap("Settings", pause=3); scroll_down(); scroll_down(); shot("settings-scrolled")
    w, h = size()
    d.swipe(2, h // 2, int(w * .8), h // 2, duration=0.2); time.sleep(3); shot("after-back-swipe")
    log("  back swipe left Settings:", find("Time watched") is not None)


def search_key():
    fresh(); ensure_mode("yt"); tap("Search", area=top_area, pause=3); type_text("kurzgesagt"); shot("keyboard")
    h = size()[1]
    key = find("Search", area=lambda n: "inputmethod" in n["pkg"] and n["cy"] > h * .6)
    if key:
        log("  tapping the on-screen keyboard's Search key"); d.click(key["cx"], key["cy"]); time.sleep(8)
    else:
        log("  keyboard key not in the tree; tapping its usual place"); tap_xy(int(size()[0] * .92), int(h * .915), 8)
    shot("after-search-key"); log("  mode after Search key:", mode())
    tap("Kurzgesagt.*", secs=5, pause=8); shot("channel")
    for t in ["Videos", "Playlists"]:
        if tap(t, secs=3, pause=6):
            shot("channel-" + t)


SCENARIOS = [("empty_pages", empty_pages), ("back_and_scroll", back_and_scroll), ("search_key", search_key)]
