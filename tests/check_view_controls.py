"""Check the real Android size controls, saved pairing, and wide home layout."""
import argparse
import re
from pathlib import Path
from xml.etree import ElementTree


def nodes(folder, name):
    return list(ElementTree.parse(folder / (name + ".xml")).iter("node"))


def named(rows, label):
    return next(n for n in rows if label in (n.get("content-desc"), n.get("text")))


def rect(node):
    return tuple(map(int, re.findall(r"-?\d+", node.attrib["bounds"])))


def check(folder, legacy=False):
    def control_rects(filename):
        rows = nodes(folder, filename)
        width = rect(named(rows, "Picture width"))
        text = rect(named(rows, "Text and buttons"))
        menu = rect(named(rows, "Exit app list" if legacy else "Exit glasses home"))
        assert width[3] <= menu[1] < menu[3] <= text[1]
        clock = named(rows, "Clock")
        image = next(n for n in clock.iter("node") if n.get("class") == "android.widget.ImageView")
        x, _, right, _ = rect(image)
        return text[1] - width[3], right - x

    middle_height, _ = control_rects("size-mid")
    wide_height, before = control_rects("size-wide")
    _, after = control_rects("size-large-text")
    assert wide_height > middle_height, "The preview must grow with the top slider"
    assert after > before, "Increasing content size must enlarge the app icon"
    home = nodes(folder, "home-landscape")
    assert not any("keyboard" in n.get("text", "").lower() for n in home)
    root = rect(home[0])
    assert rect(named(home, "Phone paired"))[3] < root[3]
    assert rect(named(home, "Open app list" if legacy else "Open glasses home"))[1] < rect(named(home, "Phone paired"))[1]
    assert named(nodes(folder, "pair-again"), "Pair again from notification").get("enabled") == "true"
    assert named(nodes(folder, "recents"), "Secure test window").get("clickable") == "true"
    print(f"Preview height {middle_height} to {wide_height}px. App icon width {before} to {after}px.")
    print("Pairing, recent apps, exit, hidden keyboard setup and landscape layout verified.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("--legacy-labels", action="store_true", help="Check captures from before version 0.13")
    args = parser.parse_args()
    check(args.folder, args.legacy_labels)
