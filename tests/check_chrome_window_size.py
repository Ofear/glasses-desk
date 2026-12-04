"""Check Chrome fixture screenshots for Text scaling or a proportional resize."""

import argparse

import numpy as np
from PIL import Image


def measure(path, address_bar=False):
    picture = np.asarray(Image.open(path).convert("RGB"))
    page = np.all(picture == (24, 32, 44), axis=2)
    button = np.all(picture == (237, 50, 120), axis=2)
    page_columns = np.flatnonzero(page.sum(axis=0) > 200)
    page_rows = np.flatnonzero(page.sum(axis=1) > 350)
    button_columns = np.flatnonzero(button.sum(axis=0) > 6)
    assert page_columns.size and page_rows.size and button_columns.size, path
    left, right = int(page_columns[0]), int(page_columns[-1])
    red, green, blue = picture[:, left:right + 1].transpose(2, 0, 1)
    border = (red > 185) & (red < 215) & (green > 171) & (green < 199) & (blue > 240)
    frame_rows = np.flatnonzero(border.sum(axis=1) > (right - left) * .30)
    assert frame_rows.size > 1, "The resize border is missing"
    top = int(frame_rows[0])
    bar_metric = int(page_rows[0])
    if address_bar:
        # Use the address field itself. A system inset can sit above it.
        field = np.all(picture[top:bar_metric, left:right + 1] == (229, 229, 242), axis=2)
        bar_metric = int(np.count_nonzero(field.sum(axis=1) > 8))
        assert bar_metric, "The Chrome address field is missing"
    return (
        (left, top, right, int(frame_rows[-1])),
        bar_metric,
        int(button_columns[-1] - button_columns[0] + 1),
    )


def check_relative(wide, half, enlarged):
    (left, top, right, bottom), wide_bar, button = wide
    wide_width, wide_height = right - left, bottom - top
    (left, top, right, bottom), small_bar, small_button = half
    fraction = (right - left) / wide_width
    assert .45 < fraction < .55, fraction
    assert abs((bottom - top) / wide_height - fraction) < .03, "The window shape changed"
    assert abs(small_button - button * fraction) <= 3, "Page button jumped after resizing"
    assert abs(small_bar - wide_bar * fraction) <= 4, "Chrome controls jumped after resizing"
    assert half[0] == enlarged[0], "The Text slider moved the outer frame"
    assert abs(enlarged[2] - small_button * 1.5) <= 3, "The page button did not grow to 150%"
    assert abs(enlarged[1] - small_bar * 1.5) <= 5, "Chrome controls did not grow to 150%"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--relative", action="store_true",
                        help="Compare wide 100%, half-sized 100%, and half-sized 150%")
    parser.add_argument("small")
    parser.add_argument("large")
    parser.add_argument("repeat_small")
    args = parser.parse_args()
    small, large, repeat = (measure(path, address_bar=args.relative) for path in (args.small, args.large, args.repeat_small))
    if args.relative:
        print("Four frame edges, address field height and button width at wide 100%, half 100%, half 150%:")
        print(small, large, repeat, sep="\n")
        check_relative(small, large, repeat)
        return
    print("Four frame edges, top of page, button width at 40%, 150%, and 40% again:")
    print(small, large, repeat, sep="\n")
    assert small[0] == large[0] == repeat[0], "The outer frame moved"
    assert large[1] > small[1] + 25, "Chrome's top area did not grow"
    assert large[2] > small[2] * 2, "The page button did not grow"
    assert abs(small[1] - repeat[1]) <= 2 and abs(small[2] - repeat[2]) <= 2, "40% did not return to the same size"


if __name__ == "__main__":
    main()
