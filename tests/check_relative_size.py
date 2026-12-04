"""Check screenshots from the full-window size fixture at 100% and 50%."""
from pathlib import Path
import sys
from PIL import Image
import numpy as np


def color_mask(image, color, tolerance=4):
    return np.max(np.abs(image - color), axis=2) <= tolerance


def measure(path):
    image = np.array(Image.open(path).convert("RGB"), dtype=np.int16)
    def size(mask):
        rows, cols = np.where(mask)
        if len(cols) == 0:
            raise ValueError(f"Missing test item in {path}")
        return np.array([cols.max() - cols.min() + 1, rows.max() - rows.min() + 1])
    native = size(color_mask(image, (21, 158, 204)))
    button = size(color_mask(image, (237, 50, 120)) | color_mask(image, (53, 214, 106)))
    text = size(color_mask(image, (255, 219, 0)))
    grid = color_mask(image, (66, 189, 73))
    first_row = grid[np.where(grid.any(axis=1))[0][0]]
    columns = np.count_nonzero(first_row & ~np.roll(first_row, 1))
    background = color_mask(image, (19, 22, 34), 0)
    inside = background.sum(axis=1)
    row = np.where(background[inside.argmax()])[0]
    frame = np.array([row[0], row[-1] + 1])
    return np.stack([native, button, text]), columns, frame


def main(folder):
    sizes = {}
    for name in ("large", "small"):
        full, columns, frame = measure(folder / f"{name}100.png")
        half, half_columns, half_frame = measure(folder / f"{name}50.png")
        if np.max(abs(half - full / 2)) > 2 or half_columns < 2 * columns - 1:
            raise ValueError(f"{name} did not scale its contents: {full}, {half}, {columns}, {half_columns}")
        if np.max(abs(frame - half_frame)) > 2:
            raise ValueError(f"{name} frame moved: {frame}, {half_frame}")
        print(f"{name}: frame x={frame.tolist()}, button {full[1].tolist()} to {half[1].tolist()}, "
              f"text {full[2].tolist()} to {half[2].tolist()}, columns {columns} to {half_columns}")
        sizes[name] = (full, frame[1] - frame[0])
    large, large_width = sizes["large"]
    small, small_width = sizes["small"]
    ratio = small_width / large_width
    if not .3 < ratio < .85 or np.max(abs(large * ratio - small)) > 2:
        raise ValueError("App controls did not follow the second frame size")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
