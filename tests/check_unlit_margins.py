"""Verify the four margins around a measured Android application or picker frame."""
import argparse
from PIL import Image


def check(path, box):
    with Image.open(path) as source:
        image = source.convert("RGB")
    left, top, right, bottom = box
    width, height = image.size
    assert 0 < left < right < width and 0 < top < bottom < height, "App has no margin"
    areas = ((0, 0, width, top), (0, bottom, width, height),
             (0, top, left, bottom), (right, top, width, bottom))
    for rect in areas:
        assert image.crop(rect).getbbox() is None, f"Lit pixels in margin {rect}"
    print(f"{path}: four unlit margins around {box} on a {width} × {height} display")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("image")
    parser.add_argument("bounds", type=int, nargs=4)
    args = parser.parse_args()
    check(args.image, args.bounds)
