# Findroid Enhanced

An experimental fork of [Findroid](https://github.com/jarnedemeulemeester/findroid), focused on download progress and offline access.

## Changes in this fork

- Downloaded and total size, percentage, smoothed speed, and estimated time remaining.
- A persistent queue for downloading a season one episode at a time.
- Live season progress, episode thumbnail progress bars, and distinct downloaded and watched icons.
- Season cancellation with confirmation: completed episodes remain saved and unfinished files are removed.
- Local download browsing and playback without fetching item details from the server.
- An optional Offline Mode prompt when the app initially launches with a saved login and cannot connect. Connection loss during an existing session keeps the existing behavior.

Debug builds use the separate **Findroid Test** app identity. The download engine remains Android DownloadManager; manual download pause/resume is not included. Folder selection, readable download filenames, download quality selection, and automatic playback recovery are not implemented.

## Install preview builds

Findroid Enhanced releases are experimental, unofficial builds of this fork, not upstream Findroid releases. New fork builds will be marked **Pre-release** on [GitHub Releases](https://github.com/tusx/findroid-enhanced/releases), with a separate fork-specific tag and APK asset. Upstream tags are retained for reference. **No fork APK release is published yet**; follow the release page for the first downloadable preview.

### Option 1: Obtainium (recommended for preview updates)

1. Install [Obtainium](https://github.com/ImranR98/Obtainium/releases).
2. Open **Add app** and enter `https://github.com/tusx/findroid-enhanced` as the app source URL.
3. Enable **Include pre-releases** in the GitHub source options.
4. Once a preview with an APK asset is available, add the app and install the APK matching your device. Obtainium can then check for newer previews.

### Option 2: Direct APK download

1. Open [Findroid Enhanced releases](https://github.com/tusx/findroid-enhanced/releases).
2. Select the newest fork-specific pre-release and expand **Assets**.
3. Download the appropriate `.apk` (not the source-code ZIP) and open it in Android's installer. Allow installation from that trusted source only if Android prompts you.
4. For updates, use a compatible APK signed with the same signing key. Do not uninstall an existing app without backing up its data.

The store links in the upstream section below install the original Findroid app, not this fork.

## Validation

Before the latest upstream merge, the phone Libre debug APK built successfully and 22 core unit tests passed. The newly synced branch still needs a fresh build and regression test before an APK preview is published. Live device checks cover progress, season queue completion, cancellation cleanup, local-player loading in the app's Offline Mode, and distinct status icons. Testing with both network connections disabled, startup connection failure, and queue recovery across restarts is still pending. This is an experimental build, not a stable release.

The upstream project documentation, credits, and licensing information follow. Store links below refer to the upstream app.

## Upstream Findroid

![Findroid banner](images/findroid-banner.png)

# Findroid
![GitHub release (with filter)](https://img.shields.io/github/v/release/jarnedemeulemeester/findroid?style=for-the-badge)
![GitHub repo stars](https://img.shields.io/github/stars/jarnedemeulemeester/findroid?style=for-the-badge)
![GitHub issues](https://img.shields.io/github/issues/jarnedemeulemeester/findroid?style=for-the-badge)
![GitHub pull requests](https://img.shields.io/github/issues-pr/jarnedemeulemeester/findroid?style=for-the-badge)
![GitHub all releases](https://img.shields.io/github/downloads/jarnedemeulemeester/findroid/total?style=for-the-badge)
![GitHub](https://img.shields.io/github/license/jarnedemeulemeester/findroid?style=for-the-badge)

Findroid is third-party Android application for Jellyfin that provides a native user interface to browse and play movies and series.

Findroid requires Jellyfin server version 12.0 or higher.

I am developing this application in my spare time.

**This project is in its early stages so expect bugs.**

[<img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="80">](https://play.google.com/store/apps/details?id=dev.jdtech.jellyfin)
[<img src="https://user-images.githubusercontent.com/32322857/219019331-027a6775-7362-44bb-a026-281f71e9b37b.png" alt="Available at Amazon Appstore" height="80">](https://www.amazon.com/gp/product/B0BTWC8DNZ)
[<img src="https://f-droid.org/badge/get-it-on.png" alt="Get it on F-Droid" height="80">](https://f-droid.org/packages/dev.jdtech.jellyfin)
[<img src="https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroid.png" alt="Get it on IzzyOnDroid" height="80">](https://apt.izzysoft.de/fdroid/index/apk/dev.jdtech.jellyfin)

## Screenshots
| Home                                | Library                             | Movie                           | Season                            | Episode                             |
|-------------------------------------|-------------------------------------|---------------------------------|-----------------------------------|-------------------------------------|
| ![Home](fastlane/metadata/android/en-US/images/phoneScreenshots/1_en-US.png) | ![Library](fastlane/metadata/android/en-US/images/phoneScreenshots/2_en-US.png) | ![Movie](fastlane/metadata/android/en-US/images/phoneScreenshots/3_en-US.png) | ![Season](fastlane/metadata/android/en-US/images/phoneScreenshots/4_en-US.png) | ![Episode](fastlane/metadata/android/en-US/images/phoneScreenshots/5_en-US.png) |

## Features
- Completely native interface
- Supported media items: movies, series, seasons, episodes 
  - Direct play only (server-side transcoding is planned)
- Offline playback / downloads
- ExoPlayer
  - Video codecs: H.263, H.264, H.265, VP8, VP9, AV1 
    - Support depends on Android device
  - Audio codecs: Vorbis, Opus, FLAC, ALAC, PCM, MP3, AAC, AC-3, E-AC-3, DTS, DTS-HD, TrueHD 
    - Support provided by ExoPlayer FFmpeg extension
  - Subtitle codecs: SRT, VTT, SSA/ASS, PGSSUB
    - SSA/ASS has limited styling support see [this issue](https://github.com/google/ExoPlayer/issues/8435)
- mpv
  - Container formats: mkv, mov, mp4, avi
  - Video codecs: H.264, H.265, H.266, VP8, VP9, AV1
  - Audio codecs: Opus, FLAC, MP3, AAC, AC-3, E-AC-3, TrueHD, DTS, DTS-HD
  - Subtitle codecs: SRT, VTT, SSA/ASS, DVDSUB
  - Optionally force software decoding when hardware decoding has issues.
- Picture-in-picture mode
- Media chapters
  - Timeline markers
  - Chapter navigation gestures
- Trickplay
- Media segments
  - Skip button
  - Auto skip

## Project scope
Findroid is deliberately simple and will stay that way: it plays movies and TV shows from an official Jellyfin server, and nothing else. See [docs/scope.md](docs/scope.md) for what will be added, what may be added and what will never be added.

## Translating
[JDTech Weblate](https://weblate.jdtech.dev) is a self-hosted instance of Weblate where you can translate this project and future projects of mine.

## Questions?
We have a [Discord server](https://discord.gg/tg5VvTFwTV) to discuss future development or ask general questions.

## License
This project is licensed under [GPLv3](LICENSE).

The logo is a combination of the Jellyfin logo and the Android robot.

The Android robot is reproduced or modified from work created and shared by Google and used according to terms described in the Creative Commons 3.0 Attribution License.

Android is a trademark of Google LLC.

Google Play and the Google Play logo are trademarks of Google LLC.
