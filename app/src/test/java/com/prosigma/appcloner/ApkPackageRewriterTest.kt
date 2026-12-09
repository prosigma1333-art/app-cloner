package com.prosigma.appcloner

import com.reandroid.apk.ApkModule
import com.reandroid.dex.model.DexDirectory
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkPackageRewriterTest {
    @Test
    fun sampleApkPackageAndDexClassesAreRewritten() {
        val source = File("build/test-fixtures/sample-debug.apk")
        assertTrue("Sample test APK was not staged at ${source.absolutePath}", source.isFile)

        val output = File.createTempFile("app-cloner-test-", ".apk")
        try {
            ApkPackageRewriter.rewrite(
                inputApk = source,
                outputApk = output,
                newPackageName = "com.prosigma.clonetest.copy",
                newAppLabel = "Clone Test Copy"
            )

            assertTrue("Rebuilt APK is empty", output.length() > 0L)
            val module = ApkModule.loadApkFile(output)
            try {
                assertEquals(
                    "com.prosigma.clonetest.copy",
                    module.getAndroidManifest().packageName
                )
            } finally {
                module.destroy()
            }

            val rewritten = ApkModule.loadApkFile(output)
            val dex = DexDirectory.fromZip(rewritten.zipEntryMap)
            try {
                val classes = dex.getDexClasses(null)
                var foundRenamedMainActivity = false
                var foundOldMainActivity = false
                while (classes.hasNext()) {
                    val descriptor = classes.next().key.typeName
                    if (descriptor == "Lcom/prosigma/clonetest/copy/MainActivity;") {
                        foundRenamedMainActivity = true
                    }
                    if (descriptor == "Lcom/prosigma/clonetest/MainActivity;") {
                        foundOldMainActivity = true
                    }
                }
                assertTrue("MainActivity class descriptor was not renamed", foundRenamedMainActivity)
                assertFalse("Original MainActivity descriptor remains", foundOldMainActivity)
            } finally {
                dex.close()
                rewritten.destroy()
            }
        } finally {
            output.delete()
        }
    }
}
