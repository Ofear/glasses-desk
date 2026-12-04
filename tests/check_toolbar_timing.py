"""Measure the first visible toolbar frame and the first hidden frame on a native app."""
import argparse
import re
import subprocess
import time

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--serial", required=True)
parser.add_argument("--window", default="org.smallview.fixture/")
parser.add_argument("--baseline", action="store_true")
args = parser.parse_args()
def adb(*parts):
    return subprocess.check_output(["adb", "-s", args.serial, *map(str, parts)], text=True)
def frame(name):
    dump = adb("shell", "dumpsys", "window", "windows")
    for block in re.split(r"(?m)^  Window #\d+ ", dump)[1:]:
        if name not in block.partition("\n")[0] or "isOnScreen=false" in block or "mHasSurface=false" in block:
            continue
        match = re.search(r"Frames:.*? frame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", block)
        if match:
            return tuple(map(int, match.groups()))
    return None
def visible():
    return frame("Small Screen window controls") is not None
def wait(show, limit):
    end = time.monotonic() + limit
    while time.monotonic() < end:
        if visible() == show:
            return time.monotonic()
        time.sleep(.01)
    raise AssertionError(f"Window bar visible did not become {show}")
def touch(phase):
    adb("shell","input","motionevent",phase,x,y)

box = frame(args.window)
assert box, "Open the native test app first"
x = (box[0]+box[2])//2
y = (box[1]+box[3])//2
wait(False,6)
for hold in (0, 4.5):
    started = time.monotonic()
    if hold == 0:
        adb("shell", "input", "tap", x, y)
        released = time.monotonic()
        shown = wait(True, 4)
        print(f"Quick tap: first visible frame within {1000*(shown-started):.0f} ms", flush=True)
    else:
        touch("DOWN")
        try:
            shown = wait(True, 4)
            print(f"Held touch: first visible frame within {1000*(shown-started):.0f} ms", flush=True)
            while time.monotonic() - shown < hold:
                assert visible(), "Bar disappeared while a finger was down"
                time.sleep(.15)
        finally:
            touch("UP")
        released = time.monotonic()
    gone = wait(False,6)
    print(f"Hidden {gone-released:.2f} s after UP (hold {hold:.1f} s)",flush=True)
    if not args.baseline:
        assert shown-started < .25, "First frame took at least 250 ms including device calls"
        assert 3.74 <= gone-released <= 4.40, "Bar did not hide after four idle seconds"
