# Inkey for Firefox

Tells the Inkey keyboard which site the current Firefox tab is on, so the Relay bar suggests and
creates aliases for that site.

- On focus of a text field (and on tab switches), the extension posts `{"host": "github.com"}` to
  `http://127.0.0.1:47821/site`. That port is opened by the keyboard on the phone's loopback
  interface only, and only when *Listen for the Firefox extension* is on in Inkey's settings.
- Every request carries the pairing code from Inkey's settings; others are refused.
- Only the host name is sent: no path, no page content. Private tabs are skipped.

## Try it over USB (temporary install)

1. On the phone: Developer options → USB debugging on. In Firefox: Settings → Remote debugging via USB on.
2. On the computer: install `adb` (`sudo apt install adb`) and Node.js, plug the phone in, accept the prompt.
3. `adb devices` to get the device id, then from the repo root:

   ```
   npx web-ext run --target=firefox-android --android-device=<id> \
     --firefox-apk org.mozilla.firefox --source-dir extension
   ```

The extension stays until Firefox restarts. For a permanent install, it has to be signed by
Mozilla (unlisted, `web-ext sign --channel=unlisted`), then installed from file in Firefox.
