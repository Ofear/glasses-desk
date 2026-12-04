"""Check a screenshot of Small Screen's unprotected preview on the mirrored phone."""
import argparse
from PIL import Image, ImageChops

FILL = (36, 67, 74)


def check_preview(path):
    image = Image.open(path).convert("RGB")
    width, height = image.size
    box = image.getbbox()
    assert box, "No picture on the screen"
    left, top, right, bottom = box
    assert min(left, top, width - right, height - bottom) > 0, "Missing black margin"
    assert abs(left - (width - right)) <= 1, "Picture off center horizontally"
    assert abs(top - (height - bottom)) <= 1, "Picture off center vertically"
    assert abs((right - left) * 9 - (bottom - top) * 16) <= 17, "Picture shape changed"
    for edge in [(left, top, right, top+1), (left, bottom-1, right, bottom),
                 (left, top, left+1, bottom), (right-1, top, right, bottom)]:
        pixels = image.crop(edge)
        assert ImageChops.difference(pixels, Image.new("RGB", pixels.size, FILL)).getbbox() is None, "Visible border"
    print(f"{path}: centered picture {right-left} x {bottom-top}, four black margins, no visible frame")
    return right - left


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("screenshots", nargs="+", help="Preview files, widest first")
    previous = None
    for filename in parser.parse_args().screenshots:
        measured = check_preview(filename)
        if previous is not None:
            assert measured < previous, "Slider did not reduce the picture width"
        previous = measured
