# ProPrompter

A teleprompter and camera app for Android. You can record with the phone camera or with a DSLR/mirrorless camera over HDMI or USB, and use the phone as a mirrored prompter on a beam-splitter rig.
Kotlin · Jetpack Compose · CameraX 1.5 · min Android 8.0, target Android 16.

## Get the APK

**Option A: GitHub (no install needed)**
1. Make a new GitHub repo and upload this whole folder (keep the hidden `.github` folder).
2. The **Actions** tab starts "Build APK" on its own. It takes about 6 minutes.
3. Open the finished run and download **ProPrompter-apk** from Artifacts. Unzip it and install `app-release.apk` (allow "Install unknown apps").

**Option B: Android Studio**
Open the folder, let Gradle sync, then use **Build ▸ Build APK(s)**, or press Run with your phone connected.

## Features

### Teleprompter
- A frame-accurate scroll engine. Speed scales with font size, so your reading pace stays the same when you change the text size.
- **Voice follow**: on-device speech recognition scrolls to the line you're saying.
- Tap to play or pause, and drag to scrub. You can jump back, jump forward and restart.
- Countdown before starting: Off, 3, 5 or 10 seconds.
- Text settings: font size (18–120), line spacing, side margins, bold, left or centre alignment, and 5 colours tuned for prompter glass.
- A reading guide (eye-line) with an adjustable position. Lines you've already read fade out.
- `[Stage notes]` show smaller and in the accent colour. Voice follow skips them.
- Mirror horizontally and flip vertically for beam-splitter rigs. The screen can lock at full brightness and stays awake.
- Time remaining and progress are shown live.

### Studio camera
- Camera picker shows every lens with its 35 mm-equivalent focal length, plus **external USB/HDMI cameras**. Hot-plug is detected, and you can rescan.
- **Exposure**: auto with EV compensation and AE lock, or full manual ISO and shutter. A "180° rule" button sets the shutter for the current frame rate. Anti-flicker can be set to 50 Hz, 60 Hz, Auto or Off.
- **Focus**: continuous AF, tap-to-focus with optional lock, or manual focus with a distance readout in metres. Pinch to zoom, with zoom presets. Torch control.
- **Colour**: Auto/Daylight/Cloudy/Shade/Tungsten/Fluorescent white balance, or **Kelvin 2000–10000 K** with green–magenta tint. AWB lock.
- **Video**: 480p, 720p, 1080p or 4K (only what the lens supports). Frame rates of 24, 25, 30, 50 or 60 fps where the sensor supports them. Bitrate Auto or 10–100 Mbps. OIS/EIS stabilisation. Audio on or off, with external-mic detection.
- Recording timer, file size, live audio meter, pause/resume, and quick access to your last take.
- Guides: rule-of-thirds, centre mark, and social crop frames (9:16, 1:1, 4:5, 2.39:1 …).
- A prompter overlay under the lens, with adjustable size and opacity for eye contact.
- Videos save to `Movies/ProPrompter`.

### Control from anywhere
- Bluetooth keyboards, presentation clickers, foot pedals and BT camera remotes.
  Space/Enter/PgDn play or pause · arrows or +/− change speed · PgUp jumps back · 0 restarts · R or the camera key records.
- Volume keys change speed. You can turn this off.
- **Wi-Fi remote**: switch it on, then open the URL it shows on any phone or laptop on the same Wi-Fi. You get play/pause, speed, jumps, restart, record, and live progress.

### Scripts
- A library with word counts and read-time estimates. You can create, edit, duplicate and delete scripts.
- Import `.txt` files, or share text into the app from any other app.
- Cue chips in the editor: [PAUSE] [BREATHE] [SMILE] [LOOK AT CAMERA] …

## Using a DSLR

| Goal | Setup |
|---|---|
| Record into the phone | Connect the camera's **clean HDMI out** to an HDMI→USB-C capture card (UVC), plug it into the phone, and open Studio. It appears as **External · USB/HDMI**. Some cameras' USB **webcam mode** works the same way. |
| Record on the DSLR | Use **Prompter** mode on a beam-splitter rig with Mirror on. Drive it with a clicker, a foot pedal or the Wi-Fi remote. |

The external-camera path needs a phone whose Android build supports UVC cameras through the Camera2 API. Most Android 14+ Pixels, recent Samsung phones and many other flagships do. If a capture card is detected but can't be used, the Video tab tells you.

## Notes
- Manual ISO/shutter and Kelvin white balance depend on the phone exposing them through Camera2. The app detects this per lens and tells you if a control isn't available.
- Voice follow uses the system speech recognizer. Some phones won't let it listen while the camera is also recording audio. It always works in Prompter mode.
- The release APK is signed with the debug key so it installs directly. Sign it with your own key before publishing to the Play Store.
