<div align="center">

# 🛋️ CouchPad

**Free, no-fuss alternative for your Google TV remote.**

A pocket remote for Google TV & Chromecast over your home Wi-Fi. Pair once, then it just connects. No cable, no ADB, no Google account, no cloud.

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Material 3](https://img.shields.io/badge/Material-3-6750A4)
![Local only](https://img.shields.io/badge/Network-local%20only-blue)

<img src="screenshots/hero.png" alt="CouchPad screenshots: D-pad remote, touchpad, TV switcher and settings" width="100%">

[**Download the APK**](CouchPad.apk) · [Install guide](#installing-the-app) · [Troubleshooting](#troubleshooting)

</div>

---

CouchPad talks to your TV the same way the remote in the Google Home and Google TV apps
does. It was built to replace a broken Chromecast remote, and is installed straight from
an APK rather than the Play Store.

## Highlights

| | |
|---|---|
| 🔎 **Auto-discovery** | Finds your TV on Wi-Fi, or type its IP address |
| 🔐 **Pair once** | Enter the 6-character code from the TV, and it reconnects by itself afterwards |
| 🎮 **D-pad or touchpad** | Tap arrows, or swipe to move; hold keys to repeat or long-press |
| 🔊 **Phone volume keys** | Your phone's volume buttons control the TV while the remote is open |
| ⌨️ **Keyboard** | Type on your phone, text appears on the TV |
| 🚀 **App shortcuts** | One-tap Netflix, YouTube, Prime Video, Disney+ and more, fully customisable |
| 📺 **Multiple TVs** | Pair several and switch between them |
| 🧩 **Widget & quick tile** | Power, volume and play/pause from the home screen or quick settings |
| 🌗 **Light & dark** | Material 3 design that follows your system theme |

## Screenshots

<table>
  <tr>
    <td align="center"><img src="screenshots/01-remote-dpad-dark.png" width="200"><br><sub>D-pad (dark)</sub></td>
    <td align="center"><img src="screenshots/02-remote-dpad-light.png" width="200"><br><sub>D-pad (light)</sub></td>
    <td align="center"><img src="screenshots/03-remote-touchpad-dark.png" width="200"><br><sub>Touchpad</sub></td>
    <td align="center"><img src="screenshots/13-keyboard-sheet-light.png" width="200"><br><sub>Type on the TV</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="screenshots/08-pairing-discovery-dark.png" width="200"><br><sub>Find your TV</sub></td>
    <td align="center"><img src="screenshots/10-pairing-code-dark.png" width="200"><br><sub>Enter pairing code</sub></td>
    <td align="center"><img src="screenshots/12-tv-switcher-sheet-dark.png" width="200"><br><sub>Switch TVs</sub></td>
    <td align="center"><img src="screenshots/14-shortcut-editor-dark.png" width="200"><br><sub>Edit shortcuts</sub></td>
  </tr>
</table>

<details>
<summary>More screens (settings, errors, empty states)</summary>

<img src="screenshots/00-overview.png" alt="All screens overview" width="100%">

</details>

## What you need

- An Android phone running Android 8.0 or newer.
- The phone and the Chromecast / Google TV on the **same Wi-Fi network**.
- The Chromecast must already be set up and connected to that Wi-Fi.

You do **not** need a cable, USB tethering, developer mode, ADB, a Google account or
any cloud service. Everything happens on your local network.

## Features

- **Finds your TV** on the Wi-Fi automatically, or you can type its IP address.
- **Pairs once** using a 6-character code shown on the TV.
- **Connects by itself** every time you open the app, and reconnects after Wi-Fi
  drops, the TV sleeping, or the TV getting a new IP address.
- **Remote controls:** D-pad with OK (or a swipe touchpad instead), Back, Home, Power,
  volume up / down, mute, rewind, play/pause, fast-forward, channel up / down. The phone
  vibrates on each press (can be turned off).
  - Holding a D-pad arrow or a volume key repeats it.
  - Holding OK, Back or Home sends a long press to the TV.
- **Phone volume buttons** change the TV volume while the remote screen is open.
- **Keyboard:** type on your phone and the text appears in the TV's selected text box.
- **App shortcuts:** a row of one-tap buttons that open apps on the TV (Netflix, YouTube,
  Prime Video and Disney+ by default). You can add more from a list, add your own,
  remove them and change their order.
- **Several TVs:** pair more than one TV and switch between them; rename or forget a TV.
- **Home-screen widget** with Power, Volume −, Volume +, Play/Pause and Home.
- **Quick-settings tile** that toggles play/pause with one tap.
- **Settings:** D-pad or touchpad, vibrate on press, keep the screen on while the app is
  open, and a help note about TV volume (HDMI-CEC).

## Installing the app

1. Build the app (see [Building from source](#building-from-source)) or get the file
   `app/build/outputs/apk/debug/app-debug.apk` from this project folder.
2. Copy `app-debug.apk` to your phone. Any way works: plug the phone into the computer
   with a USB cable and copy it into the phone's `Download` folder, or send it to
   yourself by any file transfer you like.
3. On the phone, open the file (in the **Files** app, or whichever app you used to
   receive it) and tap it.
4. Android will say that app is not allowed to install unknown apps. Tap **Settings**,
   turn on **Allow from this source** for that app, go back and tap **Install**.
5. **Play Protect** may warn that the app is unknown or was not scanned. That is
   expected for an app that does not come from the Play Store. Choose the option to
   install anyway (it may be under **More details**).

This is a *debug-signed* build meant for personal use. To update the app later, install
a newer `app-debug.apk` built on the same computer over the old one; your paired TVs are
kept. A build from a different computer is signed differently, so you would have to
uninstall the old app first (and pair again).

## First run: pairing

1. Make sure the TV is **on**, showing the Google TV home screen, and connected to Wi-Fi.
2. Open **CouchPad** on the phone and tap **Find my TV**.
3. The app lists the TVs it finds. Tap yours.
   - If nothing appears after a few seconds, the app shows tips and an **Enter IP
     address** option (see [Troubleshooting](#troubleshooting)).
4. The TV shows a 6-character code (numbers and the letters A–F). Type it on the phone
   and tap **Pair**.
   - If the code is wrong, the app tells you; if the TV shows a new code, type the new one.
5. Done. The remote screen opens and the status under the TV name says **Connected**.

From then on, opening the app connects to the last TV you used without any taps. If the
connection drops, the status shows **Reconnecting…** and the app keeps trying on its
own, and also looks for the TV on the network in case its IP address changed. When you
leave the app, the connection is kept for 30 seconds and then closed; it reconnects
when you come back.

## Using the app

**Top bar.** The TV name (tap it to switch TVs), the connection status, the red Power
button, and a ⋮ menu with **Edit shortcuts** and **Settings**.

**D-pad or touchpad.** Choose in **Settings → Control mode**.
- *D-pad:* tap the arrows and the OK button in the middle.
- *Touchpad:* swipe on the pad to move one step at a time (keep dragging for more
  steps); tap the pad for OK.

**Volume.** Use the on-screen volume pill or the phone's own volume buttons. The phone
buttons only control the TV while the remote screen is showing and connected;
elsewhere they change the phone's volume as normal.

**Keyboard.** First select a text box on the TV (for example a search field), then tap
the keyboard button on the phone. What you type appears on the TV as you type. The
**Send** button (or the keyboard's send key) presses Enter on the TV.

**Shortcuts.** Tap a shortcut to open that app on the TV. Tap **Edit** at the end of the
row (or ⋮ → Edit shortcuts) to add, remove or reorder them.
- **Add from catalogue** has Netflix, YouTube, Prime Video, Disney+, YouTube Music,
  Spotify, Plex, Apple TV, Twitch and Play Store.
- **Add custom shortcut** takes a name and either the app's **package name** (for example
  `com.example.tvapp`) or a full link (for example `https://example.com`). You can find
  an app's package name in its Play Store web address after `id=`.
- Shortcuts work by sending a link to the TV. Some apps ignore links, and the TV gives
  no feedback, so if a shortcut does nothing, that app does not support it (or is not
  installed on the TV).

**Multiple TVs.** Tap the TV name at the top to see your TVs. Tap one to switch to it,
use **Rename** or **Forget**, or **Pair another TV**.

**Home-screen widget.** Long-press an empty spot on your home screen, choose
**Widgets**, find **CouchPad** and drag it onto the screen. It controls the last TV you
used. Tapping the TV name on the widget opens the app; on a widget too small to show the
name, tap the remote icon before the buttons instead.

**Quick-settings tile.** Swipe down twice from the top of the screen to open quick
settings, tap the pencil (edit) icon, and drag the **CouchPad** tile into your tiles.
Tapping the tile sends play/pause to the last TV you used; long-pressing it opens the app.

The widget and tile connect to the TV for each press and disconnect a few seconds later,
so the first press can take a moment. If the TV can't be reached, a short "TV not
reachable" message appears.

## Troubleshooting

**The app can't find my TV.**
- Check the TV is on and the phone is connected to the same Wi-Fi network as the TV
  (not using mobile data).
- Guest Wi-Fi networks, and routers with "AP isolation" or "client isolation" turned on,
  stop devices from seeing each other. Use your main network or turn that setting off
  in the router.
- Type the TV's IP address instead: on the pairing screen tap **Enter IP address**. To
  find the address on the TV, go to **Settings → Network & Internet**, select your Wi-Fi
  network, and look for the IP address (it looks like `192.168.1.20`).

**Volume or TV power doesn't respond** (but other buttons work). The Chromecast controls
the TV's power and volume through **HDMI-CEC**. Turn it on in your *TV's* settings; makers
call it different names, such as Anynet+ (Samsung), Bravia Sync (Sony), SimpLink (LG) or
similar. On the Chromecast, also check **Settings → Display & Sound → HDMI-CEC**.

**The app says "Needs pairing" / "This TV no longer recognises your phone".** This
happens if the TV was factory reset, or it now presents a different identity. Tap
**Pair again**. You also have to pair again if you clear the app's data or reinstall it.

**"Reconnecting…" doesn't go away.** If it has not recovered within about 30 seconds, check
the TV is awake and on Wi-Fi. **Pair again** is only shown when the TV has repeatedly refused this phone.

**The widget or tile is slow, or says "TV not reachable".**
- The widget and tile use the TV's last known address and do not search the network. If
  the TV's IP address changed, open the app once so it finds the TV again.
- Some phones restrict apps in the background to save battery. In the phone's
  **Settings → Apps → CouchPad → Battery**, choose **Unrestricted** (wording varies by
  phone).
- Check the phone is on the TV's Wi-Fi.

**"Not on Wi-Fi" / "Connect your phone to the same Wi-Fi as your TV".** The phone isn't
on a local network. Turn on Wi-Fi and join the TV's network.

**The Chromecast isn't on Wi-Fi yet.** This app cannot set up a Chromecast or connect it
to Wi-Fi. Do that first with the Google Home app (and, if needed, a USB keyboard or a
replacement remote).

## Known limitations

- The protocol the app uses is not official. A Google TV update could change it and
  stop the app working.
- The phone and TV must be on the same local network, without client isolation. It
  does not work from outside your home network.
- TV power and volume depend on HDMI-CEC between the Chromecast and the TV.
- The Chromecast must already be connected to Wi-Fi; the app cannot set it up.
- The app cannot see which apps are installed on the TV, so shortcuts rely on known links.
- Not included: voice search, casting, Wake-on-LAN, infrared.

## Building from source

The build needs JDK 17 or newer, with `JAVA_HOME` pointing to it. The
Android SDK location is set in `local.properties` (`sdk.dir=...`) in the project folder.

There are two build flavors of the same app:

| Flavor | For | Ads | Shortcut editing |
|---|---|---|---|
| `github` | GitHub releases (the `CouchPad.apk` in this repo) | None, no ad code at all | Free |
| `play` | Google Play | AdMob banner | Locked, unlocked (and ads removed) by a yearly subscription |

From the project folder, in PowerShell:

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk17'
.\gradlew.bat assembleGithubDebug
```

The APK is written to `app\build\outputs\apk\github\debug\app-github-debug.apk`.

Run the unit and integration tests (plain JVM tests, no phone needed):

```powershell
.\gradlew.bat testGithubDebugUnitTest
```

Debug builds of the `play` flavor always use Google's test ads. A Play release needs your real AdMob
IDs, passed as `-PadmobAppId=... -PadmobBannerId=...` or set in `~/.gradle/gradle.properties`; the
build refuses to produce a Play release with the test IDs.

## Project layout

One Gradle module, `app`. Code is in `app/src/main/java/com/projectp/tvremote/`:

| Package | What it does |
|---|---|
| `crypto` | Creates and stores the phone's own key and certificate, used to identify the phone to the TV. |
| `protocol.wire` | Reads and writes the length-prefixed messages the TV uses. |
| `protocol.pairing` | The pairing handshake (port 6467) and the check of the 6-character code. |
| `protocol.remote` | The remote-control connection (port 6466): keys, text, app links, pings, volume. |
| `discovery` | Finds TVs on the Wi-Fi network (mDNS, `_androidtvremote2._tcp`). |
| `data` | Saved TVs, shortcuts and settings, and the built-in shortcut catalogue. |
| `remote` | `RemoteController` (auto-connect, reconnect, commands for the app) and `QuickCommandRunner` (one-off keys for the widget and tile). |
| `ui` | The screens: remote, pairing, TV switcher, shortcut editor, settings. |
| `widget` | The home-screen widget and the quick-settings tile. |

The protocol message definitions are in `app/src/main/proto/`. Tests are in
`app/src/test/`, including a fake TV server that runs the pairing and remote handshakes
in-process.
