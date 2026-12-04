"""Compare native Flat and the two curved glasses images of a playing color-bar video."""
import argparse
from pathlib import Path
from PIL import Image
import numpy as np


def read(folder, name):
    with Image.open(folder / (name + ".png")) as source:
        return np.asarray(source.convert("RGB"), dtype=np.int16)


def top_edges(image, columns):
    return [int(np.flatnonzero(image[:, x].max(axis=1) > 48)[0]) for x in columns]


def main(folder):
    flat, left, right, later = [read(folder, name) for name in
                                ("flat", "left", "right", "left-moving")]
    assert flat.shape == left.shape == right.shape == later.shape
    mask = flat.max(axis=2) > 64
    # The colored movie covers more rows than status icons and notifications.
    columns = np.flatnonzero(mask.sum(axis=0) > flat.shape[0] * .30)
    x0, x1 = columns[0], columns[-1]
    x = np.round(x0 + np.array([.14, .50, .86]) * (x1 - x0)).astype(int)
    a, b, c = [top_edges(frame, x) for frame in (flat, left, right)]
    assert max(a) - min(a) <= 4, a
    # The inner edge is lowest, with less change close to the join.
    assert 0 < b[2] - b[1] < b[1] - b[0], b
    assert 0 < c[0] - c[1] < c[1] - c[2], c
    assert max(abs(t - u) for t, u in zip(b, reversed(c))) <= 5, (b, c)
    visible_rows = np.flatnonzero(flat[:, x[1]].max(axis=1) > 48)
    visible_height = visible_rows[-1] - visible_rows[0] + 1
    for inset in (b[2] - a[2], c[0] - a[0]):
        assert visible_height * .04 < inset < flat.shape[0] * .065, (a, b, c)
    y0, y1 = int(flat.shape[0] * .40), int(flat.shape[0] * .63)
    changed = (abs(left[y0:y1, x[0]:x[2]] - later[y0:y1, x[0]:x[2]]).max(axis=2) > 35).mean()
    assert changed > .01, changed
    print(f"Top edges at {x.tolist()}: Flat {a}, left {b}, right {c}.")
    print(f"{changed:.1%} of pixels in the middle of the movie changed during playback.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    main(parser.parse_args().folder)
