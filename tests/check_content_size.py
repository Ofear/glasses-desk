"""Compare the test player's measured button and text at all three chosen sizes."""
import re
import sys
from pathlib import Path

rows = {}
for line in Path(sys.argv[1]).read_text().splitlines():
    match = re.match(r"(100|80|65)%: after3s .*playing=true positionMs=([1-9]\d*) display=0"
                     r" bounds=(Rect\([^)]+\)) buttonPx=(\d+) textPx=([\d.]+) dpi=(\d+)", line)
    if match:
        percent, position, bounds, button, text, density = match.groups()
        rows[int(percent)] = (bounds, int(button), float(text), int(density))
assert set(rows) == {65, 80, 100}, "Missing a measured playback size"
base, button, text, density = rows[100]
for percent, (frame, width, pixels, dpi) in rows.items():
    assert frame == base, "The outside size changed"
    assert abs(width - button * percent / 100) <= 1, "Wrong measured button width"
    assert abs(pixels - text * percent / 100) <= 0.5, "Wrong measured text size"
    assert abs(dpi - density * percent / 100) <= 1, "Wrong task density"
print("All three text and button sizes passed. Playback kept the same frame.")
