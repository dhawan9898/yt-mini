"""Puts a known library on the device (rooted emulator), with local media files that really play."""
import json, os, subprocess, tempfile
from xml.sax.saxutils import escape
from harness import *

DATA = f"/data/data/{PKG}"
MEDIA = f"{DATA}/files/testmedia"


def art(i):
    return f"https://i.ytimg.com/vi/{i}/hqdefault.jpg"


def item(vid, title, who, dur=300000, music=False, url=None, churl=""):
    d_ = dict(id=vid, title=title, artist=who, audioUrl=url or "", videoUrl=url or "", art=art(vid), avatar="",
              duration=dur, views="1.2M", date="3 days ago",
              source="" if url else f"https://www.youtube.com/watch?v={vid}", music=music, c1=-9612825, c2=-35467,
              chUrl=churl, pub=0, live=False)
    return d_


def make_media(folder):
    out = {}
    for name, args in {
        "long.mp4": ["-f", "lavfi", "-i", "testsrc=size=640x360:rate=24:duration=300", "-f", "lavfi", "-i", "sine=frequency=300:duration=300",
                     "-c:v", "libx264", "-profile:v", "baseline", "-pix_fmt", "yuv420p", "-preset", "ultrafast", "-crf", "34", "-g", "48", "-c:a", "aac", "-b:a", "48k", "-shortest"],
        "short.mp4": ["-f", "lavfi", "-i", "testsrc2=size=640x360:rate=24:duration=25", "-f", "lavfi", "-i", "sine=frequency=500:duration=25",
                      "-c:v", "libx264", "-profile:v", "baseline", "-pix_fmt", "yuv420p", "-preset", "ultrafast", "-crf", "34", "-c:a", "aac", "-b:a", "48k", "-shortest"],
        "song1.m4a": ["-f", "lavfi", "-i", "sine=frequency=440:duration=240", "-c:a", "aac", "-b:a", "48k"],
        "song2.m4a": ["-f", "lavfi", "-i", "sine=frequency=660:duration=180", "-c:a", "aac", "-b:a", "48k"],
    }.items():
        p = os.path.join(folder, name)
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", *args, p], check=True)
        out[name] = p
    return out


def library():
    u = lambda f: f"file://{MEDIA}/{f}"
    downloads = [item("dQw4w9WgXcQ", "Test Long Video", "Test Channel", 300000, url=u("long.mp4")),
                 item("jNQXAC9IVRw", "Test Short Clip", "Test Channel", 25000, url=u("short.mp4")),
                 item("kJQP7kiw5Fk", "Test Song One", "Test Artist", 240000, True, u("song1.m4a")),
                 item("JGwWNGJdvx8", "Test Song Two", "Test Artist", 180000, True, u("song2.m4a"))]
    real = [item("aqz-KE-bpKQ", "Big Buck Bunny", "Blender", 635000, churl="https://www.youtube.com/channel/UCSMOQeBJ2RAnuFungnQOxLg"),
            item("eRsGyueVLvQ", "Sintel", "Blender", 888000),
            item("R6MlUcmOul8", "Tears of Steel", "Blender", 734000),
            item("YE7VzlLtp-4", "Big Buck Bunny 2", "Blender", 596000),
            item("WhWc3b3KhnY", "Spring", "Blender", 464000)]
    songs = [item("9bZkp7q19f0", "Gangnam Style", "PSY", 252000, True), item("OPf0YbXqDm0", "Uptown Funk", "Mark Ronson", 271000, True)]
    subs = [dict(name="Marques Brownlee", avatar="", url="https://www.youtube.com/channel/UCBJycsmduvYEL83R_U4JriQ", seen=0, level="PERSONALIZED", notified=0),
            dict(name="Kurzgesagt", avatar="", url="https://www.youtube.com/channel/UCsXVk37bltHxD1rDPwtNM8Q", seen=0, level="PERSONALIZED", notified=0)]
    playlists = [dict(id="p1", name="Road trip", remote="", privacy="", items=[real[0], real[1], real[2], real[1], real[3]]),
                 dict(id="p2", name="Nothing yet", remote="", privacy="", items=[])]
    positions = {"dQw4w9WgXcQ": {"p": 90000, "d": 300000, "t": 1}, "eRsGyueVLvQ": {"p": 200000, "d": 888000, "t": 2}}
    return {"downloads": downloads, "saved": real[:4], "history": [downloads[0]] + real, "liked": real[1:3] + songs,
            "playlists": playlists, "subscriptions": subs, "blob_watch_positions": positions}


def seed():
    tmp = tempfile.mkdtemp()
    files = make_media(tmp)
    stop()
    sh(f"mkdir -p {MEDIA} {DATA}/shared_prefs")
    for name, p in files.items():
        adb("push", p, f"{MEDIA}/{name}", timeout=300)
    xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n" + "".join(
        f'    <string name="{k}">{escape(json.dumps(v))}</string>\n' for k, v in library().items()) + "</map>\n"
    p = os.path.join(tmp, "nexus_library.xml")
    open(p, "w").write(xml)
    log(adb("push", p, f"{DATA}/shared_prefs/nexus_library.xml").strip()[-120:])
    owner = uid()
    # The app may only read files that carry its own SELinux categories.
    context = sh(f"ls -Zd {DATA}").split()[0]
    sh(f"chown -R {owner}:{owner} {DATA}; chcon -R {context} {DATA}/shared_prefs {MEDIA}")
    log("  seeded; owner", owner)
