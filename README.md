# ClassicDroid

![License: MIT](https://img.shields.io/badge/license-MIT-green)
![Platform](https://img.shields.io/badge/platform-Android%2014--17%20(arm64--v8)-3DDC84?logo=android&logoColor=white)
![Language](https://img.shields.io/badge/language-Android%20%2F%20Kotlin-3DDC84?logo=android&logoColor=white)
![AI-assisted](https://img.shields.io/badge/AI--assisted-Codebuff-blue)
![Last commit](https://img.shields.io/github/last-commit/GoboVR/classicdroid)

> [!WARNING]
> **AI-assisted.** This project was written with an AI coding assistant and only lightly reviewed by a human. The app downloads and installs APKs and patches games, so a bug can install a wrong file, fail a hash check or change files in its app storage. Read the code and test it in a sandbox or on a spare phone first.

ClassicDroid is an Android app and small toolset for classic mobile games from 2009-2013
on 64-bit-only phones (arm64-v8a). It does not host game files; it links to public sources
and checks the exact file before install. Made for **Gobo's Samsung Galaxy S25 Ultra
(Android 17)**.

## Install the app

- Latest APK: [classicdroid-release.apk v0.10.1](https://github.com/GoboVR/classicdroid/releases/download/v0.10.1/classicdroid-release.apk) (app 1.6.1, versionCode 10).
- SHA-256: `05579c9b66fae74c5849f8dcf98e2c5afabbb85811fa5784cefb8cfce708bfc0`
- Over USB: `adb install -r classicdroid-release.apk`
- Allow "Install unknown apps" on first install. InstallerX and the normal Android installer both work.
- All builds are on the [GitHub releases page](https://github.com/GoboVR/classicdroid/releases).

## How downloading works

1. Pick a game. Every card shows its source name before you tap.
2. Tap **Download and install**. The app resolves the link and downloads into its own `downloads` folder.
3. It checks size, SHA-256, package name, version and ABIs. A wrong file stops before install.
4. It installs through Shizuku when Shizuku is on and permitted, otherwise through Android's normal installer.
5. Split bundles work. Archive.org zip downloads can name a member APK (used for Minecraft Pocket Edition); the app extracts the member before the hash check. A 32-bit file is checked and saved, not installed, because the S25 Ultra cannot run 32-bit code.
6. **Import file** is only a fallback for Paper Toss v1 and the arm32-revive Rio output.
7. Installed games are found by package name, including arm32-revive builds and per-version package overrides. An installed game's card button changes to **Open**. Tap the card for **Reinstall** and **Uninstall**.

## In-app updates and installed games

- **App updates:** On launch, and when you tap the catalog refresh button in the top bar, ClassicDroid reads the latest `GoboVR/classicdroid` GitHub release. A release includes an `update.json` asset and `classicdroid-release.apk`. If `version_code` in `update.json` is higher than the installed app's versionCode, a single **Update** card shows the new version (for example `ClassicDroid 1.6.1 is available`) with one **Update** button. It does not open a dialog or repeat prompts. Tapping **Update** downloads the APK, checks its size, SHA-256, package name and versionCode, then hands it to Shizuku or the normal Android installer. A failed check stops before install.
- **Installed state:** The app scans package names from the current catalog, including every version's package override. It re-scans after launch, after install or uninstall events, and when you return to the app. The card's only main button is **Download and install** when the game is not installed and **Open** when it is installed. **Open** launches the installed package's launcher screen.
- **Uninstall:** On an installed game's details page. If Shizuku is on, running and permitted, the app asks you to confirm once, then removes the whole app package (all splits, plus its saved data). Otherwise it opens Android's normal uninstall dialog. Revive builds use their normal package names, so they uninstall the same way.
- **Reinstall:** On an installed game's details page. It downloads the catalog file for that installed package again, checks size, SHA-256, package, version and ABIs, and installs it over the existing copy. For an arm32-revive build whose signing key matches, this replaces it in place. If the installed copy has a different signing key (for example a publisher-signed original), Android rejects the install and the app shows the error. The card's main button stays **Open**; Reinstall and Uninstall are only behind a tap on the card.

## What is in the store

The catalog has **35 games, all downloadable**. Sources are APKMirror, archive.org,
GitHub releases and a few direct links (F-Droid, GitHub raw).

| Category | Games | What it has |
|---|---:|---|
| Community ports and open source | 9 | Open source games and community ARM64 ports |
| Pure Java classics | 2 | No native `.so` files; old Java games |
| Engine / native libraries | 24 | Arm64 classics from APKMirror and archive.org, including 11 arm32-revive APKs |

Every game card has a working **Download and install** button and shows its source and version.
The app also has a **Tools & guides** tab with three guides (including the **Install guide**), plus search, category and Port/Original filters, and a light/dark theme. Release `v0.10.1` (app 1.6.1) adds in-app updates, installed-game detection with **Open**, and **Reinstall** / **Uninstall** in card details. Release `v0.9.1` added the Install guide and fixed Shizuku staging for single-APK games such as Minecraft Pocket Edition. The game list has no new cards or buttons.

## New arm64 classics (v0.9.0)

Release `v0.9.0` adds **12 arm64 classic games**. All 12 files were downloaded and checked on
2026-12-26 (size, SHA-256, package, version, ABIs, min/target SDK). They have not been installed
on the S25 Ultra yet.

| Game | Version | Source | File |
|---|---|---|---|
| Subway Surfers | 1.112.0 | APKMirror | Single arm64-v8a APK (`targetSdk 28`); the 2012-2013 builds are 32-bit only |
| Temple Run | 1.43.0 | APKMirror | Bundle with base + arm64-v8a split (`targetSdk 36`) |
| Temple Run 2 | 1.137.0 | APKMirror | Bundle with base + arm64-v8a split (`targetSdk 36`) |
| Jetpack Joyride | 1.75.1 | archive.org | Single APK with arm64-v8a libs (`targetSdk 31`) |
| Fruit Ninja Classic | 3.0.1 | archive.org | Single APK with arm64-v8a libs (`targetSdk 32`) |
| Cut the Rope | 3.62.0 | APKMirror | Single arm64-v8a APK (`targetSdk 33`) |
| Bad Piggies | 2.4.3442 | APKMirror | Unity bundle with base + arm64-v8a + UnityDataAssetPack (`targetSdk 34`) |
| Hill Climb Racing | 1.48.1 | archive.org | Single APK with arm64-v8a libs (`targetSdk 29`) |
| Where's My Water? | 1.18.9 | archive.org | Single APK with arm64-v8a libs (`targetSdk 33`, paid original) |
| Plants vs. Zombies Free | 3.8.0 | archive.org | Bundle with base + arm64-v8a split (`targetSdk 34`) |
| Sonic the Hedgehog (Classic) | 3.12.2 | archive.org | Single APK with arm64-v8a libs (`targetSdk 33`) |
| Minecraft Pocket Edition | 1.14.60.5 | archive.org | Arm64-only APK inside a zip; the app extracts the member (`targetSdk 28`) |

Doodle Jump (`3.11.40`, arm64, APKMirror) and Paper Toss v1 (pure Java, GitHub release)
were already in the catalog with one-tap downloads, so they did not get new cards.

Temple Run Brave was **not added**: the only file found (archive.org, 1.6.0) has
`armeabi-v7a` + `x86` libs only and `targetSdk 21`, with no arm64 build and no arm32-revive
profile. Subway Surfers' 2012-2013 versions are also 32-bit only, so its card uses the arm64
1.112.0 build. Minecraft PE's older 1.2.13.60 build in the same archive is 32-bit only; the
1.14.60.5 arm64 build is the oldest arm64 one there. Where's My Water?'s Free 1.11.1 APKMirror
build is 32-bit only, so the card uses the paid 1.18.9 arm64 build from archive.org. APKMirror
blocked a few newer pages with Cloudflare or rate limits during checks, so verified archive.org
files were used for Jetpack Joyride, Fruit Ninja, Hill Climb Racing and Sonic instead.

## arm32-revive

[arm32-revive](https://github.com/ShredRum/arm32-revive) is a separate GPL-3.0 tool that runs
unmodified 32-bit APKs on 64-bit-only phones. ClassicDroid lists it under Tools and guides. No
arm32-revive source is in this MIT repo.

Release `v0.8.0` has **11 signed revive APKs** built on the laptop from the matching original
32-bit APKs. Each game card now points at its revive APK, so one tap downloads a file the phone
can install. The plain 32-bit original downloads are hidden. Release `v0.9.0` has the app APK
(1.5.0) with the 12 new arm64 game cards; the 11 revive APKs stay on `v0.8.0`.

| Game | Revive APK asset |
|---|---|
| Angry Birds Classic 8.0.3 | `angry-birds-classic-8.0.3-revive.apk` |
| Angry Birds Rio 2.6.13 | `angry-birds-rio-2.6.13-revive.apk` |
| Angry Birds Rio 1.0.0 | `angry-birds-rio-1.0.0-revive.apk` |
| Angry Birds Seasons 6.6.2 | `angry-birds-seasons-6.6.2-revive.apk` |
| Angry Birds Seasons 3.1.1 | `angry-birds-seasons-3.1.1-revive.apk` |
| Angry Birds Space HD 2.2.14 | `angry-birds-space-hd-2.2.14-revive.apk` |
| Angry Birds Star Wars HD 1.5.13 | `angry-birds-star-wars-hd-1.5.13-revive.apk` |
| Angry Birds Star Wars II 1.9.25 | `angry-birds-star-wars-ii-1.9.25-revive.apk` |
| Angry Birds Star Wars II 1.9.25 Amazon | `angry-birds-star-wars-ii-amz-1.9.25-revive.apk` |
| Angry Birds Stella 1.1.5 | `angry-birds-stella-1.1.5-revive.apk` |
| Doodle Jump SpongeBob 1.02 | `doodle-jump-spongebob-1.02-revive.apk` |

All 11 revive APKs use test key `CN=ab-port` (SHA-256
`6c99229951e6252c620b9d174a66514f637bdeaa104a1fb5410d4b8fe61818f3`). Uninstall any
publisher-signed original or older `v0.3.0` Rio test APK first. Rio 1.0.0 and Seasons 3.1.1
install under their own package names, next to the newer builds. The non-Amazon Star Wars II
1.9.25 build stops at the menu with "Asset downloading failed" because its content servers are
dead; use the Amazon build.

The other 11 32-bit-only catalog entries (older Rovio builds, Cut the Rope, Fruit Ninja,
Jetpack Joyride, Paper Toss 2.1.1, Flappy Bird 1.3 and both Bad Piggies entries) were removed:
they have no profile in arm32-revive and cannot be built cheaply from the existing host
bridge set (most need missing Java-to-native exports; both Bad Piggies entries use a different
Unity runtime layout). None were tested on the phone yet. Several of these titles now have
separate arm64 entries from v0.9.0 (Cut the Rope, Fruit Ninja Classic, Jetpack Joyride, Bad
Piggies); the old 32-bit entries were not re-added.

## Build it yourself

Needs JDK 17, Android SDK platform 36 and build-tools 36.x. Gradle comes from the wrapper.

```bash
./scripts/build-release.sh
```

The script creates a release key at `~/classicdroid-keys/` on first run (back it up), builds
the APK and copies it to `dist/classicdroid-release.apk`. Run it on the laptop, not on
`jarvis` (the server has little RAM). Without a release key, the build uses the debug key.

Each GitHub release should include an `update.json` asset next to `classicdroid-release.apk` so
installed apps can self-update:

```json
{
  "package": "org.gobovr.classicdroid",
  "version_name": "1.6.1",
  "version_code": 10,
  "release_tag": "v0.10.1",
  "apk": "classicdroid-release.apk",
  "sha256": "<64 lowercase hex>",
  "size": 0
}
```

Use the built APK's real SHA-256 and byte size. Releases without `update.json` are skipped by the
updater. The updater also checks GitHub's asset `digest` when GitHub returns one.

Useful commands:

```bash
python3 tools/classicdroid.py lint
python3 tools/classicdroid.py verify --dir ~/games
python3 tools/classicdroid.py patch --id replica-island --input replica.apk -o replica-patched.apk
python3 tools/fetch_sources.py --only paper-toss --check
```

App code is in `app/`, the catalog is `catalog.json`, and the tools are in `tools/`.
Catalog fields: [docs/CATALOG-SCHEMA.md](docs/CATALOG-SCHEMA.md). Patching details:
[docs/PATCHING.md](docs/PATCHING.md).

## License

ClassicDroid code is MIT: see [LICENSE](LICENSE). Game files are not included and belong to
their owners. Revive APKs on GitHub releases are built from the original games for personal
use. arm32-revive is GPL-3.0 and its source is not part of this repo.
