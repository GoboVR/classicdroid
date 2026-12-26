# Patching classic APKs for arm64-only Android 17

Everything here runs on **your own copy** of a game. No game files are included.

## What the patcher does (`tools/apkpatch.py`)

It works directly on the APK (no apktool):

1. Reads the compiled binary `AndroidManifest.xml` and edits it in place.
2. Rewrites the zip without old `META-INF/` signatures, with the edited manifest, an optional
   patched `classes.dex`, and without chosen `lib/<abi>/` folders.
3. `zipalign -p 4` (page-aligns uncompressed `.so` files).
4. `apksigner sign` with v1 + v2 + v3 and the debug key (or `CLASSICDROID_KS` release key).

It also checks the input SHA-256 against the catalog when the game id is given, and dex
patches refuse any file with a different SHA-256.

## Recipe steps

| Step | What it changes | Limit |
|---|---|---|
| `set_target_sdk N` | Sets `android:targetSdkVersion` to N (default 28 for `modernize`). Android 14+ blocks installs with targetSdk below 23 (Android 14) / 24 (Android 15/16). | Needs an existing `targetSdkVersion` attribute. If it is missing, use apktool by hand. |
| `set_exported` | Sets `android:exported="true"` on every activity, activity-alias, service and receiver that has an `<intent-filter>` child. Adds the attribute where it is missing (Android 12+ requires it to be explicit). | Components without an intent filter are left unchanged. |
| `add_max_aspect V` | Adds `<meta-data android:name="android.max_aspect" android:value="V"/>` to `<application>` (lets wide screens use the full width). | Manifest only; games that draw their own frame still get bars. |
| `set_landscape` | Sets every `android:screenOrientation` that is not 0 to 0 (landscape). | Some portrait games stretch their menus. |
| `strip_32bit_so` | Drops `lib/armeabi`, `lib/armeabi-v7a`, `lib/x86`, `lib/mips`, `lib/mips64` folders. | **Refuses** an APK that has only 32-bit libraries: removing them would break it. |
| `dex_patch NAME` | Small byte edits in `classes.dex` (`flappybird`, `angrybirds`), ported from GoboVR/echo-show-launcher. | Tied to the exact SHA-256 of the original APK. |

## Recipes (`tools/recipes.json`)

| Recipe | Steps | Use for |
|---|---|---|
| `modernize` | targetSdk 28, exported, strip 32-bit | Pure-Java classics on Android 14-17. |
| `modernize-landscape-wide` | modernize + max_aspect 2.4 + landscape | Portrait/letterboxed pure-Java games. |
| `arm64-lib-swap` | targetSdk 28, exported, strip 32-bit | APKs that already carry arm64-v8a libraries (drops the 32-bit copies). |
| `echo-flappybird` | dex_patch flappybird, landscape, targetSdk 26 | Flappy Bird 1.3. |
| `echo-angrybirds` | dex_patch angrybirds, targetSdk 26, max_aspect 2.4 | Angry Birds 4.2.0 (32-bit devices only). |
| `echo-max-aspect` | max_aspect 2.4 | Rio, Seasons, Space, Bad Piggies, Fruit Ninja, Jetpack Joyride (32-bit devices). |
| `echo-cut-the-rope` | max_aspect 2.4, landscape | Cut the Rope 2.2.1 (32-bit devices). |

## Category 3: drop-in .so swaps (manual work)

Some classic games have an arm64 build of the same engine but only ship 32-bit libraries in
the old APK. A drop-in swap can work:

1. Unpack the old APK. Keep its `AndroidManifest.xml`, `classes.dex`, `resources.arsc` and
   assets.
2. Find an **arm64-v8a build of the same engine and version family** (for LibGDX:
   `libgdx.so`; for AndEngine: usually no `.so` at all because AndEngine is pure Java).
3. Put the `arm64-v8a` libraries under `lib/arm64-v8a/` and remove the old `lib/armeabi-v7a`
   and `lib/armeabi` folders.
4. JNI names must match (`Java_...` symbols, same package and class names). A mismatch
   crashes on the first native call.
5. Apply `modernize` (or `arm64-lib-swap`), sign, install, and read `adb logcat` for
   `UnsatisfiedLinkError` or `dlopen failed`.

Unity and C++ games: the engine code is inside `libunity.so` / `libmain.so` plus managed code
or IL2CPP metadata in `assets/`. These cannot be made arm64 by a manifest patch or by
swapping one `.so`. They need an arm64 build from the developer or a full re-port. Entries
without arm64 code are marked `not_arm64` in the catalog and stay there for history only.

## Signing and upgrades

Patching changes the signature, so Android will not update an installed copy signed by the
developer. Uninstall the old game first (this wipes its save data). Keep the same keystore
for later patched updates so they install over each other.

## Testing

```bash
python3 tools/classicdroid.py patch --id replica-island --input replica.apk -o replica-patched.apk
~/Android/Sdk/build-tools/36.1.0/apksigner verify --verbose replica-patched.apk
~/Android/Sdk/build-tools/36.1.0/aapt2 dump badging replica-patched.apk | grep -E "targetSdk|native-code"
adb install -r replica-patched.apk
```
