# CLEORA
![alt text](CLEORA-thumbnail.png)
**Your Storage. Under Control.**

CLEORA is a smart storage cleaner and manager for Android. It shows where your space goes, finds exact duplicates and
look-alike photos, surfaces large and forgotten files, cleans messaging-app leftovers and lets you review your whole
gallery one photo at a time with SwipeClean. Every scan runs on the device, and nothing is ever deleted without your
explicit confirmation.

- Native Kotlin and Jetpack Compose (Material 3), light and dark themes
- Android 10 (API 29) and newer, targets Android 16 (API 36)
- No internet permission, no ads, no analytics, no trackers

## Features

### Home: storage overview
- A device card that draws your phone filled with what occupies it, from system data at the base up through apps,
  videos, images and the rest, alongside used and available space and a legend of the largest categories.
- Each category shows its size, its share of the disk and where the number comes from: measured, partial, estimated,
  or "needs access".
- Estimated recoverable space with its biggest sources, a storage health score, the last scan time and a 90-day usage
  trend.
- Quick actions: Scan storage, Smart Cleanup and Start SwipeClean.

### Clean
| Section | How it works |
| --- | --- |
| Duplicate photos | Exact byte-for-byte copies. Size buckets → 64 KB head/tail CRC32 → full SHA-256. Keeps the best copy (favourite first, then camera folder, then earliest added) and preselects the rest. |
| Similar photos | Look-alikes, bursts and edits. 64-bit DCT perceptual hash (pHash), multi-index Hamming search, then greedy clustering. Exact duplicates are collapsed first so the two sections never overlap. Shows a similarity % per photo and a suggested keeper (favourite, then highest resolution, then largest file). |
| Large videos | Sorted by size, with size presets (100 MB, 250 MB, 500 MB, 1 GB), duration, resolution and location. |
| Screenshots | Found from MediaStore paths and metadata, with bulk selection and an "older than N days" shortcut. |
| Large images | Sort by size, newest, oldest or resolution. |
| Large files | Downloads, documents, archives, APKs and PDFs. Filter by type, sort by size or date. |
| WhatsApp & messaging | Sent media, received media, statuses, documents and Telegram caches, each with a safety label. Hidden folders such as `.Statuses` are reached through a folder you grant with the system picker. |
| Smart Cleanup | Recommendations only: duplicates, burst extras, old screenshots, status leftovers, installed APKs and more, each with a confidence level. You approve every item. |

### SwipeClean
- Review your gallery one photo at a time: swipe left to mark for deletion, swipe right to keep, and swipe up for details.
- Buttons are available for every action: delete, keep, info and undo.
- Haptics, tilt and keep/delete overlays give feedback, and the next photo is preloaded.
- Sessions can use these filters:
  - all photos;
  - oldest, newest, largest or smallest first;
  - screenshots, camera photos, downloads or WhatsApp images;
  - videos.
- Sessions resume where you left off and track how many photos were reviewed, kept or marked, plus the potential savings.
- The review screen lists every marked photo, so you can keep some again or delete the rest in one confirmed step.
- A swipe never deletes anything by itself.

### Files
- Browse folders and see recent files.
- Large-file management across shared storage, with optional All files access.

### Settings
- Size thresholds, similar-photo sensitivity, the old-screenshot age and haptics.
- Delete mode: recoverable trash (default) or permanent.
- Excluded folders and file types.
- Granted folders and access status.
- Scan history, cleanup log and storage trends.

### Motion
- Opening a screen slides it over the current one, which drifts behind it. Going back reverses the motion. Both
  screens stay opaque, so nothing flashes or ghosts mid-transition.
- Tabs switch with a fade-through, and photos zoom in and out of the viewer.
- Predictive back (Android 14+): the screen shrinks toward your finger and only leaves once you commit the gesture.
- The bottom bar floats over the screens and slides away in step with them, so no screen is resized mid-animation.

## Safety and privacy
- **Review before deleting.** Every deletion goes through one path:
  1. CLEORA's confirmation dialog, showing the number of items, the total size and whether they go to trash or are
     deleted permanently.
  2. Android's own consent dialog.
  3. A check of what was actually removed.
  4. A result sheet listing what was deleted, what is still waiting for approval and what failed.
- **Recoverable by default.** On Android 11 and newer, deleted media goes to the system trash and can be restored for
  30 days.
- **Local only.** Hashing, similarity, thumbnails and history stay on the device. The app has no `INTERNET`
  permission.
- **Within Android's rules.** CLEORA uses MediaStore, the Storage Access Framework and the documented permissions. It
  never claims to scan private app folders it cannot read (for example `Android/data`).

## Permissions
| Permission | Requested | Why |
| --- | --- | --- |
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO` (13+) or `READ_EXTERNAL_STORAGE` (10–12) | Onboarding, with an explanation first | Read your media library to measure, scan and preview it |
| `READ_MEDIA_VISUAL_USER_SELECTED` (14+) | Same request | Supports "Allow limited access". CLEORA then works on the photos you picked and shows how to widen access. |
| `WRITE_EXTERNAL_STORAGE` (Android 10 only) | Same request | Android 10 has no batch delete request. Legacy deletion still asks for consent per item when needed. |
| Folder access (Storage Access Framework) | When you open WhatsApp & messaging or add a folder | Reach hidden messaging folders such as `.Statuses` and folders you choose. Revocable in Settings. |
| `MANAGE_EXTERNAL_STORAGE` (optional) | Only when you turn on full file analysis | Large files and the file browser outside media folders. Not needed for media features. |
| `PACKAGE_USAGE_STATS` (optional) | Only if you want app sizes | Measure the space used by apps (StorageStatsManager). |

> **Google Play note:** `MANAGE_EXTERNAL_STORAGE` is restricted on Google Play to apps whose core purpose needs
> broad file access (file managers qualify). CLEORA works without it. For a Play listing, either complete the
> All files access declaration or remove the permission, and the app falls back to folder grants.

## Architecture
```
:core:domain   Pure Kotlin. Models, classifiers, perceptual hash, duplicate/similar algorithms, Smart Cleanup
               planner, storage health. Fully unit-tested on the JVM.
:app           Android. data (Room, MediaStore, file walkers, hashing, permissions, repositories, deletion),
               di (Hilt), ui (theme, components, navigation) and feature screens (MVVM).
```

**Data flow**

```
MediaStore / SAF / file walk → ScanEngine → Room index → Repositories (Flow) → ViewModels (StateFlow) → Compose
                                                    ↘ AnalysisRepository (duplicates, similar, recommendations)
```

- **One scan engine for everything.** `ScanEngine` is an app-scoped singleton with these phases:
  1. Media sync: a metadata diff against MediaStore. Hashes are kept for files whose size and modified time are
     unchanged.
  2. File index: a file-system walk with All files access, or a walk of the granted folders.
  3. Duplicate hashing, which reads only the bytes that are needed.
  4. Perceptual hashing from 96 px system thumbnails.
  5. Storage snapshot.

  Progress is throttled and cancellable. Category screens read the index and never rescan.
- **Incremental by default.** Returning to the app only does the work that's needed, and every pass reuses the hashes
  of unchanged files:
  - A quick media-only pass runs when MediaStore reports changes (Android 11+ generation numbers).
  - A full pass runs when the last one is older than 10 minutes, or when access changed (for example after granting
    All files access or a folder, even while CLEORA was closed).
  - A MediaStore version change (for example a storage reset) triggers a clean rebuild.
- **Lightweight.** No background services, and thumbnails are decoded at tile size through a custom Coil fetcher
  (`loadThumbnail`). Lists are lazy with stable keys. Selections are id sets in the ViewModel, and hashing runs on
  bounded IO dispatchers.

**Stack:** Kotlin 2.5, AGP 9.5, Compose BOM 2026.12 (Material 3 1.5), Navigation 2.10 type-safe routes, Hilt 2.61,
Room 2.8, DataStore 1.3, Coil 3.7, Coroutines 1.11, kotlinx.serialization 1.13.

## Build and run
Requirements:
- JDK 17.
- Android SDK with platform `android-37.2` (Coil 3.7 and Compose 1.13 need compileSdk 37.1 or newer) and build-tools 36+.

```powershell
$env:JAVA_HOME = "$env:USERPROFILE\.jdks\jdk-17"            # any JDK 17
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :app:assembleDebug                             # app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat :app:installDebug                              # install on a connected device or emulator
```

You can also open the folder in Android Studio and run the `app` configuration.

### Release build
Release builds are shrunk with R8 and signed with your own key, which never goes into git.

1. Create a keystore once, outside the project. Keep the file and its password safe: every future update has to be
   signed with the same key.
   ```powershell
   keytool -genkeypair -keystore "$env:USERPROFILE\.cleora\cleora-release.jks" -storetype PKCS12 `
     -alias cleora -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Add `keystore.properties` to the project root (it is git-ignored):
   ```properties
   storeFile=C:/Users/<you>/.cleora/cleora-release.jks
   storePassword=<password>
   keyAlias=cleora
   keyPassword=<password>
   ```
3. Build:
   ```powershell
   .\gradlew.bat :app:assembleRelease    # app\build\outputs\apk\release\app-release.apk
   ```

Without `keystore.properties` the build still succeeds but produces `app-release-unsigned.apk`. Release builds feel
noticeably smoother than debug builds, because Compose runs without debug instrumentation and ships with baseline
profiles.

## Tests
```powershell
.\gradlew.bat :core:domain:test      # duplicate grouping, pHash, clustering, cleanup planner, classifiers, formats
.\gradlew.bat :app:testDebugUnitTest # app unit tests (Robolectric)
```

`tools/testdata/gen_test_media.py` builds a deterministic test library covering:
- duplicates across folders, a burst, edited look-alikes and screenshots;
- a large image, plus WhatsApp `Sent` and `.Statuses` folders and Telegram media;
- archives, APKs and PDFs.

It prints the expected findings. To load it on an emulator:

```powershell
python -m pip install pillow
python tools\testdata\gen_test_media.py build\testmedia\sdcard
adb push build\testmedia\sdcard\. /sdcard/
adb shell content call --uri content://media --method scan_volume --arg external_primary
```

On Android 10, `scan_volume` isn't available; ask the media scanner to index each file instead:

```powershell
adb shell 'find /sdcard/DCIM /sdcard/Pictures /sdcard/Download /sdcard/Documents /sdcard/Android/media -type f | while read f; do am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$f" > /dev/null; done'
```

End-to-end runs with this library on Android 10 (API 29), Android 14 (API 34) and Android 16 (API 36) emulators
covered:
- onboarding and every permission prompt, including Android 14+ limited photo access;
- scanning and the storage overview;
- duplicate, similar, screenshot, large-file and messaging detection;
- trash deletion with system consent, permanent deletion of files and Android 10's legacy deletion;
- WhatsApp folder grants and SwipeClean;
- rescans after access changes made while the app was closed.

## Known Android limits
- Other apps' private folders (`Android/data`, `Android/obb`) are not readable on Android 11+. CLEORA reports them as
  part of "System & other".
- WhatsApp statuses and `Sent` folders are hidden from MediaStore, so CLEORA needs a one-time folder grant for
  `Android/media/com.whatsapp`.
- With limited photo access (Android 14+), counts and duplicates cover only the photos you shared with CLEORA.

## Licenses
- [Manrope](https://github.com/googlefonts/manrope) font, as static weights generated from the variable font: SIL Open
  Font License 1.1 (`licenses/Manrope-OFL.txt`).
- [Material Symbols](https://github.com/google/material-design-icons): Apache License 2.0
  (`licenses/MaterialSymbols-Apache-2.0.txt`).
