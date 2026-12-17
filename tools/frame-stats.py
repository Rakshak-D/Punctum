#!/usr/bin/env python3
"""Drive the app with scripted gestures and report frame times from `dumpsys gfxinfo ... framestats`.

    python tools/frame-stats.py scrub|scroll|reader [runs]

Needs one device with the app installed and showing the Tape page. Reports, per run, the
total time of each frame and the part spent on the app's main thread (input handling through issuing draw commands).
The emulator's GPU is not a phone's, so the main-thread column is the one to compare between builds.
"""
import subprocess, sys, statistics, os

ADB = os.environ.get("ADB", "adb")
PKG = "io.activitytape.widget"

def sh(*a):
    return subprocess.run([ADB, "shell", *a], capture_output=True, text=True).stdout

def swipe(x0, y0, x1, y1, ms):
    sh("input", "swipe", str(x0), str(y0), str(x1), str(y1), str(ms))

def pct(v, p):
    v = sorted(v); return v[min(len(v) - 1, int(len(v) * p))] if v else float("nan")

def frames():
    out = sh("dumpsys", "gfxinfo", PKG, "framestats").splitlines()
    rows, on, col = [], False, {}
    for line in out:
        if line.startswith("---PROFILEDATA---"): on = not on; continue
        if not on or not line: continue
        c = line.rstrip(",").split(",")
        if c[0] == "Flags": col = {n: i for i, n in enumerate(c)}; continue
        if col and c[0] == "0" and len(c) > col["FrameCompleted"]:    # flags 0: an ordinary, fully drawn frame
            v = lambda n: int(c[col[n]])
            rows.append(((v("FrameCompleted") - v("IntendedVsync")) / 1e6, (v("SyncQueued") - v("HandleInputStart")) / 1e6))
    return rows

def scenario(name):
    w, h = [int(x) for x in sh("wm", "size").split(":")[-1].strip().split("x")]
    if name == "scrub":      # across the 30-day tape, both ways, at finger speed
        y = int(h * 0.48)
        left, right = round(w * 120 / 1080), round(w * 950 / 1080)
        for i in range(8): swipe(right, y, left, y, 420) if i % 2 == 0 else swipe(left, y, right, y, 420)
    elif name == "scroll":
        for i in range(4): swipe(w // 2, int(h * .8), w // 2, int(h * .3), 300); swipe(w // 2, int(h * .3), w // 2, int(h * .8), 300)
    elif name == "reader":   # open and close the day reader, change interval
        for i in range(4): sh("input", "tap", "300", str(int(h * .3))); sh("sleep", "0.4")
    else: raise SystemExit("unknown scenario")

if __name__ == "__main__":
    name = sys.argv[1] if len(sys.argv) > 1 else "scrub"; runs = int(sys.argv[2]) if len(sys.argv) > 2 else 3
    allt, allu = [], []
    for r in range(runs):
        scenario(name); sh("sleep", "0.3"); sh("dumpsys", "gfxinfo", PKG, "reset"); scenario(name); sh("sleep", "0.5")
        f = frames(); t = [x[0] for x in f]; u = [x[1] for x in f]; allt += t; allu += u
        print(f"run {r + 1}: frames={len(f)} total p50={pct(t, .5):.1f} p90={pct(t, .9):.1f} p95={pct(t, .95):.1f} max={max(t, default=0):.1f} | main-thread p50={pct(u, .5):.1f} p90={pct(u, .9):.1f} p95={pct(u, .95):.1f} max={max(u, default=0):.1f}")
    print(f"ALL {name}: frames={len(allt)} total p50={pct(allt, .5):.1f} p90={pct(allt, .9):.1f} p95={pct(allt, .95):.1f} | main-thread p50={pct(allu, .5):.1f} p90={pct(allu, .9):.1f} p95={pct(allu, .95):.1f} p99={pct(allu, .99):.1f} max={max(allu, default=0):.1f}")
