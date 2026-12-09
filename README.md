# EZ TapLoop

Record clicks by tapping on screenshots, then let the app repeat them: it waits, looks for each
button's picture on screen, taps it, and loops.

## Build

Push this folder to a GitHub repo. GitHub Actions (`.github/workflows/build.yml`) builds the APK.
Download it from the repo's **Actions** tab → latest run → **Artifacts** → `EZTapLoop-apk`.

The signing key `app/eztaploop.jks` is in the repo on purpose so every new build installs over the old one.

## First-time setup on the phone

1. Install the APK and open EZ TapLoop.
2. Setup card → **Fix** each item:
   - **Display over other apps** → allow.
   - **Accessibility** → Installed apps → EZ TapLoop → on.
     If it is greyed out: App info → ⋮ → **Allow restricted settings**, then try again.
   - **Battery** → allow (on HyperOS also set Battery saver to *No restrictions* in App info).
   - **Notifications** → allow.
3. **Start click & capture mode** → Android asks to share the screen → choose **Entire screen**.

## Making a script

1. Open your game, tap the bubble.
2. **＋ Add click** → the screen freezes → tap the button → adjust the box → **Done**.
3. Press the real button in the game yourself, then **＋** again for the next click.
4. Undo removes the last click.

## Settings per click (Home → Script menu → script)

- **Find icon**: wait *Wait before looking*, then check the screen every second until the picture
  is found (then tap) or *Give up after* runs out (then stop and notify).
- **Tap after time**: wait, then tap the saved spot without looking.
- Repeat count and wait between loops are at the top.

## Running

Bubble → **Run a saved script** → pick script and repeat count → **Start**.
The bubble shows loop progress (3/7). Tap it to pause; Resume or Stop from the panel.
