# Glasses Remote

Watch YouTube on XREAL glasses from a Pixel in Desktop mode, with the phone screen turned into a black remote. Built for planes: everything works offline with YouTube Premium downloads.

## Install

1. Open the latest release on your Pixel and download `GlassesRemote.apk`.
2. Open the file and allow your browser to install apps when asked.
3. Open **Glasses Remote** and follow the one-time setup list:
   - **Accessibility**: if the switch is greyed out, go to App info → ⋮ → **Allow restricted settings**, then try again.
   - **Media controls** (notification access).
   - **Do Not Disturb** (optional).

Updates install over the old version, and your settings are kept.

## Use

1. Plug in the glasses and choose **Desktop** when the Pixel asks.
2. Tap **Watch** (or the **Watch on glasses** Quick Settings tile).
3. YouTube opens on the glasses; the phone goes black and becomes the remote.

| Gesture on the phone | Does |
| --- | --- |
| Tap | Play / pause |
| Swipe left / right | Back / forward 10 seconds |
| Two-finger swipe left / right | Previous / next video |
| Swipe up | Full screen |
| Hold one finger | Cursor on / off |
| Cursor on: drag / tap / two-finger drag | Move / click / scroll |
| Two-finger tap | Back |
| Two-finger hold | Exit |
| Volume buttons | Volume |

## How it works

- `Watch.kt` finds the glasses display and opens YouTube there.
- `RemoteActivity.kt` keeps the phone screen on but black, so Desktop mode keeps running.
- `GlassesService.kt` (accessibility) draws the cursor and taps/scrolls on the glasses display only.
- `Media.kt` uses YouTube's media session for play/pause and exact seeking.

The app has no internet permission and stores nothing except its own settings.
