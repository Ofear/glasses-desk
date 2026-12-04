# Glasses Desk site

This is the public Android beta site. Wix Headless serves the files in this folder. The download buttons use the APK from GitHub Releases.

To view it locally, run `python3 -m http.server 8765` from this folder and open `http://127.0.0.1:8765`.

Upload `index.html`, `style.css`, `site.js`, and `assets/` as a static site. Keep `index.html` at the top level. See [Wix static upload](https://dev.wix.com/docs/go-headless/wix-managed-headless/other-frameworks/your-own-frontend/upload-a-static-site).

For a new beta release, update the APK links and version text in `index.html`. The pictures and video are from Android test runs. The main preview uses the app's curve geometry with real Android app pictures. The room is an illustration.
