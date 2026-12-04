"""Read measurements from Android's native window, field and activity."""
import json
import sys
from pathlib import Path


def height(box):
    return box[3] - box[1]


def check_menu(measurements):
    large = 0
    for prefix in ("", "small"):
        full = measurements[prefix + "100"]
        half = measurements[prefix + "50"]
        assert full["frame"] == half["frame"], "The outer window changed"
        normal = height(full["field"])
        reduced = height(half["field"])
        assert normal > 0 and reduced > 0 and abs(normal - 2 * reduced) <= 3, (normal, reduced)
        if prefix:
            assert normal < large, "A smaller window must have smaller controls"
        large = normal
        print(f"Native field height at 100% and 50%: {normal} and {reduced} pixels")


if __name__ == "__main__":
    menu, playback = [json.loads(Path(name).read_text()) for name in sys.argv[1:]]
    check_menu(menu)
    assert playback["before"] == playback["whilePlaying"], "Player or density changed during playback"
    assert playback["afterPause"][1] > playback["before"][1], "Queued 100% setting did not apply after pause"
    print("Player and density stayed the same during playback. The pending size applied after pause.")
