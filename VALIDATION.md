# Validation record

This file records active verification checks and their limits. Product specifications are in [APP_DESIGN.md](APP_DESIGN.md), build and test commands in [AGENTS.md](AGENTS.md), and project overview in [README.md](README.md). Prior 1.0.0–1.0.4 logs and superseded design records remain in Git history.

## 2026-12-02: 1.0.6 release

Updated `versionName` to `1.0.6` and `versionCode` to `10`. `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --offline` passed 9 JVM unit tests with 0 Lint errors or warnings and built the signed/shrunk Release APK (`app/build/outputs/apk/release/app-release.apk`, SHA-256 `5c703d0e1ba395683f2bb55479c6ea26c42205cff1bd506cae004fbd8290c7f9`, `armeabi-v7a` and `arm64-v8a`, signer SHA-256 `0d81ab7cb1a16d58d91a953fe62049eb77fc840cc544a297ae1854f54bc73b96`). `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest --offline` passed all 32 Android 14 TV emulator tests (`Television_1080p`, API 34, ARM64) with 0 failures or skips. Physical-TV scrolling, sustained memory stability, and actual remote Home/default-launcher delivery remain deferred to device testing.
