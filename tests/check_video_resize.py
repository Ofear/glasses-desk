"""Check the recorded video picture during a continuous resize gesture."""
import argparse
import json
from pathlib import Path


def check(recording, max_frame_gap_ms):
    summary = recording["summary"]
    snapshots = summary["snapshots"]
    held = [s for s in snapshots if s["action"].startswith("HOLD")]
    assert len(held) == 4, "Expected four samples before the finger lifts"
    assert round(summary["hold_ms"] / 1000) >= 5, "Gesture was too short"
    for sample, expected in zip(held, (-80, -160, -240, -120)):
        assert abs(sample["picture_change"] - expected) <= 3, sample
        assert abs(sample["border_change"] - expected) <= 3, sample
        assert abs(sample["picture"] - sample["border"]) <= 6, sample

    finger_down = summary["visible_touch_dot_from_ms"]
    finger_up = summary["visible_touch_dot_to_ms"]
    last_marker = None
    last_change = finger_down
    gaps = []
    for sample in recording["frame_samples"]:
        if not finger_down <= sample["ts"] <= finger_up:
            continue
        assert sample["marker"] is not None, "The video picture disappeared"
        if sample["marker"] != last_marker:
            gaps.append(sample["ts"] - last_change)
            last_marker = sample["marker"]
            last_change = sample["ts"]
    gaps.append(finger_up - last_change)
    assert len(gaps) > 50, "Too few changes to check steady playback"
    print(f"All four video edges match. The largest visible frame gap is {max(gaps)} ms.")
    assert max(gaps) <= max_frame_gap_ms, "The picture stayed still during the resize"


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("recording", type=Path)
    parser.add_argument("--max-frame-gap-ms", type=int, default=150)
    args = parser.parse_args()
    check(json.loads(args.recording.read_text()), args.max_frame_gap_ms)
