# WallArt for Fire TV

Shows your own art on the TV, one picture at a time, with a slow crossfade. The pictures come from the `art/` folder of this repo: push an image and the TV picks it up.

It is a small Android app (about 80 KB) with no libraries beyond the Kotlin standard library. Open **WallArt** from the Fire TV home screen to show the art full screen.

Package `com.pj.wallart`. Fire OS 6 and newer (`minSdk` 25).

## Screensaver and sleep

WallArt is not a screensaver and never changes the TV's screensaver setting.

- While WallArt is open, it stands in for the screensaver: it keeps the screen on, so the TV's screensaver does not start over the art.
- When the TV has had no remote input for its **Sleep Time** (Settings > Display & Sounds > Screensaver), WallArt stops holding the screen on and the TV goes to sleep as usual. Any button press starts the wait again.
- If Sleep Time is set to Never, the art stays up until you leave the app.

## Adding art

1. Put `.jpg`, `.jpeg`, `.png` or `.webp` files in the `art/` folder.
2. Commit and push.
3. The TV checks GitHub when the frame opens (if the last check is more than 15 minutes old), and then every 3 hours. To check right away, press the **Menu** (☰) button on the remote.

New pictures are shown next, ahead of the rest. Pictures deleted from `art/` are deleted from the TV.

Tips:

- Size: add pictures at any size. A GitHub Action (`.github/workflows/resize-art.yml`) shrinks anything larger than 3840 px on its long side to 3840 px (full 4K) within a minute or two of the push or upload, and commits the result as "Resize art for the TV". Because of that commit, run `git pull` before pushing from your Mac again. GitHub's website accepts files up to 25 MB; git up to 100 MB.
- Everything already downloaded stays on the TV, so the frame keeps working without internet.
- The repo must stay public. The TV reads it without a login.

## Settings: `art/wallart.json`

All fields are optional. A change is picked up at the next check, like a new image.

```json
{
  "intervalMinutes": 1.5,
  "shuffle": true,
  "showCaptions": false,
  "fit": "auto",
  "syncHours": 3,
  "captions": {
    "starry-night.jpg": { "title": "The Starry Night", "artist": "Vincent van Gogh", "year": "1889" }
  }
}
```

| Setting | What it does |
| --- | --- |
| `intervalMinutes` | Time on each picture. Decimals are fine (`0.5` is 30 s). |
| `shuffle` | `true`: random order, no repeats until every picture has been shown. `false`: alphabetical order by file name. |
| `showCaptions` | Show title, artist and year at the bottom. The remote's OK button toggles it anyway. |
| `fit` | `auto`: fill the screen when the picture is close to 16:9, otherwise show it whole on a blurred, darkened copy of itself. `contain`: always show the whole picture. `cover`: always fill the screen (crops the edges). |
| `syncHours` | How often the TV checks GitHub while the frame is showing. |
| `captions` | Per-file captions, keyed by file name; they override the file name. Without an entry, the caption comes from the file name: a leading number is dropped and " - " separates artist from title, so `001 Katsushika Hokusai - South Wind, Clear Weather.jpg` shows "South Wind, Clear Weather" by Katsushika Hokusai. |

## Remote

| Button | Action |
| --- | --- |
| OK or Up | Show or hide the caption |
| Right / Fast-forward | Next picture |
| Left / Rewind | Previous picture |
| Play/Pause | Pause or resume the slideshow |
| Menu (☰) | Check GitHub for new pictures now |
| Back or Home | Leave |

## Efficiency

- Between changes nothing on screen moves, apart from a shift of a few pixels every 3 minutes against burn-in. The GPU is idle.
- Each picture is decoded to the screen's size, not its full resolution. Only the picture on screen (and, during a change, the next one) is in memory.
- Checking GitHub uses an ETag: when nothing changed, GitHub answers "not modified", which is tiny and does not count against its rate limit (60 requests an hour per IP without a login). A picture is downloaded once and again only if it changes.

## Installing on the TV

With ADB connected to the TV (`adb connect <tv-ip>:5555`):

```bash
adb install -r WallArt-2.4.apk
```


## Building

You need JDK 17 or newer and the Android SDK. With `sdk.dir` in `local.properties`:

```bash
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`.

Release signing reads `keystore.properties` in the project root (git-ignored). Always sign with the same keystore: the TV refuses an update signed with a different key, and the only way round that is to uninstall first.

## Code

| File | Role |
| --- | --- |
| `ArtLibrary.kt` | Mirrors `art/` from GitHub into the app's storage; reads `wallart.json`. |
| `ArtDecoder.kt` | Decodes a picture at screen size, applies EXIF rotation, makes the blurred backdrop. |
| `FrameView.kt` | The frame: order, crossfade, captions, remote, timers. |
| `FrameActivity.kt` | The app: full screen, keeps the screen on until the TV's sleep time. |
