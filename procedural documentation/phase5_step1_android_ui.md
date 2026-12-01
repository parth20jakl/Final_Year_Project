# Phase 5, Step 1 - Android app UI/UX, Excel database and sign-in (2026-12-01, Local)

## Owner instructions
- Build the UI/UX from the Figma screens in `design/figma/` (not the earlier mockups), with the given Roboto font and colour codes; design the missing screens and fix layout problems.
- Other modules show "Coming soon".
- Use an Excel sheet as the database; sign in with a number or ID; when a returning person arrives, show them and approve the entry.

## Steps followed
1. Created the Gradle project in `android/` (Gradle download verified by SHA-256).
2. Wrote the Excel reader/writer, Excel store, password hashing, plate decoder, theme, components, 16 screens, view model and navigation.
3. Fixed during the build: `local.properties` path format; Compose BOM 2026.11.01 needs SDK 37.1, so 2026.09.00 is used.
4. Wrote tests: plate decoder (9), Excel store (13, including a workbook written by openpyxl), screenshots (16), one whole-app flow test.
5. Reviewed screenshots against the design; improved list rows, the review header, delayed history lookup, driver-name autofill and the blank-number check.
6. Checked an app-written workbook with openpyxl.

## Results
- `testDebugUnitTest`: 39 tests passed. `lintDebug`: 0 errors, 3 warnings (targetSdk, newer test library, style). `assembleDebug`: `app-debug.apk`, about 33 MB.
- The merged manifest requests no device permissions.
- Screens saved to `design/app_screens/`.

## Interpretation to confirm
"When a similar person logs in with the same number or ID we can see and approve the entry" was built as: guards sign in with ID or phone; the driver's phone/ID (or plate) is looked up in the Excel file, past visits are shown, and the guard approves or rejects.

## Not done
- Not installed on a phone or emulator: camera, photo picker, sharing and file load/save are untested on a device.
- No detector, plate reading, live camera or measurements.

## Git
- Pushed to GitHub (`master`) on 2026-12-01 at the owner's request.
