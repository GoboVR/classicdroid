# ClassicDroid

![License: MIT](https://img.shields.io/badge/license-MIT-green)
![Platform](https://img.shields.io/badge/platform-Android%2014--17%20(arm64--v8)-3DDC84?logo=android&logoColor=white)
![Language](https://img.shields.io/badge/language-Android%20%2F%20Kotlin-3DDC84?logo=android&logoColor=white)
![AI-assisted](https://img.shields.io/badge/AI--assisted-Codebuff-blue)
![Last commit](https://img.shields.io/github/last-commit/GoboVR/classicdroid)

> [!WARNING]
> **AI-assisted.** This project was written with an AI coding assistant and only lightly reviewed by a human. The app downloads and installs APKs and patches games, so a bug can install a wrong file, fail a hash check or change files in its app storage. Read the code and test it in a sandbox or on a spare phone first.

An MIT-licensed Android app and packaging toolset for classic ~2009-2013 Android games on
modern 64-bit-only phones, made for the **Samsung Galaxy S25 Ultra** (Android 15, arm64-v8a
only, no 32-bit armeabi-v7a).

- **Catalog:** one `catalog.json` with three preservation categories, game genres, real entries
  and honest `unavailable` marks where no working source was found.
- **Client:** Kotlin + Jetpack Compose app with a light and dark theme (follows Android, or
  pick System/Light/Dark in Settings), category sections and a genre filter. Tap **Download
  and install** once: it resolves the real file URL at runtime (direct URL, APKMirror variant
  page -> download page -> file, archive.org), downloads into an
  app-owned `filesDir/downloads/<game-id>/` folder with progress and error messages, checks
  size, SHA-256, real APK manifest, package, versionCode/versionName and ABIs, then hands the
  file to **Shizuku** when enabled and permitted or to Android's `PackageInstaller` session.
  Single APKs and split bundles (`.apkm`/`.xapk`) are supported. 32-bit-only originals for
  `arm32-revive` are verified and saved in the downloads folder (with a Share button in
  Settings) because the S25 Ultra cannot install them directly. Local builds hosted on the
  project's GitHub release download like normal entries; **Import file** (SAF picker) stays
  as a fallback and is checked the same way before install. Every
  entry has a **Port** or **Original** badge and the list has a Ports / Originals filter.
  Each card and version shows its source name (**APKMirror**, **archive.org**, **GitHub release**,
  **F-Droid**, or **Import file** for a file you supply) before you tap. Non-game tools and
  guides (for example `arm32-revive`) are shown in a separate section.
- **Toolset:** Python 3 CLI (`tools/classicdroid.py`) that inspects APKs, adds entries, checks
  hashes and ABIs, and patches APKs (targetSdk, exported, max_aspect, strip 32-bit `.so`,
  dex patches from the Echo Show launcher) and signs them with apksigner v2+v3. A separate
  resolver (`tools/fetch_sources.py`) finds each version's file, hashes it and writes the
  verified facts back into the catalog.
- **No ads, no paid features, no tracking, no proprietary dependencies.**

The catalog does not host game files. It links to the owner's release page or archive
(GitHub, F-Droid, APKMirror, archive.org) and stores the SHA-256 of the exact file. Each
version keeps either a direct `url` or a list of `sources` that the app resolves at install
time (APKMirror variant page or archive.org URL). The app shows the source name on every
card and version before you tap.

## Repository layout

```
catalog.json                 Catalog index (also copied to app/src/main/assets/catalog.json)
tools/classicdroid.py        CLI: inspect, hash, splits, lint, verify, add, patch
tools/fetch_sources.py       Resolver: APKMirror API + page, archive.org; verifies and updates the catalog
tools/apkpatch.py            APK/bundle patcher library (binary manifest, .so strip, dex, signing)
tools/recipes.json           Patch recipes (echo-show-launcher recipes + modernize + arm64-lib-swap)
app/                         Android app (Kotlin, Jetpack Compose)
scripts/build-release.sh     Signed release build for Debian 13 / the laptop
docs/CATALOG-SCHEMA.md       Catalog fields
docs/PATCHING.md             How the patch pipeline works and its limits
LICENSE                      MIT
```

## Catalog categories and entries

The catalog has 42 game entries. 34 are `available`, each with a real download source
verified by downloading the file and reading its SHA-256, size, ABIs and manifest. On
2026-12-26 sources were reworked and verified: Paper Toss 2.1.1 and
Flappy Bird 1.3 keep APKMirror; Angry Birds Classic 8.0.3 (APKMirror) and Space HD 2.2.14
(archive.org) were switched to new verified files; Rio 2.6.13, Seasons 6.6.2 and Star Wars II
1.9.25 were switched to archive.org files with the same SHA-256 as before. **Paper Toss v1**
still downloads from the project's GitHub release asset. Eight entries are `unavailable` (no
public download): **OpenFlappyBird** (source only), **Robo Defense** (paid package, no free
source; the free edition has its own entry), **Angry Birds Classic 1.4.2 ARM64** (Windows
builder only), **Angry Birds Star Wars II rework v2.1** (private forum APK; no public source
found on 2026-12-26), **Abduction! 1.52**, **Robo Defense FREE 2.6.3**, **99 Bricks Wizard
Academy 2.5.0** and **Minecraft: Story Mode 1.37** (no public source without a browser check
or login; keep verified file facts and offer **Import file** so Gobo can supply his own
copy). The catalog also has one non-game tool entry for **arm32-revive** (its built Rio
2.6.13 output APK downloads from the GitHub release, with Import file as fallback) and three
guides (WhiteMsf Windows builder, Rapetec Rio status, arm32-revive build steps).

| Cat | Meaning | Entries |
|---|---|---|
| 1 | Community ports and open source | Shattered Pixel Dungeon 4.0.4 (LibGDX, arm64), OpenTyrian Android 0.3.0 (SDL2, arm64), Andor's Trail 0.8.19 (pure Java), Replica Island 1.4 (pure Java, needs patch), **Flappy Bird (Android 15 arm64 port) 1.4-android15** from silentone12725 (MIT, arm64-v8a, confirmed by Gobo on the S25 Ultra), OpenFlappyBird (unavailable: source only), **Angry Birds Seasons ARM64** (4.1.1 and 6.6.2 ready APKs), **Angry Birds Star Wars ARM64** (SD and HD ready APKs), **Angry Birds Star Wars II ARM64** (1.9.25 ready APK), **Angry Birds Classic 1.4.2 ARM64** (builder only: no ready APK), **Angry Birds Rio 2.6.13 ARM64** (author's community repo build; not an official Rovio release), **Bad Piggies 2.3.6** (2020 community Unity rebuild; released APK is 32-bit only) |
| 2 | Pure Java / Dalvik classics (zero `.so`) | Doodle Jump 3.11.40 (modern rebuild, arm64-v8a + 32-bit), Paper Toss 2.1.1 (armeabi-v7a only), Paper Toss v1 reverse-engineered rebuild (locally built debug APK hosted as a GitHub release asset; Import file fallback), Abduction! 1.52 (unavailable: needs file via Import file; needs patch: no targetSdk), Robo Defense (unavailable: paid package), Robo Defense FREE 2.6.3 (unavailable: needs file via Import file; pure Java, targetSdk 37) |
| 3 | Engine / native libraries | Flappy Bird 1.3 (AndEngine, 32-bit), Angry Birds 4.2.0, Rio 1.8.0, Seasons 3.2.0, Space 1.3.2, Bad Piggies 1.6.0, Cut the Rope 2.2.1, Fruit Ninja 1.9.5 (free build), Jetpack Joyride 1.3.5 (all 32-bit only = cannot run on the S25 Ultra; no ARM64 port found for Cut the Rope, Fruit Ninja or Jetpack Joyride as of 2026-12-25), Talking Ben the Dog 5.0.4.896 (bundle) and 4.2.0.24 (single APK), both arm64-v8a + armeabi-v7a, plus 13 original 32-bit entries for arm32-revive (11 downloadable and 2 needing a file via Import file; see below) |

Every entry has `genres` (Action, Arcade, Casual, Platformer, Puzzle, RPG, Shooter,
Simulation, Strategy, Tower Defense) shown as a filter in the app, plus the preservation
`category` shown as sections. Each entry also has `port: true/false`: the app shows a **Port**
or **Original** badge and a Ports / Originals filter. Community ports that are ready have
`compatibility.status = runs`; ports that need a build have `needs_build` and are marked
`unavailable` (no ready APK). The original 32-bit entries stay as history with notes that
point to the new port entry. The catalog schema is in `docs/CATALOG-SCHEMA.md`.

### ARM64 ports from GitHub (verified 2026-12-25)

| Entry | Files verified | License | S25 Ultra |
|---|---|---|---|
| Angry Birds Seasons ARM64 | ABSeasons_v4.1.1-arm64.apk (4.1.1, vc 4111, package `...seasons.port411`, sha256 `2660703c...`, 44,583,749 b) and ABSeasons_v6.6.2-original-arm64.apk (6.6.2, vc 6620, package `...seasons.port`, sha256 `e9a12ce6...`, 98,601,738 b); both arm64-v8a only, minSdk 26, targetSdk 28 | No license file; PROVENANCE_EN.md says no blanket license is granted | runs |
| Angry Birds Star Wars ARM64 | SD `AngryBirdsStarWars-arm64.apk` (1.5.13, vc 151300, `com.rovio.angrybirdsstarwars.ads.iap`, sha256 `794c57e6...`, 43,209,382 b) and HD `AngryBirdsStarWarsHD-arm64.apk` (1.5.13, vc 151300, `com.rovio.angrybirdsstarwarshd.premium.iap`, sha256 `f2f579b5...`, 46,439,455 b); both arm64-v8a only, minSdk 16, targetSdk 26 | No license file; README says do not distribute generated APKs | runs |
| Angry Birds Star Wars II ARM64 | `AngryBirdsStarWarsII-arm64.apk` (1.9.25, vc 192500, `com.rovio.angrybirdsstarwarsii.ads`, sha256 `83788032...`, 66,456,381 b), arm64-v8a only, minSdk 16, targetSdk 26 | No license file; README says do not distribute generated APKs | runs |
| Angry Birds Classic 1.4.2 ARM64 | No ready APK: Windows builder preview zip sha256 `2bceadd1...348a` matches its `.sha256` file; needs your original 1.4.2 (142) APK, 64-bit Windows, Java 17+, SDK Platform 35 and Build Tools 35.0.0 | MIT (scoped; game assets excluded) | needs build |
| Angry Birds Rio 2.6.13 ARM64 | `AngryBirdsRio-arm64.apk` in the Rapetec repo root (commit `c40d745`): 2.6.13, vc 2676, `com.rovio.angrybirdsrio`, sha256 `2b0dab4a...cb1`, 44,929,560 b, minSdk 29, targetSdk 29, arm64-v8a only. Community repo build, not an official Rovio release; no source code in the repo | No license file; README says personal use | runs (community repo build) |
| Paper Toss v1 reverse-engineered rebuild | Built locally from source on 2026-12-25 and published on GitHub release v0.3.0 (debug APK: `com.iscle.papertoss`, version 1.0, vc 1, minSdk 16, targetSdk 36, pure Java, sha256 `3b66ffea...4b22`, 11,928,262 b) | No license file; original assets belong to their owners | downloads from GitHub; Import file fallback |
| Bad Piggies 2.3.6 (2020) | `Bad-Piggies-2.3.6-Android.apk` (2.3.6, vc 1, `com.rovio.BadPiggies`, sha256 `9bb22087...`, 54,563,163 b, minSdk 16, targetSdk 26), **armeabi-v7a only** | MIT | will not run (32-bit release) |

**Follow-up build status (2026-12-25):**

- **Angry Birds Classic 1.4.2 ARM64:** not built by us. It needs a 64-bit Windows PC, Java 17+,
  Android SDK Platform 35 with Build Tools 35.0.0, and Gobo's own original 1.4.2 (142) APK
  (`sha256 2524167c...d5ed`). The app has a guide with the exact steps and the builder ZIP
  hash (`2bceadd1...348a`). The output package is `dev.angryarm64.stage24`.
- **Paper Toss v1 (iscle/PaperTossReveng):** the debug build succeeds on the laptop with
  JDK 17 and Android SDK 36 (Gradle 9.1.0, AGP 9.0.0). Result: `com.iscle.papertoss` 1.0
  (versionCode 1), minSdk 16, targetSdk 36, pure Java (no `.so`), 11,928,262 bytes, sha256
  `3b66ffea89cbbd3a4d287e54cb7a2df14946ec62ba34ff89dd21eb4656124b22`, signed with the Android
  debug key. It is published as the `paper-toss-v1-debug.apk` asset on GitHub release
  `v0.3.0`; the catalog points at that URL and keeps Import file as a fallback. The APK is
  not stored in the git repo; the source stayed in temp folders.
- **Angry Birds Rio 2.6.13 ARM64 (Rapetec):** the repo has no source code and no GitHub
  release. It only has `README.md` and `AngryBirdsRio-arm64.apk` in the repo root (commit
  `c40d745`). That APK is now listed as a **download** (raw URL from the author's repo) and is
  marked clearly as a **community repo build, not an official Rovio release**. Checked:
  `com.rovio.angrybirdsrio` 2.6.13, versionCode 2676, minSdk 29, targetSdk 29, arm64-v8a only,
  44,929,560 bytes, sha256 `2b0dab4a161b6f26e702f9c6cb79e374b8a08206ca1b2c6489cd5af126363cb1`.
  There is still no source to build; the guide says so and lists what Gobo would need for a
  source build (the author's code plus his own original Rio 2.6.13 APK).
- **arm32-revive (ShredRum/arm32-revive):** built on the laptop on 2026-12-25 with the repo's
  own steps: Android NDK r27c + build-tools 35.0.0 + apktool 3.0.3, dynarmic at
  `a4660158...` with all patches, Boost 1.84, and the original Rovio Rio 2.6.13 APK
  (sha256 `64638e32...beb1`; original signer and `libAngryBirdsRio.so` sha256 matched
  `games/rio/profile.toml`). `scripts/build-lib.sh` built `libabhost.so` (md5
  `cddac302...9260`), `scripts/prepare-tree.sh rio --force` passed, and `scripts/build-apk.sh
  rio` produced the port APK: `com.rovio.angrybirdsrio` 2.6.13 (versionCode 2676), minSdk 16,
  targetSdk 26, **arm64-v8a only**, 51,176,203 bytes, sha256
  `37ec2c7738bf9c83ce49d252ee7b45e02d2c4cecd7d45cbf8edef474e6c939a3`, signed with local key
  `CN=ab-port` (v1+v2+v3). Native checks: `fmt_test` printed `ALL OK`; the harness printed
  `init done: 54/55 clean, svc=0 halts=54`, matching the repo's `REVIEW.md` gate (54/55, halts
  54, LOUD 0). This output is published as the `arm32-revive-rio-2.6.13.apk` asset on
  GitHub release `v0.3.0`; the catalog tool output points at that URL and keeps Import file
  as a fallback. The GPL-3.0 source and build tree stayed in laptop temp folders outside
  this MIT repo and were cleaned; no GPL source is in the repo or release.

**Bad Piggies surprise:** the released 2.3.6 APK has only `armeabi-v7a` libraries, so it is not
an ARM64 build and cannot run on the S25 Ultra. The repo has a Unity project that can be
rebuilt, but no arm64 build was released or tested.

**arm32-revive** (`ShredRum/arm32-revive`, GPL-3.0, no releases) is listed in the catalog's
`tools` section, not as a game. It runs unmodified 32-bit APKs on 64-bit-only phones through a
Dynarmic translator. Supported profiles: Angry Birds Classic 8.0.3, Rio 2.6.13 and 1.0.0,
Seasons 6.6.2 and 3.1.1, Space HD 2.2.14, Star Wars HD 1.5.13, Star Wars II 1.9.25 (Amazon)
and 2.1, Stella 1.1.5, 99 Bricks Wizard Academy 2.5.0, Doodle Jump SpongeBob SquarePants 1.02
and Minecraft: Story Mode 1.37. Each game needs its own matching original APK. No code from
it is used in ClassicDroid; it was built and tested in temp folders only.

### Where the files come from

| Source | Entries | Notes |
|---|---|---|
| Direct URL | Shattered Pixel Dungeon, OpenTyrian, Andor's Trail, Replica Island (GitHub/F-Droid); Flappy Bird Android 15 port, Angry Birds Seasons ARM64, Angry Birds Star Wars ARM64, Angry Birds Star Wars II ARM64, Bad Piggies 2.3.6 (GitHub releases); Angry Birds Rio 2.6.13 ARM64 (community repo build, raw file in Rapetec's repo); Jetpack Joyride 1.3.5, Fruit Ninja 1.9.5 free (archive.org); arm32-revive originals Rio 2.6.13, Seasons 6.6.2, Space HD 2.2.14, Star Wars II 1.9.25, Rio 1.0.0, Star Wars II 1.9.25 Amazon and Doodle Jump SpongeBob 1.02 (archive.org) | App downloads the URL as is. The two 1.5.13 Star Wars versions and the two Seasons versions use the same version name with SD/HD or 4.1.1/6.6.2 labels. The Rio ARM64 entry is marked as a community repo build, not an official Rovio release. |
| APKMirror page | Angry Birds 4.2.0, Rio 1.8.0, Seasons 3.2.0, Space 1.3.2, Bad Piggies 1.6.0, Cut the Rope 2.2.1, Flappy Bird 1.3, Doodle Jump 3.11.40, Paper Toss 2.1.1, Talking Ben 5.0.4.896 and 4.2.0.24; original 32-bit Classic 8.0.3, Seasons 3.1.1, Star Wars HD 1.5.13 and Stella 1.1.5 | App follows the variant page's download button to the download page, then reads the final `download.php`/`download-link` URL and downloads it with a Referer. The catalog stores the exact variant page and verified SHA-256; no API key is shipped. |
| GitHub release assets | Paper Toss v1 (`paper-toss-v1-debug.apk`) and the arm32-revive built Rio output (`arm32-revive-rio-2.6.13.apk`) on `GoboVR/classicdroid` release `v0.3.0`; the ClassicDroid app APK itself is on release `v0.4.0` | Direct release URLs; the app checks SHA-256, package, version and ABIs like every other download. Import file stays as a fallback for both. The releases hold only built APKs, not GPL source. |
| Uptodown | none | Download pages now use a Cloudflare Turnstile browser check, so Uptodown cannot be used for one-tap downloads. The resolver keeps a small plain-HTML fallback in case a plain page works later. |
| Not used | APKCube, Aptoide, Uptodown downloads, store logins | APKCube and Uptodown put browser checks on downloads; Aptoide has no usable direct version for the missing packages; no account/login source was used. |

`tools/fetch_sources.py` does this work: it uses APKMirror's `app_exists` API (one POST per
group of packages, identifying as `ClassicDroid/1.0`, not as a browser), then the variant
page, the download page and the final file link; and plain archive.org URLs. The
helper-for-morphe repo (GPL-3.0) was read only to learn which public endpoints and
URL/header patterns exist; no code or keys were copied into this MIT repo.

### Original 32-bit APKs for arm32-revive (verified 2026-12-26)

These entries have `compatibility.status = needs_arm32_revive` and `port: false`. The app
downloads and checks the exact file, then saves it in the app downloads folder instead of
installing it on the S25 Ultra. Guest-library hashes match the arm32-revive profiles; where
the full APK differs from the profile copy, the catalog notes it.

| Entry | Package / versionCode | Source and SHA-256 | Guest library match |
|---|---|---|---|
| Angry Birds Classic 8.0.3 | `com.rovio.angrybirds` / 22680302 | APKMirror, 103,362,175 b, `0d533148...dd35b75d` | `libAngryBirdsClassic.so` `049fc373...a67df84` (profile full APK hash differs) |
| Angry Birds Rio 2.6.13 | `com.rovio.angrybirdsrio` / 2676 | archive.org, 49,823,743 b, `64638e32...ae2beb1` | same full APK hash and `libAngryBirdsRio.so` as profile `rio` |
| Angry Birds Rio 1.0.0 | `com.rovio.angrybirdsrio` / 100 | archive.org, 13,143,663 b, `5cdf424d...6cebc1` | `libangrybirds.so` `d157d88d...3fac97` (profile APK copy is 13,410,771 b) |
| Angry Birds Seasons 6.6.2 | `com.rovio.angrybirdsseasons` / 6620 | archive.org, 104,717,299 b, `4d02bef2...a148` | `libAngryBirdsSeasonsFull.so` `8183b73d...39baf` |
| Angry Birds Seasons 3.1.1 | `com.rovio.angrybirdsseasons` / 3101 | APKMirror, 35,160,734 b, `8e29db11...5d201` | `libAngryBirdsSeasons.so` `38a436c8...3937b` (Rovio-signed; profile copy is AOSP-test-keyed forum rebuild) |
| Angry Birds Space HD 2.2.14 | `com.rovio.angrybirdsspaceHD` / 221400 | archive.org, 48,468,484 b, `9790cd75...37d7cee7` | `libAngryBirdsSpace.so` `cc11a1e9...6b1ce` (profile full APK hash differs) |
| Angry Birds Star Wars HD 1.5.13 | `com.rovio.angrybirdsstarwarshd.premium.iap` / 151300 | APKMirror, 50,360,700 b, `17ec1467...3ce9` | `libAngryBirdsStarWars.so` `10c050d8...b5b2c` |
| Angry Birds Star Wars II 1.9.25 | `com.rovio.angrybirdsstarwarsii.ads` / 192500 | archive.org, 52,826,716 b, `1b48b016...83075` | `libAngryBirdsStarWarsII.so` `b7152ac9...737d` (profile `star-wars-ii`) |
| Angry Birds Star Wars II 1.9.25 Amazon | `com.rovio.angrybirdsstarwarsii.ads.amz` / 192500 | archive.org, 65,083,481 b, `4a0ab727...e879` | `libAngryBirdsStarWarsII.so` `4269b18c...17ad81` (profile `star-wars-ii-amz`) |
| Angry Birds Stella 1.1.5 | `com.rovio.angrybirdsstella` / 1152 | APKMirror, 52,408,504 b, `9c738401...8c260` | `libPurple.so` `03f567d1...5767` |
| 99 Bricks Wizard Academy 2.5.0 | `nl.weirdbeard.brickswizardacademy` / 18 | Import file only (needs file), 48,954,883 b, `7bb96a2b...19b0` | same full APK hash; `libmain.so` / `libmono.so` / `libunity.so` |
| Doodle Jump SpongeBob 1.02 | `com.mtvn.SpongeBobDoodleJump` / 25 | archive.org, 49,886,443 b, `142b4ede...441c` | `libmain.so` `df20f390...a8dfb` + `libmono.so` + `libunity.so` |
| Minecraft: Story Mode 1.37 | `com.telltalegames.minecraft100` / 10137 | Import file only (needs file), 800,147,921 b, `8872a42f...41651` | base APK (19,659,383 b, `023db60c...0dd8`) has matching `libmain.so` + `libSDL2/libfmod/libfmodstudio/libGameEngine`; XAPK also has OBB `main.10129` (777 MB) and `patch.10135` |

**Entries that need Gobo to supply a file (2026-12-26):** Abduction! 1.52, Robo Defense FREE
2.6.3, 99 Bricks Wizard Academy 2.5.0 and Minecraft: Story Mode 1.37 are marked `unavailable`
because no public direct source without a browser check or login was found. Their version
cards keep the verified SHA-256, size, package, version and ABI facts, and the app shows
**Import file** as the way in. Imported files are checked against those facts before saving.

**Angry Birds Star Wars II rework v2.1** is listed as `unavailable`: the arm32-revive profile
needs the private forum APK `AB_StarWars2_v2.1.apk` (package `angrybirds_starwars2v2.v1`,
versionCode 1811), which is not on APKMirror or archive.org. The archive.org `v2.0`
APK is 1.8.1 premium with a different package and guest library, and the `v2.1` 7z item is the
PC game. No verified full-APK SHA-256 is available, so Import file is not offered for it.

### Verifications that match the Echo Show catalog

The SHA-256 of Flappy Bird 1.3 (`a3e6958c...`), Angry Birds 4.2.0 (`84c1aef8...`), Rio 1.8.0
(`d8669c60...`), Seasons 3.2.0 (`16c2aad0...`), Space 1.3.2 (`c824a006...`), Bad Piggies
1.6.0 (`b42cdda7...`), Cut the Rope 2.2.1 (`b542fd20...`) and Jetpack Joyride 1.3.5
(`9294d016...`) were re-downloaded from APKMirror or archive.org and are identical to the
echo-show-launcher hashes.

Fruit Ninja 1.9.5 has a different story: the archive.org copy is the **free build**
(`com.halfbrick.fruitninjafree`, sha256 `271608da...`, versionCode 109005), not the paid
classic build from echo-show-launcher (`com.halfbrick.fruitninja`, sha256 `c3382c5d...`).
APKMirror's Halfbrick pages showed a Cloudflare challenge on 2026-12-25, so the paid build
could not be re-fetched and its old hash is not verified here.

### Talking Ben the Dog (`com.outfit7.talkingben`)

Both versions were downloaded from APKMirror and verified on 2026-12-25:

- **5.0.4.896** (versionCode 200500040): Android App Bundle of 9 files, **arm64-v8a +
  armeabi-v7a**, minSdk 24, targetSdk 36, 91,264,098 bytes. Gobo tested this with InstallerX
  on the S25 Ultra; it works as a split session.
- **4.2.0.24** (versionCode 410, Jan 2023): the single nodpi APK variant from APKMirror,
  **arm64-v8a + armeabi-v7a**, minSdk 21, targetSdk 31, 63,427,725 bytes. The better pick
  for a single APK. (APKMirror also shows a bundle variant for this version; the catalog
  points at the APK variant.)

## Build a signed release APK (Debian 13)

Needs JDK 17, Android SDK platform 36 and build-tools 36.x (`zipalign`, `apksigner`, `aapt2`),
Gradle 8.11.1 (the wrapper downloads it).

```bash
./scripts/build-release.sh
```

The script finds JDK 17 (`JAVA_HOME` or `~/.local/opt/jdk17`) and the SDK (`ANDROID_HOME`,
default `~/Android/Sdk`), writes `local.properties` if missing, creates a release keystore
once at `~/classicdroid-keys/release.keystore` (passwords in `keystore.properties`, chmod 600,
**back it up**), runs `./gradlew --no-daemon assembleRelease`, and copies the APK to
`dist/classicdroid-release.apk`. It prints the apksigner verification and the SHA-256.

On **jarvis**, run this on the laptop instead (little RAM here):

```bash
ssh laptop 'bash -c "cd ~/tmp/classicdroid-build/classicdroid && ./scripts/build-release.sh"'
scp laptop:~/tmp/classicdroid-build/classicdroid/dist/classicdroid-release.apk ./dist/
```

Manual build equivalent:

```bash
export JAVA_HOME=$HOME/.local/opt/jdk17 ANDROID_HOME=$HOME/Android/Sdk
export CLASSICDROID_KS=$HOME/classicdroid-keys/release.keystore
export CLASSICDROID_KS_PASS=... CLASSICDROID_KEY_ALIAS=classicdroid CLASSICDROID_KEY_PASS=...
./gradlew --no-daemon assembleRelease
```

Without `CLASSICDROID_KS`, the release build is signed with the debug key (sideloading only).

### Install on the S25 Ultra

```bash
adb install -r dist/classicdroid-release.apk
```

The app asks for "Install unknown apps" permission on first install. It works with InstallerX
and with the normal Android installer. Shizuku is optional: if Shizuku is installed, running
and permitted, the app uses `pm install-create/write/commit` through Shizuku; otherwise it
uses a normal `PackageInstaller` session.

## Catalog and patch tools

```bash
# Inspect a file: SHA-256, size, package, version, SDK levels, ABIs, splits
python3 tools/classicdroid.py inspect game.apk

# Check the catalog schema and list unverified entries
python3 tools/classicdroid.py lint

# Check local files against the catalog hashes, sizes and ABIs
python3 tools/classicdroid.py verify --dir ~/games

# List split APKs and OBB files in an .apkm / .xapk bundle
python3 tools/classicdroid.py splits talkingben.apkm

# Resolve catalog sources, download, verify SHA-256/ABIs/manifest and update catalog.json
python3 tools/fetch_sources.py                 # all games with sources or direct URLs
python3 tools/fetch_sources.py --only paper-toss --check   # only resolve links, no download
python3 tools/fetch_sources.py --only flappy-bird-1.3      # one game

# Add or update a version (computes SHA-256, size, ABIs, SDK levels; renames to .apk)
python3 tools/classicdroid.py add --apk mycopy.apk --id robo-defense --title "Robo Defense" \
  --category 2 --year 2009 --engine "Java" --recipe modernize --verified

# Patch and sign an APK using the catalog's recipe for that game
python3 tools/classicdroid.py patch --id replica-island --input replica.apk -o replica-patched.apk
python3 tools/classicdroid.py patch --id opentyrian --recipe arm64-lib-swap --input ot.apk -o ot-arm64.apk

# Use the release key instead of the debug key
CLASSICDROID_KS=~/classicdroid-keys/release.keystore CLASSICDROID_KS_PASS=... \
CLASSICDROID_KEY_ALIAS=classicdroid CLASSICDROID_KEY_PASS=... \
  python3 tools/classicdroid.py patch --id replica-island --input replica.apk -o out.apk
```

The patcher edits the compiled binary `AndroidManifest.xml` directly. **apktool is not needed**
and not bundled. It needs the Android SDK build-tools (`zipalign`, `apksigner`) and a JDK
(`apksigner` and `keytool` call `java`). It keeps `resources.arsc` compression as is, removes
old signatures, and signs with v1 + v2 + v3.

## How the app works

1. **Catalog:** loads the bundled `assets/catalog.json`, then tries the repo URL in Settings
   (default `https://raw.githubusercontent.com/GoboVR/classicdroid/main/catalog.json`). The
   last good copy is cached. Offline, it uses the bundled catalog.
2. **Download:** OkHttp (longer read timeout for large files), progress bar and byte status,
   file name sanitized (no path, only safe characters, always ends in `.apk`). Files go to
   the app-owned `filesDir/downloads/<game-id>/` folder. The app resolves the version's `url`
   or `sources` at runtime (APKMirror variant page -> download page -> final link, archive.org
   URL, Uptodown HTML fallback), tries the next source if one fails, and shows the collected
   reasons if all fail. A finished file must match the catalog size
   and SHA-256. Then the app checks that it is a real APK (`AndroidManifest.xml` readable by
   `PackageManager.getPackageArchiveInfo`), that package, versionCode and versionName match
   the catalog (with optional per-version `package` override), and that its ABIs match the
   catalog `abis`. Any mismatch stops with a clear message before the installer opens.
   Each card and version shows its source name before you tap. Entries marked `unavailable`
   with no version file show "No download source yet". Entries that only need a file show
   **Import file** and say "Import file only (needs file from you)".
3. **Bundle:** a zip with split APKs is recognized by content (`.apkm`, `.xapk`). For an
   arm64 bundle the base APK, arm64-v8a split and ABI-less splits are selected and other-ABI
   splits are skipped; a 32-bit-only bundle keeps all splits so the whole original is checked
   and saved. OBB files are reported and not installed. If the app has no supported 64-bit
   ABI for the file (all 32-bit originals), it shows a clear message and keeps the verified
   file in the downloads folder instead of opening the installer. Settings lists saved APKs
   with a **Share** button.
4. **Install:** each file is served through `FileProvider` (type
   `application/vnd.android.package-archive` for the base APK) into a `PackageInstaller`
   session (one session, all splits). Results come back to the app through a broadcast
   receiver. With Shizuku available, permitted and enabled in Settings, the app runs
   `pm install-create` / `install-write` / `install-commit` as the shell user instead.
   **Import file:** versions marked `local_build` or `import_fallback` and the arm32-revive
   built Rio output card show an **Import file** button that opens Android's document picker;
   the picked file is copied into the downloads folder and checked for SHA-256, size, package,
   versionCode/versionName and ABIs before it is saved or offered to the installer. Paper Toss
   v1 and the arm32-revive Rio output download one-tap from the GitHub release and show Import
   file as a fallback. Abduction!, Robo Defense FREE, 99 Bricks and Minecraft: Story Mode 1.37
   have no download source and show **Import file** as the only way in.
5. **Browse:** games are grouped in sections by preservation category (ports/open source,
   pure Java classic, engine/native) and can be filtered by genre chips. Search also matches
   genre names. Badges show category, genres, architecture (`arm64-v8a only`,
   `arm64 + 32-bit`, `Pure Java`, `32-bit only` or `not verified`), release year, engine,
   targetSdk, availability and compatibility status.
6. **Theme:** light and dark color schemes. The app follows the Android system setting by
   default; Settings has a Theme row to pick System, Light or Dark. The choice is saved.

## Status and what is not tested

- Current release: `https://github.com/GoboVR/classicdroid/releases/tag/v0.4.0` (2026-12-26).
  It adds the fresh app APK only: `classicdroid-release.apk`, 1,376,586 bytes, SHA-256
  `461159931e80cc14784d405bb6d36943b72628a10fafd07529ff9c3819cbbd09`, app version 1.1.0
  (versionCode 2), signed with the release key (`CN=ClassicDroid`), apksigner verifies v2
  and v3. Embedded `assets/catalog.json` is identical to `catalog.json` (42 games: 34
  available, 8 unavailable; 1 tool with built output; 3 guides).
- First public release on GitHub: `https://github.com/GoboVR/classicdroid` and
  `https://github.com/GoboVR/classicdroid/releases/tag/v0.3.0`. The `v0.3.0` release has
  three built APK assets only:
  - `classicdroid-release.apk`: 1,376,548 bytes, SHA-256
    `37607c3578fb96291105b29093d01cc884886cdd028545cb4e877604e23fe268`, signed with the
    release key (`CN=ClassicDroid`), apksigner verifies v2 and v3. Built on the laptop on
    2026-12-26; embedded `assets/catalog.json` is identical to `catalog.json` (42 games:
    38 available, 4 unavailable; 1 tool with built output; 3 guides).
  - `paper-toss-v1-debug.apk`: 11,928,262 bytes, SHA-256
    `3b66ffea89cbbd3a4d287e54cb7a2df14946ec62ba34ff89dd21eb4656124b22`.
  - `arm32-revive-rio-2.6.13.apk`: 51,176,203 bytes, SHA-256
    `37ec2c7738bf9c83ce49d252ee7b45e02d2c4cecd7d45cbf8edef474e6c939a3`.
  GPL source is not in the repo or the release; only built files are attached.
- In-app downloading (2026-12-26, v0.4.0): reworked sources so only APKMirror, archive.org,
  direct links and GitHub release assets remain. `Downloader.kt` saves to `filesDir/downloads`, resolves APKMirror and
  archive.org sources, checks size/SHA-256 and the APK manifest
  package/versionCode/versionName/ABIs before install, and keeps 32-bit-only files in
  downloads with a long message. `MainActivity.kt` shows the source name on every game card,
  version card and tool card (APKMirror, archive.org, GitHub release, F-Droid, or Import
  file), uses **Import file** as the only button for versions with no download source, keeps
  Import file as a fallback for Paper Toss v1 and the arm32-revive Rio output, and adds a
  Download and install button on the arm32-revive tool card for its GitHub release asset.
  `file_paths.xml` exposes `downloads/` to FileProvider.
- Verified on jarvis on 2026-12-26 by downloading and inspecting every replacement file:
  archive.org Rio 2.6.13, Seasons 6.6.2 and Star Wars II 1.9.25 have the same SHA-256 and
  size as the previous verified copies; APKMirror Classic 8.0.3 (103,362,175 b, SHA-256
  `0d533148...dd35b75d`) and archive.org/APKMirror Space HD 2.2.14 (48,468,484 b, SHA-256
  `9790cd75...37d7cee7`) match package, versionCode, version name, ABIs and arm32-revive
  guest libraries. Source resolution was checked for Paper Toss 2.1.1, Flappy Bird 1.3,
  Classic 8.0.3 and all four archive.org originals. The Kotlin copies compile in the release
  build but were not executed on a phone.
- Follow-up builds on 2026-12-25: Paper Toss v1 debug APK built on the laptop (pure Java,
  verified hash in the catalog, now the GitHub release asset `paper-toss-v1-debug.apk`);
  the WhiteMsf Windows builder guide, the Rapetec Rio repo-status guide and the arm32-revive
  build guide were added. arm32-revive built on the laptop: the Rio 2.6.13 port APK is
  `dist/arm32-revive-rio-2.6.13.apk` (sha256 `37ec2c77...39a3`, 51,176,203 bytes, now the
  GitHub release asset `arm32-revive-rio-2.6.13.apk`) and its facts are shown on the tool
  card.
- The app was **not** run on the S25 Ultra. In this build: check that each game card and
  version card shows its source name before you tap; that **Download and install** works from
  APKMirror for Paper Toss 2.1.1, Flappy Bird 1.3 and Angry Birds Classic 8.0.3 and from
  archive.org for the four archive.org originals (Rio 2.6.13, Seasons 6.6.2, Space HD 2.2.14,
  Star Wars II 1.9.25); that Abduction!, Robo Defense FREE, 99 Bricks and Minecraft: Story
  Mode 1.37 show **Import file** as the only way in and reject a wrong file; that **Download
  and install** works from the GitHub release for Paper Toss v1 and the arm32-revive Rio tool
  card; that **Import file** still works as a fallback for both; that **Download and install** shows
  progress and opens the installer (or Shizuku) for an arm64 entry (for example Rapetec Rio
  or Angry Birds Seasons ARM64); that a 32-bit original (for example Angry Birds Classic
  8.0.3) downloads, verifies and reports it was saved instead of installed; that Settings
  shows the saved file with Share; and that a wrong file is rejected with a
  package/version/ABI/SHA-256 message. Download-source resolution, bundle split selection,
  PackageInstaller, Shizuku, InstallerX, the dark theme, the genre filter, the Port/Original
  badge and filter and the "Tools and guides" section also still need a check on the phone.
- The GitHub-port entries were checked on 2026-12-25: ready APKs from Angry Birds Seasons,
  Star Wars, Star Wars II, Bad Piggies and Rapetec Rio were downloaded and read (package,
  version, ABIs, SDK levels, SHA-256), and the Classic builder zip hash matched its `.sha256`
  file. Paper Toss v1 and arm32-revive were built on the laptop and not tested on a phone.
  Angry Birds Classic 1.4.2 ARM64 was not built (needs Windows and Gobo's original APK). The
  Angry Birds Seasons, Star Wars, Star Wars II, Bad Piggies and Rapetec Rio APKs were not
  installed on a phone yet.
- The resolver was run on jarvis for every entry on 2026-12-25 and every SHA-256 came from the
  downloaded file. The same logic is written in Kotlin in the app; that copy was not run.
- Patch recipes were tested on Replica Island 1.4 (`modernize`) and OpenTyrian (`arm64-lib-swap`):
  the manifest reads back with `aapt2`, the 32-bit libs are gone and apksigner verifies
  v1/v2/v3. They were not installed on a phone.
- Only the `modernize` and `arm64-lib-swap` test files were patched end to end. The
  echo-show dex patches (`flappybird`, `angrybirds`) are ported unchanged from
  GoboVR/echo-show-launcher, where they were verified; the APK hashes now match again, and
  the recipes can be re-run with `tools/classicdroid.py patch`.
- The 32-bit-only entries (all of category 3 except Talking Ben, plus Paper Toss 2.1.1 and
  Bad Piggies 2.3.6) cannot run on the S25 Ultra. Their recipes are kept for 32-bit devices.
  Cut the Rope, Fruit Ninja and Jetpack Joyride have no ARM64 port as of 2026-12-25.

## Open-source libraries used

| Library | License |
|---|---|
| AndroidX, Jetpack Compose, Activity, Lifecycle, Core | Apache-2.0 |
| Kotlin, kotlinx.coroutines, kotlinx.serialization | Apache-2.0 |
| OkHttp (Square) | Apache-2.0 |
| Shizuku API/provider (RikkaApps), optional | Apache-2.0 |

## License

MIT. See [LICENSE](LICENSE). Game files are not part of this project and belong to their
owners.
