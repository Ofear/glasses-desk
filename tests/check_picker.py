"""Check the black glass view using the picker's measured Android bounds."""
import argparse
from PIL import Image

def check(path, bounds):
    image = Image.open(path).convert("RGB")
    left, top, right, bottom = bounds
    assert 0 < left < right < image.width and 0 < top < bottom < image.height
    assert abs(left - (image.width-right)) <= 1 and abs(top - (image.height-bottom)) <= 1
    picker = image.crop(bounds)
    colors = dict((color, count) for count, color in picker.getcolors(picker.width * picker.height))
    assert colors.get((0, 0, 0), 0) > picker.width * picker.height / 2, "Background is not black"
    assert colors.get((16, 33, 38), 0) < 20, "Old green background is visible"
    assert colors.get((255, 255, 255), 0) > 70, "Missing white focus and labels"
    image.paste((0, 0, 0), bounds)
    assert image.getbbox() is None, "Visible pixels outside the chosen size"
    print(f"Passed: {path}, centered {right-left} × {bottom-top}, black background and margins")

if __name__ == "__main__":
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("file")
    args.add_argument("bounds", nargs=4, type=int)
    options = args.parse_args()
    check(options.file, tuple(options.bounds))
