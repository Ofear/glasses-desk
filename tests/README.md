# Android checks

## Switch between open windows

Open three apps and save their Android task IDs and window bounds. Open **Switch windows** from an app's toolbar. Check that the middle window is largest and receives app touches. Swipe left and right on the side of the phone. Tap each side window and check that the selected task moves to the middle without opening a new task.

Repeat with four apps. Swipe through every task, then check that the next swipe returns to the first. Open a protected video app with an ordinary app next to it. Check that the video stays on the normal Android display. Press **Exit** and compare the original bounds. Repeat with Android Home, then reopen an app from the phone launcher and check that it opens at full size.

`CarouselLayoutTest` checks order, wrapping, side positions, and swipe direction without a device.

Use a disposable Android phone with Wi-Fi. Disable desktop mode and freeform windows. Install the release APK and use its own notification to pair with Android wireless debugging. Check the selected size at the default and after moving each slider. Choose installed apps from the smaller app list with direct taps and with the phone touchpad.

## Update from Small Screen

Install the 0.25 APK over version 0.24 on a paired test phone. Open the app. Check that its name is Glasses Desk, the phone still shows as paired, and glasses home opens. In Android’s Wireless debugging settings, the previous pair keeps its name. A new install registers as GlassesDesk. Check that enabling the accessibility service and keyboard uses the new app name.

## Separate secure player

Build the player with `tests/build-fixture.sh <output-directory>`. Install its `TestPlayer.apk` alongside the regular Glasses Desk app. It has one launcher entry called **Secure test window**. The launcher itself plays the clip. It declares Android's singleTask launch mode, so opening it a second time can reuse its existing task.

1. For a cold start, stop the test player. Open the app list in Glasses Desk and select **Secure test window**.
2. For a warm start, open **Secure test window** from the normal Android launcher first. Confirm its full-screen bounds. Use Home, open Glasses Desk, and select the same app in its app list.
3. Inspect `adb logcat -d -s SmallScreenTest:I` after each launch. Check the actual player bounds and task ID. Check a recent `event=after3s` line with `playing=true` and a positive playback position. For the warm start, also compare task IDs before and after the picker action.
4. Return to the app list, choose a second installed app, and check its real window size.

The test app marks the video window secure. Its sample is local. No account or network is needed. Screenshots are for the unprotected picker only. Real Netflix playback needs a separate check on the Galaxy and glasses.

## Wake and return to Android Home

Before checking the window menu on a phone, verify that the Glasses Desk accessibility service is enabled and running. Force stop can turn it off while app windows can still open. Use the normal close and reopen path for menu tests. If a test requires Force stop, check and restore Window tools in Android settings before testing the menu again.

Open two apps side by side in Glasses Desk. Use the phone's power button. Wait at least two minutes, then wake and unlock the phone. Tap each app. Check that its menu appears and that both apps keep their window sizes. Repeat with the saved phone link turned off and back on during sleep.

Press Android Home and open each app again from the phone launcher. Check the Android task mode and app bounds. The apps should open at full size. Repeat with Chrome in its own curved window and when unplugging the glasses.

On real glasses, start Crunchyroll with a second app open. Curve the other app. Check the moving picture through the glasses. Repeat by opening Crunchyroll after the other app is curved. The Java test checks the display choice when the player has no top-level secure flag.

## Size checks

Run `PictureTest.java` with the app's `Picture.java`. The saved 0.2 preview images can still be checked with `python tests/check_preview.py evidence/after/no-dex-{preview,distance,fov,smallest}.png`.

For pinned sizes, save a width, move the slider, tap the saved percentage, and compare the two picker frames. Restart the app and check the saved percentage. For recent apps, open two installed apps at the selected size, return with a tap on the black edge, and check the order after restarting. Swipe the black edge and tap it without touching an icon to test selection from the phone.

## App list and size panel in 0.4

Open the app list at 67%. Tap the empty space just inside a corner of the list. The same list must stay open. Swipe the outer black edge to change the white focus ring, then tap the edge. Check the actual foreground app and its bounds. Open both the all-apps and recent-apps tabs. Set the picture to 25%. With more than one page of apps, tap next and previous and compare the app names. Open the size panel and use a saved 67% size. The first bounds must return.

## Text and buttons in 0.5

At the same 67% picture width, open the test player at 100%, 65% and 80% text size. Collect the native player's after3s log for each as `100%: after3s ...` and the same for 65% and 80%. Run `python tests/check_content_size.py evidence/after/v05-content.txt`. Open a second installed app at 65% and check its native density. Tap the edge to return and inspect the previous task. Repeat after a permission sheet and a force-stop of the controller. The phone display density and picture bounds must stay the same.

## Search keyboard and companion in 0.6

The test player opens a plain search page. Open that page at 67% and at 25%. Tap its search field. Type `Glass 5`, delete the final digit, enter `6` and tap Search. The app displays **Search received** only for the exact text and the Search action. Check that returning to the list, leaving the viewing session and stopping the controller restore the original input method. When the system reserves space for the keyboard switcher, the four rows of keys must end above it.

Run `python tests/check_keyboard.py evidence/after/v06-keyboard.png 320 180 1600 900` against the 1920 × 1080 reference screen. Use bounds `720 405 1200 675` for the small example. For the old 0.6 release only, the companion test used two installations. The current release includes the blackout and uses just Glasses Desk. A physical HDMI or USB-C display is needed for the phone blackout check.


## Built-in phone darkness in 0.7

Use a paired phone with a second screen in mirror mode. Remove the old companion from the test phone. Enable the new service from **Dark phone screen → Open settings**. In the app list, press the same volume key twice. Compare the actual phone and second display outputs independently. The phone must contain only black pixels and the mirror must keep the list. A normal Android screenshot omits the black layer and cannot prove the phone went black. Repeat the gesture, stop the app, unplug, and leave the list. Check for restored touch as well as visible pixels. Run the same volume gesture in an app opened through the list.

On the emulator, Android’s test input device (`uinput`) sends volume key events through the hardware input path. Capture both display outputs with the emulator console. Run `MirrorTargetTest` to check that a virtual display showing its own content cannot stand in for the glasses.


## Android shortcut and glasses in 0.9

Assign the Glasses Desk service to Android’s floating button. Open the picker with a connected second screen. Capture each display directly before and during blackout. Tap the dark phone to restore and capture it again. Save the five captures as v09-phone-before.png, v09-phone-dark.png, v09-phone-restored.png, v09-mirror-before.png and v09-mirror-dark.png. Run `python tests/check_dark_shortcut.py evidence/after`. Check Android’s power state separately because the phone stays awake. Repeat while a native player is open and after disconnecting the second screen. The real Galaxy and RayNeo need their own cable test.

On a two-display emulator with the app list open and the two Android shortcuts assigned, run `python tests/run_dark_shortcut.py --serial EMULATOR --folder OUTPUT --button X Y`. Use the center of the floating button for X and Y. This captures independent output, checks the phone stays awake and tests the native volume shortcut in both directions.

## Version 0.10

Run `python tests/check_view_controls.py evidence/after/v10 --legacy-labels` against the saved Android layouts. It checks both sliders around the preview, a real app icon at both text settings, the saved pair and recent apps. The independent screen test in `run_dark_shortcut.py` now captures the two outputs for each shortcut. The floating-button coordinates come from the test phone's SystemUI touch region.

To repeat the native-window check, select **Secure test window** with 65% text. Tap the player and move its grip left. Tap **+** and open Clock. Both tasks must be visible in Android at their own bounds and at 65% of the original density. Hold a finger on the exposed left window for four seconds. Release, let the bar hide, then minimize, restore and close the player. Check the actual window frames and task list after each tap. The external test player keeps its secure flag throughout.

## Version 0.11

Use an Android emulator in landscape (rotation 1) with the installed test player and a paired Glasses Desk session. Enable its window controls. Open the player at the normal centered size. Tap the player, then **Move / resize**. Run `python tests/check_live_gestures.py --serial EMULATOR`. The check sends contacts through the emulator touch device. It reads the player's own Android window while the contacts are down. It checks movement, pinch, both edges and a corner.

Select **Left half → Done**. Tap the player again, tap **Add app**, then open Clock. It must start centered. Set it to **Right half**. Hide the player, open **Add app → Hidden windows**, and select the player. Check that the two native windows return to their places. **Done** must also let the player's own **Open search** button work.

## Version 0.12

With the secure player open and the accessibility service enabled, run `python tests/check_toolbar_timing.py --serial EMULATOR`. The test sends a short tap and a 4.5 second hold. It checks the first visible Android window, its visibility throughout a hold and the idle time after release. The timings include input and frame reads from the host.

Check the home page on a fresh install, after allowing notifications, and with an existing pair. Switch Wireless debugging off on a paired test phone, then on. Reopening the app list must keep the pair, including when Android changes the port. A failed connection must offer reconnect and manual entry. Check that returning from Wireless settings keeps the entry available.

At about 51% picture width on the 2340 × 1080 emulator, Clock can need more height than the initial 551 px. Try both the player and Clock at this size. After **Hide** and restore, open **Move / resize**. Put the two apps on opposite sides and tap left, right, left. The center of the bar must follow the app that received the tap. Press **Hide** just before the four-second deadline and keep it down across that deadline. The click must still work when released.

## Version 0.13

Use glasses home to open the secure test player. Touch the player, then **Move / resize**. Compare the purple border with the player frame from Android after a move, a pinch, and a reset. Save a screenshot while the editor is open. Run `python tests/check_window_frame.py IMAGE LEFT TOP RIGHT BOTTOM` with the screen coordinates Android reports. Compare the native player's logged button and text pixels before and after the pinch. Change the per-app text slider. Open Search and press **Back** on the window bar. Close the player, restart Glasses Desk, and check the restored position. Reset and check the centered picture. Repeat text size with two apps open.

## Window curves

On an Android 13+ test phone with a second display, open a local color-bar video in an ordinary video app. Tap its window and **Move / resize**. The top two screen icons place the window. The bottom three select its shape. Allow Android screen sharing. Capture the second display as flat.png, left.png and right.png. Without pausing the movie, capture a second left frame as left-moving.png. Run `python tests/check_curve_output.py <folder>` to compare the top edges and the moving movie region. Test a phone tap on the player's native Pause button. The phone view stays flat.

Open a second app at the same height. Put the first app on the left with **Curve left**. Put the second app on the right with **Curve right**. Check that the inner edges match and the top menu leaves the curve in place. Check the separate outputs during the Dark phone shortcut. Open the secure fixture and check that the Android screen-sharing session stops. For an app that starts a protected video after its curve is on, check that the video window returns to the normal Android display. Then exit playback and choose a curve again.

## Resize during playback in 0.15

Hold the secure test player's Pause button to publish a playing media session. During an edge drag, record the native bounds before and while holding a finger. Check the new bounds after release. Save the fixture's two `after3s` log lines with the prefixes `before resize ` and `after resize `. Run `python3 tests/check_playing_resize.py LOG` to check task, player instance, density and progress.

## Chrome window size

Serve `tests/chrome-window-size.html` from a local HTTP server. Open it in a paired Chrome window. Keep the outer frame fixed. In **Move / resize**, set **Text** to 40%, 150%, and back to 40%. Run `python3 tests/check_chrome_window_size.py small.png large.png small-again.png` on the three screenshots. The fixture also sends its page dimensions to the local server log at `/__window_measure`. Keep Text at 100% and shrink a wide frame to half its width and height. Wait for Chrome to finish drawing. Check that the page and toolbar stay small. Set Text to 150% in the half-sized frame. Run `python3 tests/check_chrome_window_size.py --relative wide100.png half100.png half150.png`. Change the shape to tall and narrow at 100%. Check that the fixture switches to one column. Put another app next to Chrome and check that it stays visible.

## Relative window size in 0.17

Use the separate Size check app in the RayNeo Whole Window Size task evidence. Its screen draws a 160-pixel blue bar, an 80 CSS-pixel web button, yellow page text and a grid. Open it from glasses home. Use **Move / resize → Text** to take screenshots at 100% and 50% in the same frame. Resize the frame proportionally and repeat both settings. Save the images as large100.png, large50.png, small100.png and small50.png. Run `python3 tests/check_relative_size.py <capture-folder>` with Pillow and NumPy. The test checks both axes, the outer width, the number of columns and proportional resizing. Tap the pink button at 50% and check that it turns green.

## Native menu size and sharing controls in 0.18

Use a test player that reports playback to Android. Open its native search screen. At two window sizes, record the outer window and the search field in pixels at 100% and 50%. Run `python3 tests/check_native_menu.py menu.json playback.json` on the recorded values. The field should shrink inside each fixed window. Start a movie, change the slider, and pause. Check that the same running activity keeps its old density during playback and the pending setting takes effect after pause.

With a separate mirrored display, choose a curve on an ordinary app. Cancel Android’s sharing prompt, reopen the window controls and try again. The editor and touch controls must stay hidden while the prompt is open. Accept sharing and run the curve picture check described above. On a physical phone, open a streaming app next to an ordinary feed. Check that the streaming app can curve while browsing. Start protected playback and check the flat picture, taps and Glasses Desk menu through the glasses. Play a regular video in the curved feed. End protected playback and check the curve choice again.

## Measure window movement

Open the window editor on a landscape emulator. Use a window with room on both sides. The following command measures Clock during three moves and three edge pulls. It saves the sent touch positions and the observed Android window positions. Each gesture lasts 1.5 seconds. Use the protected test player package to repeat the check during playback.

```sh
python3 tests/check_live_gestures.py --serial emulator-5582 --window com.google.android.deskclock/ --measure clock-motion.json
```

## Check the picture during a snap

Open Clock in its normal window on the Android 15 landscape emulator. Save full-size screenshots after pressing Left half and Right half. Run `python3 tests/check_clock_picture.py left.png right.png`. This compares Clock's dark background pixels with the purple border on each side. Android's task position alone cannot catch a picture on the wrong side.

## Check video under a held resize

Play the local Video Resize Check clip. Use the native window with the editor open. Hold the right edge down. Move it by −80, −160, −240 and −120 pixels from its start. Pause the finger at each stop and take a screenshot before you release. Also record the screen and the player's playback log. Check the frame trace with `python3 tests/check_video_resize.py video-details.json`. The trace needs the screenshot edge samples, video frame times, and the yellow marker positions. The screen recording and analysis scripts are in the RayNeo Live Video Resize evidence.
