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

## Updates and release notes

[Findroid upstream sync](https://github.com/tusx/findroid-enhanced/actions/workflows/upstream.yml) checks the original Findroid main branch daily. **Run workflow** on main with Preview checked to inspect without writing. The reviewed workflow handles app sources and resources only. It preserves Enhanced history and stops for conflicts, tests, build changes, workflows, manifests and unusual paths. Review those updates manually.

Eligible updates get a separate branch. Build runs formatting, core tests and debug assembly without signing or write access. A successful test triggers another check of the branch, merge tree, upstream and current protected main. Only then can the bot open a PR and request a normal merge of that exact commit. Any pending review or missing check requires human attention. There is no automatic APK publication.

- To stop a running sync, cancel its run and any dispatched Build. To pause future imports, use **… → Disable workflow** on Findroid upstream sync. Use **Enable workflow** to resume. You can also set the Actions variable `FINDROID_AUTO_SYNC` to `false` to retain manual previews. Restore `true` to resume.
- For permanent removal, delete `.github/workflows/upstream.yml` through a reviewed PR. The independent Build and release workflows stay available.
- To recover from a regression, pause sync first. Open the merged sync PR, use **Revert**, test the new PR and merge after review. Keep the last working signed APK and user data. A revert preserves Git ancestry, so review the corrective changes before reintroducing reverted code. If a candidate was blocked, inspect the branch and PR before manually retrying. New main or upstream commits create a fresh candidate.
- Keep strict **Assemble** checks from GitHub Actions, code owner reviews, stale review dismissal and repository auto-merge on. The active main ruleset is checked at runtime. GitHub groups permission to create and approve PRs in one setting. The sync workflow creates PRs and never approves them.

### Prepare an editable release

1. After the main Build passes and device checks are complete, run [Draft Findroid Enhanced release](https://github.com/tusx/findroid-enhanced/actions/workflows/release-draft.yml) on main as the owner. Enter the version without a prefix, a summary, test results and any limitations. Start at 1.0.0. A custom release advances the first number, an upstream update the second, and a fix the last. Reset the numbers to the right.
2. Open [Releases](https://github.com/tusx/findroid-enhanced/releases) and edit the draft. It lists up to 40 recent first-parent changes with a full comparison since the last published Enhanced version. The first release starts from the fork point. Edit [the template](.github/release-template.md) to change all future drafts. For a fully manual release use **Generate release notes** with [these categories](.github/release.yml).
3. Check the commit, attach the separately verified and signed APKs and their SHA-256 checksums, and review upgrade and recovery instructions. Keep previews marked as pre-releases. Publish only after device tests. Enhanced tags start with `enhanced-v` to avoid triggering the upstream Play Store workflow. Editing a draft does not sign or upload apps.

### Show a stable version as Latest

A sync merges eligible source and dispatches a main build. It never publishes debug APKs. Tags copied from upstream, drafts and pre-releases remain separate. [Findroid Enhanced Latest](https://github.com/tusx/findroid-enhanced/actions/workflows/latest.yml) selects the highest full `enhanced-vX.Y.Z` release on publication and checks again daily for automation that did not emit a release event. Run it on main with blank inputs to reconcile immediately. Disable this workflow before intentionally pointing Latest to an older release.

To publish a tested stable draft from the workflow, first verify the signing identity and device behavior yourself. Attach only the signed release APKs and a file named `SHA256SUMS` generated with `sha256sum *.apk > SHA256SUMS`. Run `sha256sum SHA256SUMS` locally. In **Findroid Enhanced Latest** on main, enter the reviewed version and the resulting 64-character checksum. This publishes the named draft as a full release and verifies GitHub Latest. The workflow compares GitHub's asset digests against the approved manifest. It never requests your signing key or signs APKs.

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
