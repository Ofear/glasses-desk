"""Read real window frames during touch on a landscape Android emulator."""
import argparse
import json
import statistics
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import re
import subprocess
import time

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--serial", required=True)
parser.add_argument("--window", default="org.smallview.fixture/")
parser.add_argument("--measure", type=Path, help="Write measured frame and finger positions to this JSON file")
args = parser.parse_args()


def adb(*parts):
    return subprocess.check_output(["adb", "-s", args.serial, *map(str, parts)], text=True)


def frame(title):
    windows = adb("shell", "dumpsys", "window", "windows")
    for block in re.split(r"(?m)^  Window #\d+ ", windows)[1:]:
        if title not in block.partition("\n")[0] or "isOnScreen=false" in block or "mHasSurface=false" in block:
            continue
        match = re.search(r"Frames:.*? frame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", block)
        if match:
            return tuple(map(int, match.groups()))
    return None


def expect(predicate):
    end = time.monotonic() + 4
    while time.monotonic() < end:
        box = frame(args.window)
        if box and predicate(box):
            return box
        time.sleep(.05)
    raise AssertionError(f"Unexpected native window {box}")


def drag(finger, x, y, dx, dy, expected, name):
    events(*finger(0, x, y, True), "0:0:0")
    try:
        time.sleep(.12)
        # Feed a short path at a human pace, then hold the finger still.
        for step in (0.25, 0.5, 0.75, 1, 1, 1):
            events(*finger(0, x + dx * step, y + dy * step), "0:0:0")
            time.sleep(.05)
        measured = expect(lambda box: all(abs(a - b) <= 2 for a, b in zip(expected, box)))
        print(f"{name} while finger is down: {measured}", flush=True)
    finally:
        events("3:47:0", "3:57:-1", "0:0:0")


def events(*parts):
    result = adb("emu", "event", "send", *parts)
    if "OK" not in result:
        raise AssertionError(result)


def touch_mapper(viewport):
    width, height, left, top, right, bottom, device_w, device_h = viewport

    def finger(slot, x, y, down=False):
        physical_x = left + x * (right - left) / width
        physical_y = top + y * (bottom - top) / height
        raw_x = round((1 - physical_y / device_h) * 32767)
        raw_y = round(physical_x / device_w * 32767)
        parts = [f"3:47:{slot}"]
        if down:
            parts.append(f"3:57:{110 + slot}")
        return parts + [f"3:53:{raw_x}", f"3:54:{raw_y}", "3:58:70"]

    return finger


def pinch(finger):
    l, t, r, b = frame(args.window)
    x, y = (l + r) // 2, (t + b) // 2
    span = min((r - l) // 4, 180)
    small = round(span * .75)
    events(*finger(0, x - span, y, True), "0:0:0")
    try:
        events(*finger(1, x + span, y, True), "0:0:0")
        time.sleep(.12)
        events(*finger(0, x - small, y), *finger(1, x + small, y), "0:0:0")
        def scaled(box):
            w = (box[2] - box[0]) / (r - l)
            h = (box[3] - box[1]) / (b - t)
            return abs(w - .75) < .02 and abs(h - .75) < .02
        print(f"Pinch with both fingers down: {expect(scaled)}", flush=True)
    finally:
        events("3:47:1", "3:57:-1", "0:0:0", "3:47:0", "3:57:-1", "0:0:0")


def measure_drag(finger, action, dx, screen_width):
    initial = frame(args.window)
    if initial is None:
        raise AssertionError("The selected app has no visible frame")
    l, t, r, b = initial
    x = r - 4 if action == "edge" else (l + r) // 2
    y = (t + b) // 2
    if action == "move":
        if l + dx < 0 or r + dx > screen_width:
            dx = -dx
        if l + dx < 0 or r + dx > screen_width:
            raise AssertionError("Use a smaller window for the 160-pixel move test")
    elif r + dx > screen_width or r + dx - l < 320:
        dx = -dx
    if action == "edge" and (r + dx > screen_width or r + dx - l < 320):
        raise AssertionError("Use a wider window for the 160-pixel edge test")

    def value(box):
        return box[2] - box[0] if action == "edge" else box[0]

    start = time.monotonic()
    def elapsed():
        return round((time.monotonic() - start) * 1000)

    def trace_finger():
        path = []
        events(*finger(0, x, y, True), "0:0:0")
        try:
            for i in range(1, 61):
                time.sleep(max(0, start + i * .025 - time.monotonic()))
                delta = round(dx * i / 60)
                events(*finger(0, x + delta, y), "0:0:0")
                path.append([elapsed(), delta])
            time.sleep(.32)
        finally:
            events("3:47:0", "3:57:-1", "0:0:0")
        return path

    samples = []
    with ThreadPoolExecutor(max_workers=1) as pool:
        sent = pool.submit(trace_finger)
        while elapsed() < 3300:
            box = frame(args.window)
            if box:
                samples.append([elapsed(), value(box) - value(initial)])
        path = sent.result()

    if not samples:
        raise AssertionError("Lost the app during the drag")
    stop = path[-1][0]
    changes, errors = [], []
    previous = 0
    for stamp, offset in samples:
        if stamp > stop:
            break
        if offset != previous:
            changes.append(stamp)
            previous = offset
        if stamp >= 200:
            finger_offset = next((d for t, d in reversed(path) if t <= stamp), 0)
            errors.append(abs(offset - finger_offset))
    stamps = [0, *changes, stop]
    return dict(action=action, dx=dx, path=path, samples=samples, moved=len(changes),
                maxGapMs=max(b-a for a, b in zip(stamps, stamps[1:])),
                medianGapPx=statistics.median(errors), end=samples[-1][1])


def main():
    if frame("Small Screen arrange window") is None:
        raise SystemExit("Open the test player and tap Move / resize before this check.")
    inputs = adb("shell", "dumpsys", "input")
    viewport = re.search(
        r"Viewport INTERNAL: displayId=0,.*?orientation=1, logicalFrame=\[0, 0, (\d+), (\d+)\], "
        r"physicalFrame=\[(\d+), (\d+), (\d+), (\d+)\], deviceSize=\[(\d+), (\d+)\]", inputs)
    if not viewport:
        raise SystemExit("This touch test needs the emulator in landscape, rotation 1.")
    dimensions = tuple(map(int, viewport.groups()))
    finger = touch_mapper(dimensions)
    if args.measure:
        rows = []
        for action in ("move", "edge"):
            for dx in (-160, 160, -160):
                time.sleep(1.4)
                row = measure_drag(finger, action, dx, dimensions[0])
                rows.append(row)
                print(action, row["moved"], "changes,", row["medianGapPx"], "pixels behind finger", flush=True)
        args.measure.write_text(json.dumps(rows, separators=(",", ":")) + "\n")
        return
    l, t, r, b = frame(args.window)
    print(f"Starting frame: {(l, t, r, b)}", flush=True)
    dx = -40 if l >= 40 else 40
    drag(finger, (l+r)//2, (t+b)//2, dx, 0, (l+dx, t, r+dx, b), "Move")
    pinch(finger)
    l, t, r, b = frame(args.window)
    drag(finger, r-4, (t+b)//2, 48, 0, (l, t, r+48, b), "Width")
    l, t, r, b = frame(args.window)
    drag(finger, (l+r)//2, b-4, 0, 40, (l, t, r, b+40), "Height")
    l, t, r, b = frame(args.window)
    drag(finger, r-4, b-4, 28, 20, (l, t, r+28, b+20), "Corner")


if __name__ == "__main__":
    main()
