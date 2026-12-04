"""Check independent Android emulator output images for the phone and its mirror."""
import argparse
from pathlib import Path

from PIL import Image, ImageChops


def read(folder, name):
    with Image.open(folder / ("v09-" + name + ".png")) as image:
        return image.convert("RGB")


def check(folder):
    phone = read(folder, "phone-before")
    black = read(folder, "phone-dark")
    restored = read(folder, "phone-restored")
    assert phone.size == black.size == restored.size
    assert phone.getbbox() and restored.getbbox(), "Phone must show content before and after"
    assert black.getbbox() is None, "The phone must be fully black"
    before = read(folder, "mirror-before")
    during = read(folder, "mirror-dark")
    assert before.size == during.size
    w, h = before.size
    middle = (w // 4, h // 4, w * 3 // 4, h * 3 // 4)
    a, b = (image.crop(middle) for image in (before, during))
    assert sum(a.convert("L").histogram()[32:]) > a.width * a.height * .01
    assert ImageChops.difference(a, b).getbbox() is None, "Mirror content changed"
    print("Phone fully black and restored. The app stayed visible and unchanged in the mirror.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    check(parser.parse_args().folder)
