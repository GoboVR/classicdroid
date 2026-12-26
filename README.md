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

- Latest APK: [classicdroid-release.apk v0.6.0](https://github.com/GoboVR/classicdroid/releases/download/v0.6.0/classicdroid-release.apk) (app 1.2.1, versionCode 4).
- SHA-256: `d75a156405e2e565325940fc52cfe1fda71d6f753277811bd5a21fae08c756e6`
- Over USB: `adb install -r classicdroid-release.apk`
- Allow "Install unknown apps" on first install. InstallerX and the normal Android installer both work.
- All builds are on the [GitHub releases page](https://github.com/GoboVR/classicdroid/releases).

## How downloading works

1. Pick a game. Every card shows its source name before you tap.
2. Tap **Download and install**. The app resolves the link and downloads into its own `downloads` folder.
3. It checks size, SHA-256, package name, version and ABIs. A wrong file stops before install.
4. It installs through Shizuku when Shizuku is on and permitted, otherwise through Android's normal installer.
5. Split bundles work. A 32-bit file is checked and saved, not installed, because the S25 Ultra cannot run 32-bit code.
6. **Import file** is only a fallback for Paper Toss v1 and the arm32-revive Rio output. A missing file shows "No download source yet".

## What is in the store

The catalog has **38 games: 34 downloadable and 4 unavailable**. Sources are APKMirror,
archive.org, GitHub releases and a few direct links (F-Droid, GitHub raw).

| Category | Games | What it has |
|---|---:|---|
| Community ports and open source | 12 | Open source games, community ARM64 ports, build guides |
| Pure Java classics | 4 | No native `.so` files; old Java games |
| Engine / native libraries | 22 | AndEngine, SDL, Unity and C++ games, plus original 32-bit APKs for arm32-revive |

Unavailable (4): OpenFlappyBird (source only), Robo Defense (paid package, no free link),
Angry Birds Classic 1.4.2 ARM64 (builder guide only) and Angry Birds Star Wars II rework v2.1
(private forum APK). The app also has three guides and Port/Original, genre and search filters.

## arm32-revive

[arm32-revive](https://github.com/ShredRum/arm32-revive) is a separate GPL-3.0 tool that runs
unmodified 32-bit APKs on 64-bit-only phones. ClassicDroid lists it under Tools and guides and
ships one built example, `arm32-revive-rio-2.6.13.apk`, on release `v0.3.0`. No arm32-revive
source is in this MIT repo.

| Game | Profiles |
|---|---|
| Angry Birds Classic | 8.0.3 |
| Angry Birds Rio | 2.6.13, 1.0.0 |
| Angry Birds Seasons | 6.6.2, 3.1.1 |
| Angry Birds Space HD | 2.2.14 |
| Angry Birds Star Wars HD | 1.5.13 |
| Angry Birds Star Wars II | 1.9.25 (Amazon), 2.1 |
| Angry Birds Stella | 1.1.5 |
| Doodle Jump SpongeBob SquarePants | 1.02 |

Eleven matching original 32-bit APKs are downloadable in the app. The Star Wars II 2.1 profile
needs a private forum APK and is unavailable. Each game needs its own matching original APK.

## Build it yourself

Needs JDK 17, Android SDK platform 36 and build-tools 36.x. Gradle comes from the wrapper.

```bash
./scripts/build-release.sh
```

The script creates a release key at `~/classicdroid-keys/` on first run (back it up), builds
the APK and copies it to `dist/classicdroid-release.apk`. Run it on the laptop, not on
`jarvis` (the server has little RAM). Without a release key, the build uses the debug key.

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
their owners. arm32-revive is GPL-3.0 and is not part of this repo.
