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
    fun repeatedExportsFromSameSourceProduceIndependentValidApks() {
        val source = File("build/test-fixtures/sample-debug.apk")
        assertTrue("Sample test APK was not staged at ${source.absolutePath}", source.isFile)

        val outputs = mutableListOf<File>()
        try {
            repeat(3) { index ->
                val output = File.createTempFile("app-cloner-repeat-$index-", ".apk")
                outputs += output
                val packageName = "com.prosigma.clonetest.copy$index"
                ApkPackageRewriter.rewrite(source, output, packageName, "Clone Test $index")
                assertTrue("Export $index is empty", output.isFile && output.length() > 0L)
                val module = ApkModule.loadApkFile(output)
                try {
                    assertEquals(packageName, module.getAndroidManifest().packageName)
                } finally {
                    module.destroy()
                }
            }
            assertEquals(3, outputs.map { it.canonicalPath }.distinct().size)
        } finally {
            outputs.forEach { it.delete() }
        }
    }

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

    @Test
    fun packageNameValidationRejectsMalformedIdentifiers() {
        listOf(
            "", "example", ".example.app", "com..example", "com.example.",
            "com.123app.clone", "com.example-app.clone", "com.example app"
        ).forEach { value ->
            assertFalse("Should reject package ID: '$value'", ApkPackageRewriter.isValidPackageName(value))
        }
    }

    @Test
    fun packageNameValidationAcceptsNormalIdentifiers() {
        listOf("com.example.clone", "org.example2.clone_app", "a.b").forEach { value ->
            assertTrue("Should accept package ID: '$value'", ApkPackageRewriter.isValidPackageName(value))
        }
    }

    @Test
    fun rewriteRejectsMissingSourceWithoutCreatingOutput() {
        val missing = File("build/test-fixtures/does-not-exist.apk")
        val output = File.createTempFile("app-cloner-missing-", ".apk")
        output.delete()
        try {
            try {
                ApkPackageRewriter.rewrite(missing, output, "com.example.clone", "Clone")
                throw AssertionError("Expected missing source to be rejected")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message.orEmpty().contains("Source APK"))
            }
            assertFalse("Output must not be created for missing input", output.exists())
        } finally {
            output.delete()
        }
    }

    @Test
    fun rewriteRejectsBlankLabel() {
        val source = File("build/test-fixtures/sample-debug.apk")
        assertTrue("Sample test APK was not staged", source.isFile)
        val output = File.createTempFile("app-cloner-label-", ".apk")
        try {
            try {
                ApkPackageRewriter.rewrite(source, output, "com.example.clone", "  ")
                throw AssertionError("Expected blank label to be rejected")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message.orEmpty().contains("App name"))
            }
        } finally {
            output.delete()
        }
    }

}
