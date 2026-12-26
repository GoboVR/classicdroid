# Catalog schema (`catalog.json`)

```jsonc
{
  "schema_version": 1,
  "updated": "YYYY-MM-DD",
  "categories": { "1": "...", "2": "...", "3": "..." },
  "genres": [ "Action", "Arcade", "Casual", "Platformer", "Puzzle", "RPG", "Shooter", "Simulation", "Strategy", "Tower Defense" ],
  "games": [ Game ],
  "tools": [ Tool ],
  "guides": [ Guide ]
}
```

Top-level `tools` is optional. It lists guides and tools that are not games (for example
`arm32-revive`, a GPL-3.0 tool that runs 32-bit APKs). The app shows tools and guides in their
own **Tools & guides** tab, separate from the game list. Each `Tool` needs `id`, `name`,
`url` (https), `license` and `summary`, and may have `note`. A tool may also have an `output`
object with file facts for an APK built locally from the tool (for example arm32-revive):
`file` (must end in `.apk`), `sha256` (64 hex), `size`, `package`, `version`, optional
`version_code`, `abis`, `min_sdk`, `target_sdk`, `signer`, `note`, `url` (optional HTTPS release asset
URL for the built APK) and `local_build` (true means no public download link; false with a
`url` means the built file is published as a GitHub release asset).

Top-level `guides` is optional. It holds build-it-yourself steps for entries that cannot be
downloaded by the app. Each `Guide` needs `id`, `title`, an https `url`, `summary`, a non-empty
`needs` list and a non-empty `steps` list, and may have `note`. Guides are shown in the same
**Tools & guides** tab of the app.

Each `Game`:

| Field | Type | Meaning |
|---|---|---|
| `id` | string | Unique kebab-case id. Used by the CLI and for the download folder. |
| `title` | string | Display name. |
| `package` | string | Android package id, or `""` if not verified. |
| `category` | 1, 2 or 3 | Preservation category: 1 = community port/open source, 2 = pure Java classic, 3 = engine/native. Shown as browsable sections in the app. |
| `genres` | string[] | Game genres (for example `["Puzzle", "Strategy"]`), values from the top-level `genres` list. Used by search in the app. Keep the preservation `category` too. |
| `availability` | `available` or `unavailable` | `available` = at least one version has a verified download source. `unavailable` = no working source was found. The current catalog has no unavailable entries: every game has a one-tap download. The 11 arm32-revive games use signed arm64 revive APKs on release v0.8.0 and are marked `works`; their 32-bit original entries are hidden. The 12 arm64 classics added in v0.9.0 (2026-12-26) use APKMirror or archive.org files and are also marked `works`. Release v0.9.1 adds an `install-guide` entry to the guides list. |
| `port` | bool (optional, default false) | True for a community port, rebuild or source port of a classic. The app shows a **Port** or **Original** badge and has a Ports / Originals filter. |
| `release_year` | int or null | Original release year, or `null` if not verified. |
| `engine` | string | Framework: AndEngine, LibGDX, SDL2, pure Java, native, ... |
| `era_note` | string | History note (is it a 2009-2013 game or a modern port?). |
| `notes` | string | Free notes, including verification status and special findings. |
| `tags` | string[] | Short labels. |
| `source` | object | `upstream` (repo/site), `download_page`, `license`. |
| `compatibility` | object | `status`: `works`, `runs`, `needs_patch`, `needs_build`, `not_arm64`, `needs_arm32_revive`, `unverified` or `unavailable`; `notes`. `runs` = a ready arm64-v8a port; `needs_build` = source or builder only, no ready APK; `needs_arm32_revive` = original 32-bit APK for an arm32-revive profile (the app downloads and verifies it, then saves it in its downloads folder instead of installing it on the 64-bit-only phone). No current catalog entry uses `needs_arm32_revive` or `not_arm64`; the arm32-revive entries now point at signed arm64 revive APKs and use `works`. |
| `versions` | Version[] | Known builds. May be empty. |
| `patch` | object | `recipe` (name in `tools/recipes.json`, or `none`), `steps` (same list, for display), `note`. |
| `verified` | bool | True when we checked the entry's files ourselves. |

Each `Version`:

| Field | Type | Meaning |
|---|---|---|
| `version` | string | Version name or tag. The app checks the APK's manifest versionName against this (the ` (SD)`/` (HD)` suffix is ignored). |
| `package` | string (optional) | Package override when this version's APK package differs from the game's `package` (for example an ARM64 port that renames its package). If empty, the game's `package` is expected. |
| `version_code` | int or null | Android versionCode when known. The app checks the APK's manifest versionCode against this. |
| `date` | string | Release date (YYYY-MM-DD) or `""`. |
| `file` | string | Normalized file name; **must end in `.apk`**. |
| `url` | string | Direct HTTPS download URL of the file (GitHub, archive.org, F-Droid). May be `""` when `sources` are used instead. |
| `sources` | Source[] | Download sources the app resolves at install time, tried in order after `url`. Each source has a `type`: `apkmirror` (needs `page`, the variant page URL; the app follows the variant page's download button to the download page and then reads the final `download.php`/`download-link` URL at runtime), `archive` (`url`, optional zip `member`) or `uptodown` (`page`; plain HTML page only). APKCube is not supported, and Uptodown download pages use a browser check. No API keys, HMAC keys or store logins are shipped. |
| `sha256` | string | 64 lowercase hex characters. Required for every version. |
| `size` | int | Size in bytes (`0` if unknown, unverified only). |
| `kind` | `apk` or `bundle` | Bundle = `.apkm`/`.xapk` zip with split APKs. |
| `abis` | string[] | Native ABIs read from `lib/<abi>/*.so`; `[]` = pure Java (when verified). |
| `min_sdk`, `target_sdk` | int or null | From the manifest. |
| `splits` | int | Number of APKs inside a bundle (0 for single APK). |
| `verified` | bool | True when we downloaded and checked this exact file. |
| `local_build` | bool (optional, default false) | Legacy flag for an APK built locally from someone else's source that is not redistributed. No current entry uses it, and the app has no Import-file-only game path. |
| `import_fallback` | bool (optional, default false) | True when a downloadable version should also offer **Import file** as a fallback (for example Paper Toss v1). It does not replace a download source: a version with no `url` or `sources` and no `local_build` must not use it. |
| `note` | string | Source of the hash, caveats. |

Rules checked by `python3 tools/classicdroid.py lint`:

- ids are unique; category is 1, 2 or 3; required fields exist.
- every version has a 64-hex `sha256`, a `file` ending in `.apk`, and a `kind` of `apk`/`bundle`.
- a verified version must have an HTTPS `url` or at least one entry in `sources`, unless `local_build` is true; a `local_build` version must not have a public `url` or `sources`. An unverified one gets a warning if it has no source. An `unavailable` game whose versions are all `local_build` entries gets no warning.
- `genres` must be a non-empty list of names from the top-level `genres` list; `availability` must be `available` or `unavailable`; `available` needs at least one version; `unavailable` with versions gets a warning.
- `port` must be true or false; `compatibility.status` must be one of the statuses above.
- each `tools` entry needs `id`, `name`, an https `url`, `license` and `summary`; ids must be unique.
- each `guides` entry needs `id`, `title`, an https `url`, `summary`, non-empty `needs` and `steps` lists; ids must be unique.
- every source needs the fields for its type (`apkmirror`: https `page`; `uptodown`: https `page`; `archive`: https `url`).

## How the app downloads and checks a file

- Files are saved in the app-owned private folder `filesDir/downloads/<game-id>/`, not in shared storage. Progress and byte counts are shown in the UI; Settings lists saved APKs with a Share button.
- Each game card and tool card shows the source name before the button (**APKMirror**, **archive.org**, **GitHub release**, **F-Droid**, or **Import file**). Game cards show the name, Port/Original badge, source of the best version and **Download and install**. Older versions and notes are on the details page.
- The Downloader tries the catalog `url` and then each `sources` entry, resolving APKMirror/Uptodown links at runtime. If one source fails, it records the reason and tries the next; if all fail it shows the collected errors.
- For an `archive` source with `member`, the app downloads the zip, extracts that member APK, and then checks the member's `size` and `sha256` against the catalog.
- A finished download must match the catalog `size` and `sha256` exactly, or it is deleted from the candidate list and the error is shown. The app then checks that the file is a real APK (ZIP + `AndroidManifest.xml` readable by Android), that its package, versionCode and versionName match the catalog (per-version `package` override if present), and that its native ABIs match the catalog `abis` (bundle: selected splits; a bundle with no arm64 split keeps all splits so the whole 32-bit original is checked and saved). Any mismatch stops before the installer is opened.
- Pure Java or arm64/x86_64-compatible files are handed to Shizuku when it is enabled and permitted, otherwise to the normal Android installer. Files with only 32-bit native code (including `needs_arm32_revive` originals) are verified and kept in the downloads folder with a clear message; the S25 Ultra cannot install them directly.

`tools/fetch_sources.py` resolves each version's `sources`, downloads the file, compares the
SHA-256 of all working sources, reads the manifest (package, versionCode, version name, minSdk,
targetSdk without aapt2), the ABIs and the size, and writes those verified facts back into the
catalog. See `docs/PATCHING.md` for the patch side.
- a referenced `patch.recipe` must exist in `tools/recipes.json`.
- warnings (not errors) for unverified files, missing arm64-v8a ABIs and empty version lists.

`classicdroid.py add` computes `sha256`, `size`, `abis`, `kind`, `splits` and (with `aapt2`)
`package`, `version_code`, `min_sdk`, `target_sdk` from your local file.
