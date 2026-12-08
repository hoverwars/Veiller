# Run the Android app

The Android app lives in `src/mobile/`. It calls the dev backend at
`https://veiller-dev.adrien-roho.fr/api/` (`API_BASE_URL` in `app/build.gradle.kts`), so it
needs an internet connection.

## Prerequisites

- Android Studio with the Android SDK (API 37 platform).
- A physical Android phone (8.0+) with USB debugging enabled. We do not use the
  emulator for this project.

## Open and run

1. In Android Studio, open the `src/mobile/` folder (not the repo root).
2. Connect the phone by USB and accept the debugging prompt.
3. Run the `app` configuration.

From a terminal:

```bash
cd src/mobile
./gradlew assembleDebug        # build the APK
./gradlew testDebugUnitTest    # unit tests, no device needed
./gradlew installDebug         # install on the connected phone
```

## Accounts

Use the [demo accounts](demo_data.md), or create one from the app (password of 8+ characters).

## CI

`.github/workflows/android.yml` runs the unit tests and builds the debug APK.
It only runs when something under `src/mobile/` (or the workflow itself)
changes, so backend-only changes do not trigger it:

- On every pull request.
- On every push to `dev` or `main`. The APK is uploaded as the
  `veiller-debug-<sha>` artifact of the run (kept 30 days): download it from
  the run page in the Actions tab and install it on your phone.
- Manually from the Actions tab (`workflow_dispatch`), once the workflow is on
  the default branch.

## Data layer

`di/AppContainer.kt` wires each repository interface (`data/repository/`) to its Retrofit
implementation (`data/remote/`). The `Fake*` classes of `data/fake/` are no longer used by
the app.
