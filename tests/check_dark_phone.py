"""Compare hardware output from the phone and its mirror during a viewing session."""
import argparse
from PIL import Image, ImageChops


def rgb(path):
    with Image.open(path) as image:
        return image.convert("RGB")


def different_fraction(first, second):
    assert first.size == second.size, "Mirror size changed"
    delta = ImageChops.difference(first, second)
    same = sum(count for count, color in delta.getcolors(delta.width * delta.height) if color == (0, 0, 0))
    return 1 - same / (delta.width * delta.height)


def check(before, dark, restored, mirror_before, mirror_dark):
    assert before.getbbox() and restored.getbbox(), "Phone was not visible before and after"
    assert before.size == dark.size == restored.size, "Phone size changed"
    assert dark.getbbox() is None, "Phone did not go fully black"
    assert mirror_before.getbbox() and mirror_dark.getbbox(), "The mirror is black"
    changed = different_fraction(mirror_before, mirror_dark)
    assert changed < 0.02, f"Mirror changed by {changed:.2%}"
    print(f"Phone fully black, phone restored, mirror difference {changed:.3%}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("phone_before", "phone_dark", "phone_restored", "mirror_before", "mirror_dark"):
        parser.add_argument(name)
    check(*(rgb(path) for path in vars(parser.parse_args()).values()))
