package com.prosigma.appcloner

import com.reandroid.apk.ApkModule
import com.reandroid.dex.key.TypeKey
import com.reandroid.dex.model.DexDirectory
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
                // Expand relative manifest components before changing the manifest package.
                manifest.ensureFullClassNames()

                // Rewrite DEX type descriptors and class-name strings with ARSCLib's DEX model.
                // This is deliberately limited to structured class/type references, not arbitrary
                // application strings or native machine code.
                rewriteDexPackage(module, oldPackageName, newPackageName)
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

    private fun rewriteDexPackage(module: ApkModule, oldPackageName: String, newPackageName: String) {
        val dexDirectory = DexDirectory.fromZip(module.zipEntryMap)
        try {
            val oldPrefix = "L" + oldPackageName.replace('.', '/') + "/"
            val newPrefix = "L" + newPackageName.replace('.', '/') + "/"

            // Snapshot descriptors first because renaming changes the underlying DEX indexes.
            val classTypes = ArrayList<String>()
            val classes = dexDirectory.getDexClasses(null)
            while (classes.hasNext()) {
                val descriptor = classes.next().key.typeName
                if (descriptor.startsWith(oldPrefix)) {
                    classTypes.add(descriptor)
                }
            }

            for (oldType in classTypes) {
                val newType = newPrefix + oldType.substring(oldPrefix.length)
                dexDirectory.rename(TypeKey.create(oldType), TypeKey.create(newType))
            }

            dexDirectory.refreshFull()
            dexDirectory.dexSourceSet.saveAll()
        } finally {
            dexDirectory.close()
        }
    }
}
