# JaiPlayer

[हिंदी में पढ़ें](README.hi.md) · English

> Part of the [KS Labs](https://github.com/kslabs-apps).

## What it does

JaiPlayer plays video and audio files from your phone, TV or computer. It opens a single file or a whole series (a folder of episodes), remembers where you stopped, and lets you choose subtitles and audio tracks. It is free, with no ads and no tracking.

## Platforms

| Platform | Notes |
|---|---|
| Android phone | APK |
| Google TV | its own APK, made for the remote |
| Windows 10 and 11 | installer (.msi); no longer a Beta, tested on a real Windows PC |
| macOS | Apple silicon (M1 and later) only; disk image (.dmg) |

## Download and install

Every version is on the [Releases page](https://github.com/kslabs-apps/jaiplayer/releases). Each release has a `SHA256SUMS` file. To check a download, compare its checksum with the line for that file: on macOS run `shasum -a 256 <file>`; on Windows run `Get-FileHash -Algorithm SHA256 <file>` in PowerShell. The two must match.

**macOS:** open the `.dmg` and drag **JaiPlayer** to **Applications**. If macOS says the app cannot be opened, open **System Settings → Privacy & Security**, choose **Open Anyway** next to JaiPlayer, and confirm.

**Windows:** run the `.msi`. If SmartScreen says "Windows protected your PC", choose **More info → Run anyway**.

**Android phone and Google TV:** download the matching `.apk` (the one ending `-android` for a phone, `-google-tv` for a TV). Allow installing from the app you used to open it when Android asks, then open the file. On Google TV, copy the file to the TV or install it with a file manager app.

To look for a new version, use **Help → Check for updates** (desktop) or **Settings → Updates → Check for updates**; the app shows what is new and installs it when you choose **Install**. It looks by itself only if you turn on **Check for updates automatically** there (off at first): then at most once every 3 days, when you open the app. The version you have is shown in the same place (there is no separate About window).

## First-time setup

There is nothing to set up. Open the app and choose a file. The video player is built in: you do not need to install VLC or anything else.

## Using it

- **Open a file:** choose **Open file…**, or drag a video or audio file onto the window (computer). **Open series or folder…** plays a folder's episodes in order.
- **Controls:** play and pause, back and forward 10 seconds, volume, playback speed, subtitles, audio track, picture-in-picture, fill the screen, and full screen.
- **Keyboard (computer):** Space plays or pauses, the arrow keys seek and change volume, F goes full screen (F11 on Windows), Ctrl+O (Command+O on macOS) opens a file.
- **Remote (Google TV):** the arrow keys move, OK selects, Back goes back.
- **Recent files** on the home screen lets you continue where you stopped. A link with a password or a temporary access code in it (such as a signed link) plays but is not remembered.
- Other apps can hand a video or link to JaiPlayer (Open with…).

## Settings

Open **Settings** (the sliders button at the top right). Every setting with a choice, except the switch under Updates, is a drop-down that shows its current value: click or tap it (on Google TV press OK), pick a value (Up and Down, then OK; Back closes without a change). Buttons, such as Check for updates, do things.
- **General → Language:** System language (it says which language that is now), English or Hindi (हिंदी). It changes at once.
- **Appearance → Theme:** System default (it says Light or Dark now), Light or Dark. It changes at once.
- **Plugins:** set to On or Off recent files, resume, subtitles and audio tracks, and picture-in-picture.
- **This device (Google TV):** On or Off for: match the video's frame rate, and tunnelled playback.

## Privacy

JaiPlayer has no ads, no analytics and no crash reporting. Your files are played where they are and never uploaded. The only network use is the daily check for a new version (and links you choose to play). Settings and the list of recent files stay on your device.

## Troubleshooting

- **The video has no picture or sound on Android:** try another audio track in the Audio menu; some files carry several.
- **macOS will not open the app:** see the Open Anyway steps above.
- **Windows SmartScreen blocks the installer:** choose More info, then Run anyway. The builds are not code-signed; check `SHA256SUMS` first.
- **The window looks too small or cut off on Windows:** make it larger; it never goes below a safe minimum size. Full screen returns to the same size and place.
- **A subtitle does not show:** open the Subtitles menu and choose the track, or load a subtitle file next to the video with the same name.
- **Still stuck:** open an issue on the [Releases page's repository](https://github.com/kslabs-apps/jaiplayer/issues).

## Uninstall and where your data lives

- **Windows:** **Settings → Apps → Installed apps → JaiPlayer → Uninstall.**
- **macOS:** drag the app to the Bin. Settings are in `~/Library/Preferences/com.ks.jaiplayer.plist`; delete that file to remove them.
- **Android and Google TV:** uninstall it like any app. Its settings go with it.
- On Windows the app's small settings are kept under your own user account and are removed with your profile; uninstalling does not touch your media files.

---

# For developers

A multi-platform media player with a shared Kotlin core and native playback engines on each target.

| | |
|---|---|
| **Platform** | Android, Google TV, Windows, macOS (Apple Silicon) |
| **Tech stack** | Kotlin Multiplatform, Compose Multiplatform, Media3/ExoPlayer (Android, Google TV), libVLC 3.x (macOS, Windows) |

## Getting started

```bash
git clone --recurse-submodules <repo-url> ks-jaiplayer
cd ks-jaiplayer
./gradlew :shared:desktopTest                              # tests (needs Node 23.6+ for the language files)
./gradlew :desktop:mac:run              # macOS
./gradlew :mobile:android:installDebug  # Android phone or Google TV
```

The desktop app plays through libVLC 3, which the build downloads and bundles with its LGPL plugins. Nothing else needs to be installed.

## Release

Releases are cut by pushing a semantic version tag (`git tag v1.2.3 && git push --tags`). The workflow is shared by every KS-Suite Kotlin app and lives in [ks-utility](https://github.com/kslabs-apps/ks-utility/blob/main/specs/release-workflow.md). Each release has the APK (phone and Google TV), a macOS dmg (Apple Silicon) and a Windows msi.

**macOS needs Apple Silicon** from the next release. [1.13.0](https://github.com/kslabs-apps/jaiplayer/releases/tag/v1.13.0) is the last version for Intel Macs.
See the suite-level [CI/CD guide](https://github.com/kumasumit/ks-suite#-cicd-semantic-versioning--automated-signing).

## License

MIT. See [LICENSE](LICENSE).
