"""Measure the real page in Android screenshots of tests/zoom-page.html."""
import argparse
from PIL import Image, ImageChops

def size(path, color):
    image = Image.open(path).convert("RGB")
    delta = ImageChops.difference(image, Image.new("RGB", image.size, color))
    channels = delta.split()
    greatest = ImageChops.lighter(channels[0], ImageChops.lighter(channels[1], channels[2]))
    bounds = greatest.point(lambda difference: 255 if difference <= 3 else 0).getbbox()
    if bounds is None:
        raise ValueError(f"Page color {color} missing in {path}")
    return bounds[2] - bounds[0], bounds[3] - bounds[1]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("small", help="Screenshot at a 50% page target")
    parser.add_argument("normal", help="Screenshot at a 100% page target")
    parser.add_argument("large", help="Screenshot at a 150% page target")
    args = parser.parse_args()
    for name, color in (("button", (237, 50, 120)), ("text", (255, 219, 0))):
        small, normal, large = [size(p, color) for p in (args.small, args.normal, args.large)]
        for axis in (0, 1):
            if abs(small[axis] - normal[axis] / 2) > 3 or abs(large[axis] - 1.5 * normal[axis]) > 4:
                raise ValueError(f"{name} did not follow page zoom: {small}, {normal}, {large}")
        print(f"{name} at 50%, 100% and 150%: {small}, {normal}, {large}")

if __name__ == "__main__":
    main()
