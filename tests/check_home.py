"""Check Android's actual home page layout saved by uiautomator dump."""
from argparse import ArgumentParser
import re
from xml.etree import ElementTree


def check(path, landscape):
    nodes = list(ElementTree.parse(path).iter("node"))
    def find(name):
        return next(n for n in nodes if n.get("resource-id", "").endswith("/" + name))
    def bounds(node):
        return list(map(int, re.findall(r"\d+", node.get("bounds"))))
    page = bounds(find("home_page"))
    primary = find("open_apps")
    button = bounds(primary)
    preview = bounds(find("preview_card"))
    assert primary.get("enabled") == "true" and primary.get("clickable") == "true"
    assert primary.get("class") == "android.widget.Button"
    assert page[0] <= button[0] < button[2] <= page[2]
    assert page[1] <= button[1] < button[3] < page[3], "Main action clipped"
    if landscape:
        assert preview[2] < button[0], "Wide layouts need side-by-side controls"
    else:
        assert preview[3] <= button[1], "Preview must precede the main action"
    print(path, "preview", preview, "open button", button)


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("xml")
    parser.add_argument("--landscape", action="store_true")
    args = parser.parse_args()
    check(args.xml, args.landscape)
