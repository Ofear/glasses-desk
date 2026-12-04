# Glasses Desk for iPhone

Add the iPhone project here. Use Swift and Xcode on a Mac. The Android app is in [app/](../app/), with its build and tests at the root of the repo.

The Android app uses Android system tools to place other apps in windows. iOS keeps apps separate. Glasses Desk can show its own panels on a connected screen. A web panel can use `WKWebView`, Apple's view for showing web pages inside an app. [Apple app security](https://support.apple.com/en-au/guide/security/sec15bfe098e/1/web/1) · [Apple display guide](https://developer.apple.com/documentation/uikit/presenting-content-on-a-connected-display) · [Apple web view guide](https://developer.apple.com/documentation/webkit/wkwebview)

## Set up the project

1. Fork [Ofear/glasses-desk](https://github.com/Ofear/glasses-desk) and clone your fork to the Mac. A fork is a copy under your GitHub account.
2. Create a branch with `git switch -c ios/first-display`.
3. Create a Swift iOS App project in the `ios/` folder. In Xcode, choose your Apple signing team and a **Bundle Identifier**, the ID for your test app.
4. Pair the iPhone with Xcode. Turn on Developer Mode if asked. Build and run the app on the phone. [Run an app on a device](https://developer.apple.com/documentation/xcode/running-your-app-on-simulated-or-physical-devices) · [Developer Mode](https://developer.apple.com/documentation/xcode/enabling-developer-mode-on-a-device)

## First test with the glasses

1. Unplug the Mac cable. Connect the RayNeo glasses to an iPhone that supports a wired display. Check that the glasses show the phone's Home Screen. [Apple's iPhone display guide](https://support.apple.com/en-us/105099)
2. Open your test app. Show a Glasses Desk panel on the glasses and a button on the phone that updates it. On iOS 26 and earlier, attach the panel to UIKit's `windowExternalDisplayNonInteractive` scene. On iOS 27 and later, use `UISceneAccessory` to ask iOS for that scene. [Apple's connected display setup](https://developer.apple.com/documentation/uikit/presenting-content-on-a-connected-display) · [Apple's older iOS example](https://developer.apple.com/documentation/technotes/tn3187-migrating-to-the-uikit-scene-based-life-cycle#Support-external-display-scenes)
3. Unplug and reconnect the glasses. Test that the phone button still updates the panel. Note your iPhone model, iOS version, glasses model, and what you saw.

## Send the code to GitHub

1. Commit the Xcode project and your test notes. Keep your signing keys and personal Xcode settings on your Mac.
2. Push the branch to your fork. Open a pull request, a request to add your changes, to `Ofear/glasses-desk:main`.

If you have write access to Ofear/glasses-desk, you can clone the main repo and push your branch there instead of using a fork.
