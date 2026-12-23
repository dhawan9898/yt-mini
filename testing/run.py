import importlib, os, sys
from harness import *

plan = sys.argv[1]
mod = importlib.import_module("plans." + plan)
apk = os.environ.get("APK")
log(f"# Run: {plan}  device={sh('getprop ro.product.model').strip()} api={sh('getprop ro.build.version.sdk').strip()} size={sh('wm size').strip()}")
if not getattr(mod, "OWN_INSTALL", False):
    log(adb("install", "-r", "-g", apk, timeout=300))
adb("logcat", "-G", "16M")
adb("logcat", "-c")
only = os.environ.get("ONLY", "").split()
for name, fn in mod.SCENARIOS:
    if only and name not in only:
        continue
    scenario(name, fn)
with open(os.path.join(OUT, "logcat-app.txt"), "w") as f:
    full = adb("logcat", "-d", "-v", "time", timeout=180)
    keep = [l for l in full.splitlines() if re.search(r"nexusstream|AndroidRuntime|ANR in|ExoPlayer|PlaybackDiag|PlayerError|yt-mini|StrictMode|W/System.err", l, re.I)]
    f.write("\n".join(keep[-2500:]))
