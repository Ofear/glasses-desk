# Glasses Desk

Move, resize, and curve Android app windows on AR glasses.

**[Visit the website](https://headless-zoitgtfqeci-ofirh6-1406.wix-site-host.com/)** · **[Download the Android beta](https://github.com/Ofear/glasses-desk/releases/latest)** · [Setup](#first-use) · [Download the 58-second demo](https://github.com/Ofear/glasses-desk/releases/download/v0.25/GlassesDesk-Demo.mp4?download=1)

## See Glasses Desk in use

![Curved preview with Google Photos and Webb’s First Images in Chrome](website/assets/webb-curved-preview.webp)

Curved preview made from real Android app pictures.

[Cosmic Cliffs](https://esawebb.org/images/weic2205a/) · NASA, ESA, CSA, and STScI. [Webb illustration](https://esawebb.org/images/ann2203a/) · ESA/ATG medialab. [Webb sound illustration](https://esawebb.org/images/ann2208a/) · NASA, ESA, CSA, Joseph Olmsted (STScI). [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

<details>
<summary>Phone screen and moving preview</summary>

<img src="docs/media/glasses-desk-home.webp" width="200" alt="Glasses Desk home and picture size controls">

![Chrome curves beside Clock in an Android test](docs/media/curved-windows-preview.gif)

The pictures and video come from Android test runs.

</details>

## First use

Use a Galaxy S23 Ultra and a RayNeo GT Max. Connect the glasses by cable. Turn DeX off, use screen mirroring, and keep the phone awake.

Used Small Screen before? Install Glasses Desk over it to keep your settings.

Open Glasses Desk. **Finish setup** shows one button for each step that is still open. The buttons update when you return from Android Settings. **Turn on window controls** opens Accessibility. Choose **Glasses Desk dark mode** there. Pairing notifications are optional and appear only before pairing. On a paired phone, **Open glasses home** reuses the saved pair. If Wireless debugging is off, the app offers a way to reconnect with the connection port. You can still manage the saved pair from **Phone paired**.

1. Connect the phone to Wi-Fi. Open Glasses Desk and tap **Pair this phone**, then **Pair from notification**. Allow notifications.
2. In Android Developer options, turn on **Wireless debugging**. Tap **Pair device with pairing code**. Leave the code on screen.
3. Pull down the notification. Tap **Enter code** and send the six digits. Wait for **Phone connected**. Tap the notification and then **Done**.

## Glasses home

Tap **Open glasses home**. The icons appear inside the chosen picture size. A lavender ring marks the current choice. Tap an icon on the phone. You can also watch the glasses and swipe the space beside the app on the phone to move the highlight. Tap the edge to open the highlighted app. Touch the app itself to use its normal controls. Tap outside the app to return to the list.

Swipe the icons left or right to change page. The left menu has All apps, Recent apps, Size and ×. Tap × to leave glasses home. A saved pairing shows on the home and pairing pages. You can still choose to pair again.

**Recent apps** shows up to six apps that opened at the chosen size. The list stays on this phone. Netflix appears if its phone app is installed and enabled in this profile. Some apps limit their window size. Glasses Desk checks the selected app's own Android window.

## Show the phone battery

On the Glasses Desk home page, tap **Phone battery**. Turn on **Show phone battery** and set **Opacity** to choose how clear it looks. Tap **Done**. A small percent appears in the top right in glasses home and while you use apps. It is red up to 15%, orange up to 30%, yellow up to 50% and green above 50%. The choice is off at first.

## Curve a window

Connect the glasses and turn DeX off. On Android 13 or later, tap a window, then **Move / resize**. Tap one of the three screen icons at the bottom. From left to right they are **Curve right**, **Flat** and **Curve left**. Purple shows the saved choice. Hold an icon to read its name. The two split-screen icons at the top place the window on the left or right half. Each app saves its own choice. Android asks to share the phone screen when a new curve session starts. The window controls hide while you answer. On the phone, choose **Entire screen** and tap **Start**. The picture goes straight to the connected glasses. Glasses Desk does not record or upload it.

Android can block screenshots while a protected movie plays. A normal Chrome tab can use the Android screenshot buttons.

With screen sharing, the phone picture stays flat. On the glasses, the parts of the phone’s status and navigation bars over a curved window are hidden. The five top buttons stay flat and the window keeps its curve. Use **Curve left** on the left window and **Curve right** on the right. The outside edges look closer. The two inside edges line up when the windows are the same height and line up.

Flat is the default. With Netflix or another protected window open, choose a curve on the other app. For apps that can draw on their own small display, the phone and the glasses show the same curve with normal mirroring. The protected app stays on the normal Android display. Opening a protected app ends an active screen sharing session. Pick the curve again in the other app. An Android system sharing indicator also lets you stop the session.

## Save or change the size

Move **Picture width** on the home page to see the new size. For saved sizes, tap **Size & pins** on the home page or **Size** in the app list. Move **Picture width** and tap **Pin this size** to save it. Tap a saved percentage to use it again. Tap **Done**, then pick an app. Tap **Distance & field of view** on the home page to see both sliders. Both change the starting picture size. The glasses handle head movement.

## Make app text and buttons smaller

Tap **Size** in the app list. Drag the top slider to change the picture width. Drag the bottom slider to change text and buttons from 50% to 100%. The list shows the change as you drag. Tap **Done** and open an app. Some apps choose their own text size.

On Android 13 or later, tap an app window and open **Move / resize → Text**. In apps that draw on their own small display, 50% draws items half as wide and half as tall as 100% in the same window, up to the drawing limit. This includes text, pictures and buttons. Each app keeps its own setting. To go back to Android’s normal view, open **Move / resize** again and tap **Normal view**.

In Netflix, the same slider is called **Menu**. It sets the size of text and buttons in the native Android window. Shrinking the window also shrinks these controls. If Android reports a video is playing, the app saves your choice and applies it when playback stops. The video stays flat on its normal display. Very large windows can reach Android’s drawing limit before the smallest size.

## Arrange your windows

New apps open in the center. Tap an app to show its bar as soon as you touch it. The bar hides after four seconds without touch. In **Move / resize**, tap **Done** when you finish.

- Drag **Move / resize** to move the window. Tap it once to open layout mode. In layout mode, drag inside the window with one finger. Pinch with two fingers to make it bigger or smaller.
- Pull a side to change width. Pull the top or bottom to change height. Pull a corner to change both.
- Tap **Left half** or **Right half** to fit the window on one side. Tap **Done** to use the app again. Tap **Add app** to open a second app. Apps you moved open in their saved place.
- The top icons are Move / resize, Add app, Hide, Close and Back. Hold an icon to see its name. Back goes to the app you touched.
- The window resizes while you drag. When Android reports video playback, Glasses Desk leaves time between size changes for the player to draw.
- In **Move / resize**, use the **Text** slider to change just this app. Glasses Desk keeps your choice.
- In Chrome on Android 13 or later, **Text 100%** keeps the page and address bar in proportion to the window. Halving both sides keeps the layout and halves the buttons. A tall, narrow shape can still show the site's phone layout. **Text 150%** makes the page and address bar bigger inside the same frame. The site's own Chrome zoom setting still applies. Glasses Desk saves one Text size for the browser window. If Chrome plays audio or video, Android can return it to normal size. **Normal view** also returns Chrome to normal size and sets the window flat.
- The purple border follows the app edges Android reports. Moving a window saves its place and size. Choose **Reset position** to use the current centered picture size again.
- **Hide** puts the window in **Hidden windows** in the app list. Tap its name there to bring it back to its last place and size. This list lasts for the current viewing session. **Close** closes the app window.

## Make the phone screen dark

Use **Turn on window controls** on first setup, or **Window controls & dark mode → Change settings** later. In Android Accessibility, select **Glasses Desk dark mode** and turn on its shortcut. Choose the shortcut you want on your phone, such as the floating accessibility button. If the button is shared, pick Glasses Desk dark mode from Android's list.

Open glasses home with the glasses connected. Your chosen shortcut makes the phone black while it stays awake. Tap the dark phone or unplug the glasses to bring it back. Android controls the volume keys. Wired dark mode needs Android 14 or later.

Glasses Desk includes the phone blackout from [Glasses Mode 0.4](https://github.com/yumlevi/glasses-mode/tree/v0.4). Its black layer attaches to the phone display. The existing phone pairing sets the layer’s mirror flag. The license ships with the app.

## Build and tests

**Building for iPhone?** See the [iOS start guide](ios/README.md).

Run ./build.sh with Java 17, Android SDK 35 and build-tools 35.0.0. The script downloads dependencies listed in app/dependencies.lock and checks their hashes. It signs out/SmallScreen.apk using an Android debug keystore. ANDROID_HOME and ANDROID_DEBUG_KEYSTORE can override the paths. License files ship inside the APK.

See [Android tests](tests/README.md) for checks with a separate player. Netflix on the physical phone and glasses needs a separate check.
