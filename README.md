# App Cloner

A native Android APK editor written in Kotlin and Jetpack Compose.

## Current features

- Import an APK using Android's document picker.
- Inspect its application label, package ID, version, and SDK metadata.
- Change the application label and package ID in the binary Android manifest.
- Update the package name in the Android resource table.
- Preserve relative component class references by expanding them before changing the manifest package.
- Rebuild the APK, sign it with a locally generated Android Keystore key, and verify the signature before export.
- Build a separate `Clone Test Target` sample app with a distinct package ID.

## Important compatibility notes

This is an APK resource/manifest rewriter, not a universal application decompiler. Changing the manifest package and resource-table package name does not rewrite arbitrary package-name strings embedded in DEX code, native libraries, server configuration, or app-specific provider/authority logic. Apps that hard-code their original package ID, depend on the original signing certificate, use signature-based licensing, or perform integrity checks may not work after modification. Split APKs and some protected/obfuscated APKs may not be supported by this single-file workflow.

The exported APK is signed with App Cloner's own local key, not the original developer's key. Android will treat it as a different signer. Keep the same local key to update clones created by this installation.

Only modify APKs you own or are authorized to modify. This tool does not bypass licensing, signature, integrity, or access-control checks.

## Build and download

GitHub Actions builds the App Cloner APK and the sample target APK on every push to `main`. Download `app-cloner-debug` to install the editor and `clone-test-target` to install the sample app.

Local build requirements: JDK 17 and Gradle 8.9. Android SDK components are installed by the CI workflow.
