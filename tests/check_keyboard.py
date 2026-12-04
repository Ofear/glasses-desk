"""Check native search screenshots from the plain editor in the test app."""
import argparse
from itertools import groupby
from PIL import Image

def check(path, box):
    image = Image.open(path).convert("RGB")
    left, top, right, bottom = box
    key_color = (69, 69, 75)
    rows = []
    for y in range(image.height):
        xs = [x for x in range(image.width) if image.getpixel((x, y)) == key_color]
        if len(xs) >= 12:
            assert top <= y < bottom and left <= xs[0] <= xs[-1] < right, "A key is outside the app"
            rows.append(y)
    groups = [list(group) for _, group in groupby(enumerate(rows), lambda item: item[1] - item[0])]
    assert len(groups) == 4, "Expected four complete rows of keys"
    assert rows[0] > top + (bottom-top) // 5, "No room left for the search field"
    print(f"{path}: all four key rows fit inside {right-left} x {bottom-top}")

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("image")
    parser.add_argument("bounds", nargs=4, type=int)
    args = parser.parse_args()
    check(args.image, args.bounds)
