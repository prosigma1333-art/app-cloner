package com.prosigma.appcloner

import com.reandroid.apk.ApkModule
import java.io.File
import java.io.IOException

object ApkPackageRewriter {
    private val packagePattern = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    fun isValidPackageName(value: String): Boolean = packagePattern.matches(value)

    @Throws(IOException::class)
    fun rewrite(inputApk: File, outputApk: File, newPackageName: String, newAppLabel: String) {
        require(isValidPackageName(newPackageName)) {
            "Enter a valid package ID, such as com.example.clone."
        }
        require(newAppLabel.isNotBlank()) { "App name cannot be empty." }
        require(inputApk.isFile && inputApk.length() > 0L) { "Source APK is missing or empty." }

        val module = ApkModule.loadApkFile(inputApk)
        try {
            if (!module.hasAndroidManifest()) {
                throw IOException("This APK does not contain an Android manifest.")
            }
            val manifest = module.getAndroidManifest()
            val oldPackageName = manifest.packageName
                ?: throw IOException("Could not read the source package ID.")

            if (oldPackageName != newPackageName) {
                // Expand ".ActivityName" references before changing the manifest package.
                manifest.ensureFullClassNames()
                module.setPackageName(newPackageName)
            }
            module.getAndroidManifest().setApplicationLabel(newAppLabel.trim())
            module.refreshManifest()
            module.refreshTable()

            outputApk.parentFile?.mkdirs()
            if (outputApk.exists()) outputApk.delete()
            module.writeApk(outputApk)
            if (!outputApk.isFile || outputApk.length() == 0L) {
                throw IOException("APK rebuild produced an empty output file.")
            }
        } finally {
            module.destroy()
        }
    }
}
