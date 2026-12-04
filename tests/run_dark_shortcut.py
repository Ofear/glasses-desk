"""Exercise assigned Android shortcuts on a running dual-display emulator."""
import argparse
from pathlib import Path
import shutil
import subprocess
import tempfile
import time

from check_dark_shortcut import check, read


def run(serial, folder, button, mirror):
    folder.mkdir(parents=True, exist_ok=True)

    def adb(*args):
        return subprocess.check_output(["adb", "-s", serial, *args], text=True)

    def wait_for_shade(expected):
        for _ in range(55):
            windows = adb("shell", "dumpsys", "window", "windows")
            if ("Small Screen touch guard" in windows) == expected:
                return
            time.sleep(.15)
        raise AssertionError("Phone shade did not reach the expected state")

    def shot(display, name):
        # The emulator console splits its command on spaces in directory names.
        with tempfile.TemporaryDirectory(dir="/tmp") as tmp:
            image = Path(tmp) / "frame.png"
            response = adb("emu", "screenrecord", "screenshot", "--display", str(display), str(image))
            if "KO" in response or not image.is_file():
                raise RuntimeError("Emulator did not capture the display: " + response)
            shutil.copyfile(image, folder / ("v09-" + name + ".png"))

    def capture_dark():
        wait_for_shade(True)
        for _ in range(25):
            shot(0, "phone-dark")
            if not read(folder, "phone-dark").getbbox():
                break
            time.sleep(.12)
        else:
            raise AssertionError("The phone output did not turn fully black")
        shot(mirror, "mirror-dark")
        assert "mWakefulness=Awake" in adb("shell", "dumpsys", "power")

    def volume_shortcut():
        adb("shell", "input", "keycombination", "-t", "5900",
            "KEYCODE_VOLUME_DOWN", "KEYCODE_VOLUME_UP")

    targets = adb("shell", "dumpsys", "accessibility")
    component = "org.smallview.ray/.DarkPhoneService"
    assert all(key + ":{" + component + "}" in targets for key in ("button", "shortcut key"))
    wait_for_shade(False)
    shot(0, "phone-before")
    shot(mirror, "mirror-before")
    adb("shell", "input", "tap", *map(str, button))
    capture_dark()
    adb("shell", "input", "tap", *map(str, button))
    wait_for_shade(False)
    time.sleep(.5)
    shot(0, "phone-restored")
    check(folder)
    for file in folder.glob("v09-*.png"):
        shutil.copyfile(file, folder / file.name.replace("v09-", "floating-"))
    shot(0, "phone-before")
    shot(mirror, "mirror-before")
    volume_shortcut()
    capture_dark()
    volume_shortcut()
    wait_for_shade(False)
    time.sleep(.5)
    shot(0, "phone-restored")
    check(folder)
    print("Android's floating and volume shortcuts both worked.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--folder", required=True, type=Path)
    parser.add_argument("--button", required=True, nargs=2, type=int, metavar=("X", "Y"))
    parser.add_argument("--mirror", type=int, default=1)
    args = parser.parse_args()
    run(args.serial, args.folder, args.button, args.mirror)
