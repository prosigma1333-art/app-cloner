# App Cloner

A native Android APK editor written in Kotlin and Jetpack Compose.

## Current features

- Import an APK using Android's document picker.
- Inspect its application label, package ID, version, and SDK metadata.
- Change the application label and package ID in the binary Android manifest.
- Update the package name in the Android resource table.
- Rewrite matching DEX class/type descriptors and recognized class-name strings across DEX files.
- Preserve relative component class references by expanding them before changing the manifest package.
- Rebuild the APK, sign it with a locally generated Android Keystore key, and verify the signature before export.
- Build a separate `Clone Test Target` sample app with a distinct package ID.\n- Run a mock export test on an Android emulator: rewrite the sample APK, sign it with Android Keystore, verify the signature, and repeat the export three times.

## Important compatibility notes

This is not a universal application cloner. Matching DEX class/type descriptors and recognized class-name strings are rewritten structurally. Arbitrary runtime strings (for example file paths, URLs, account types, or custom constants), native libraries, server configuration, and app-specific provider/authority logic are not automatically rewritten. Some apps may still fail after a package rename. Apps that depend on the original signing certificate or perform signature/integrity checks may also not work. Split APKs and some protected/obfuscated APKs may not be supported by this single-file workflow.

The exported APK is signed with App Cloner's own local key, not the original developer's key. Android will treat it as a different signer. Keep the same local key to update clones created by this installation.

Only modify APKs you own or are authorized to modify. This tool does not bypass licensing, signature, integrity, or access-control checks.

## Build and download

GitHub Actions builds the App Cloner APK and the sample target APK on every push to `main`. Download `app-cloner-debug` to install the editor and `clone-test-target` to install the sample app.

Local build requirements: JDK 17 and Gradle 8.9. Android SDK components are installed by the CI workflow.
