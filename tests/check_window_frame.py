"""Compare the purple resize border in a screenshot with Android's live app frame."""
import argparse
from PIL import Image


def check(image, box):
    left, top, right, bottom = box
    pixels = image.convert("RGB")

    def purple(x, y):
        if not (0 <= x < pixels.width and 0 <= y < pixels.height):
            return False
        r, g, b = pixels.getpixel((x, y))
        return 185 < r < 215 and 171 < g < 199 and b > 240

    # Sample long runs. A handle, a title, or a single corner is not enough.
    def matched(edge, low, high, vertical):
        inside = range(low + (high-low)//5, high - (high-low)//5)
        for offset in range(-6, 7):
            count = sum(purple(edge+offset, n) if vertical else purple(n, edge+offset) for n in inside)
            if count >= len(inside) * .65:
                return True
        return False

    assert matched(left, top, bottom, True), "left edge differs"
    assert matched(right, top, bottom, True), "right edge differs"
    assert matched(top, left, right, False), "top edge differs"
    assert matched(bottom, left, right, False), "bottom edge differs"
    print("All four edges match the visible app.", *box)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("image")
    parser.add_argument("rect", type=int, nargs=4, metavar="PX")
    args = parser.parse_args()
    with Image.open(args.image) as image:
        check(image, args.rect)
