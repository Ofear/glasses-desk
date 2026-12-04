"""Check Clock's drawn background against its editor, using full-size Android screenshots."""
import sys
from pathlib import Path

import numpy as np
from PIL import Image


def horizontal_edges(mask, min_rows):
    x = np.flatnonzero(mask.sum(axis=0) >= min_rows)
    if x.size < 2:
        raise AssertionError("The screenshot does not show both edges")
    return int(x[0]), int(x[-1])


def edges(image):
    rgb = np.asarray(image.convert("RGB"))
    band = rgb[len(rgb) * 2 // 5:len(rgb) * 3 // 5]
    picture = np.all(band == (26, 27, 33), axis=2)
    outline = np.all(band == (202, 184, 255), axis=2)
    return horizontal_edges(picture, 12), horizontal_edges(outline, len(band) // 2)


def check(path, right_half):
    with Image.open(path) as image:
        center = image.width // 2
        picture, border = edges(image)
    print(f"{path.name}: picture {picture}, border {border}")
    assert max(abs(p - b) for p, b in zip(picture, border)) <= 10
    if right_half:
        assert picture[0] >= center
    else:
        assert picture[1] < center


if __name__ == "__main__":
    check(Path(sys.argv[1]), False)
    check(Path(sys.argv[2]), True)
