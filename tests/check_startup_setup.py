"""Check home-screen buttons in Android layout captures of the setup states."""
import argparse
import xml.etree.ElementTree as ET
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("folder", type=Path)
parser.add_argument("--legacy-labels", action="store_true", help="Read saved captures from version 0.12")
args = parser.parse_args()


def check(name, expected, hidden):
    nodes = ET.parse(args.folder / (name + ".xml")).iter("node")
    labels = {node.get(field) for node in nodes for field in ("text", "content-desc")}
    for label in expected:
        assert label in labels, f"{name} is missing {label}"
    for label in hidden:
        assert label not in labels, f"{name} still shows {label}"
    print(f"{name} passed")


setup = "Finish setup"
pair = "Pair this phone"
notices = "Allow pairing notifications (optional)"
wireless = "Turn on wireless debugging"
controls = "Turn on window controls"
check("fresh-missing", [setup, pair, notices, controls], [])
check("fresh-notices-on", [setup, pair, controls], [notices])
check("paired-wireless-off", [setup, wireless], [pair, notices])
for layout in ("ready-portrait", "ready-wide"):
    check(layout, ["Open app list" if args.legacy_labels else "Open glasses home"], [setup, pair, notices, controls, wireless])
check("fresh-controls-on", [setup, pair], [controls, notices])
check("developer-off", [setup, "Turn on developer options"], [wireless])
