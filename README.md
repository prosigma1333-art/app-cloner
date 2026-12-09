# App Cloner

A native Android app written in Kotlin and Jetpack Compose.

## Current build

- Import an APK using Android's document picker.
- Inspect its application label, package ID, version, and SDK metadata.
- Edit proposed label and package ID values locally in the UI.
- Build a separate `Clone Test Target` sample app with a distinct package ID, for testing APK import and metadata inspection.

**APK rebuilding and export are not implemented yet.** A working cloner must rebuild the binary Android manifest and resource table, then align and sign the output APK. Merely editing a ZIP entry does not create an installable clone.

The app is intended for APKs you own or are authorized to modify. It does not bypass licensing, signature, integrity, or access-control checks.

## Build

GitHub Actions builds a debug APK on every push to `main` and supports manual runs. Download `app-cloner-debug` to install the editor and `clone-test-target` to install the separate sample app. Import the sample APK into App Cloner to test APK selection and metadata reading.

Local build requirements: JDK 17 and Gradle 8.9.


Build workflow note: Android SDK installation is handled explicitly by the CI workflow (`platforms;android-35` and `build-tools;35.0.0`).
