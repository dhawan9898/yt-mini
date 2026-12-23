"""No network: a first run that never had data, then a warm one, then coming back online."""
from harness import *


def cold_first_run():
    network(False)
    start(pause=15); shot("offline-first-launch")
    for t in ["Shorts", "Subscriptions", "You", "Home"]:
        tab(t, 6); shot("offline-" + t)
    tap("Search", area=top_area); d.send_keys("test", clear=True); time.sleep(2); ime_search(); shot("offline-search"); back(); back()
    ensure_mode("ytm"); shot("offline-ytm-home")
    for t in ["Explore", "Samples", "Library"]:
        tab(t, 6); shot("offline-ytm-" + t)
    tab("Home", 3); ensure_mode("yt")


def reconnect():
    fresh(); network(False); fresh(pause=10); shot("before-reconnect")
    network(True); time.sleep(12); shot("after-reconnect")


def warm_offline():
    fresh(pause=15); ensure_mode("yt"); shot("online-home")
    network(False); fresh(pause=10); shot("warm-offline-home")
    view("https://youtu.be/aqz-KE-bpKQ", pause=12); shot("warm-offline-video")
    back(2); shot("warm-offline-after-back")
    network(True); time.sleep(12); shot("video-after-reconnect"); log("  ", playback())


def drop_while_browsing():
    fresh(pause=12); ensure_mode("yt")
    network(False); scroll_down(); scroll_down(); scroll_down(); scroll_down(); shot("scroll-offline")
    tap("Gaming", secs=3, pause=8) or (scroll_up() or scroll_up()); shot("chip-offline")
    network(True); time.sleep(10); shot("chip-online-again")


SCENARIOS = [("cold_first_run", cold_first_run), ("reconnect", reconnect), ("warm_offline", warm_offline), ("drop_while_browsing", drop_while_browsing)]
