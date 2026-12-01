# SiteLog Android app

Status 2026-12-01: **screens, Excel database, sign-in and plate decoding work. The detector and automatic plate reading are not connected yet.** Not yet run on a physical phone.

## Run it
- Android Studio: **Open** the `android` folder, wait for the sync, press **Run** with a phone connected (see `setup_android_colab.md`).
- Command line (from `android/`, with `JAVA_HOME` set to Android Studio's `jbr` folder):
```
gradlew testDebugUnitTest lintDebug assembleDebug
```
- App file: `android/app/build/outputs/apk/debug/app-debug.apk` (debug build).
- Each machine needs `android/local.properties` with `sdk.dir=...` (Android Studio creates it; not in Git).

## Versions
Android Gradle plugin 9.5.3, Gradle 9.9.3, Kotlin 2.4.21, Compose BOM 2026.09.00 (newer needs SDK 37.1), compileSdk 37, targetSdk 36, minSdk 28.

## Design
Source: the owner's Figma export in `design/figma/`. Colours, Roboto 400/500/700 and the type scale are in `ui/Theme.kt`. Rendered screens: `design/app_screens/` (sample data is made up).

Changes from the Figma export: input fields and cards have white fills and borders; entry text wraps instead of being cut off; consistent side margins; "Offline mode / will sync" became "Saved on this phone"; modules other than Vehicle Plate show "Coming soon"; the sixth tile opens Settings.

Added screens: first-time setup, camera, entry details, settings, detector model, frame filters, performance, people who can sign in, Excel database, about.

## Flow
1. First start: create the supervisor account.
2. Sign in with user ID or phone number.
3. Vehicle Plate: take a photo, choose one, or type the number.
4. Review: the number is decoded (state, RTO office, series, number). Enter the driver's phone/ID if wanted. If that ID or plate was seen before, the earlier visits are shown.
5. **Approve** or **Reject and record**. Both are saved.

## Excel database
One file, `sitelog.xlsx`, in the app's private storage.

| Sheet | Content |
|---|---|
| Users | user ID, phone, name, role (SUPERVISOR / GUARD), salted PBKDF2 password hash, active |
| Entries | one row per decision: columns of `plate_decoding.md` plus decision, marked by, driver ID and name |
| Visitors | one row per driver ID: visits, approved visits, last visit and decision |

- **Share entries** exports Entries and Visitors only (no accounts).
- **Full backup** (supervisor) saves everything. **Load an Excel file** (supervisor) replaces the database after checking that an active supervisor exists.
- Each save goes through a temporary file; the previous version is kept as `.bak`. A file that cannot be read is never overwritten.
- Hand-added sheets and columns are kept; cell formatting and formulas are not.

## Limits
- The file is **not encrypted**; a rooted phone or a shared backup exposes it. Uninstalling the app deletes it, so take backups.
- One phone, one file: there is no sync between phones.
- The whole file is rewritten for each entry: suitable for thousands of rows, not millions.
- If Android closes the app while the camera is open, the user must sign in and take the photo again.
- No retention period yet; no sign-in attempt limit.
- Detector choice and filter settings are saved but have no effect until models are added.
- No permissions are requested; the photo comes from the phone's camera app or photo picker.

## Next
Export a model to ONNX, add ONNX Runtime and CameraX for live detection behind a detector interface, add plate text recognition, record performance measurements, test on the phone.
