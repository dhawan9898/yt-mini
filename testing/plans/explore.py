"""First pass: walk every main page and record it."""
from harness import *

V = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"   # Big Buck Bunny, long and public


def first_launch():
    start(pause=25)
    shot("home-first")
    scroll_down(); shot("home-scrolled")
    scroll_down(); scroll_down(); shot("home-scrolled-more")
    scroll_up(); scroll_up(); scroll_up(); scroll_up(); shot("home-top")


def tabs():
    fresh()
    for t in ["Shorts", "Subscriptions", "You"]:
        tap(t, pause=6)
        shot("tab-" + t)
    scroll_down(); shot("you-bottom")
    tap("Home", pause=3)


def header():
    fresh()
    for b in ["Create", "Notifications", "Search"]:
        if tap(b):
            shot("header-" + b)
            back(); 


def search():
    fresh()
    tap("Search")
    d.send_keys("big buck bunny", clear=True); time.sleep(3)
    shot("search-suggest")
    d.press("enter"); time.sleep(8)
    shot("search-results")


def watch():
    fresh()
    view(V, pause=25)
    shot("watch")
    play_report("watch page", 10)
    scroll_down(); shot("watch-scrolled")
    scroll_down(); shot("watch-scrolled-2")


def music():
    fresh()
    tap("Switch to YouTube Music", pause=2) or tap("Premium", pause=2)
    time.sleep(12)
    shot("music-home")
    scroll_down(); shot("music-home-2")
    scroll_up(); scroll_up()
    for t in ["Explore", "Samples", "Library"]:
        if tap(t, pause=8):
            shot("music-" + t)


def settings():
    fresh()
    tap("You", pause=4)
    for _ in range(3):
        if find("Settings"):
            break
        scroll_down()
    tap("Settings", pause=3)
    for i in range(6):
        shot(f"settings-{i}")
        scroll_down()


SCENARIOS = [("first_launch", first_launch), ("tabs", tabs), ("header", header), ("search", search),
             ("watch", watch), ("music", music), ("settings", settings)]
