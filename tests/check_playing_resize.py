"""Check a running test video after a resize. Input is the fixture's Android log."""
import argparse
import re
from pathlib import Path


def fields(line):
    return dict(re.findall(r"\b(\w+)=([^ ]+)", line))


def main(before, after):
    first, last = fields(before), fields(after)
    for key in ("task", "instance", "dpi"):
        assert first[key] == last[key], (key, first[key], last[key])
    assert first["playing"] == last["playing"] == "true"
    assert first["positionMs"] != last["positionMs"], "The movie did not advance"
    print("The same player and task kept playing at the same text size.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    lines = parser.parse_args().log.read_text().splitlines()
    main(next(s for s in lines if s.startswith("before resize ")),
         next(s for s in lines if s.startswith("after resize ")))
