package com.prosigma.appcloner

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ApkExportPipelineInstrumentedTest {
    @Test
    fun mockApkCanBeRewrittenSignedVerifiedAndExportedRepeatedly() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val source = File(context.cacheDir, "mock-test-source.apk")
        instrumentation.context.assets.open("mock-test-target.apk").use { input ->
            source.outputStream().use { output -> input.copyTo(output) }
        }
        assertTrue("Mock source APK is missing or empty", source.isFile && source.length() > 0L)

        val outputs = mutableListOf<File>()
        try {
            repeat(3) { index ->
                val packageName = "com.prosigma.clonetest.instrumented$index"
                val rebuilt = File(context.cacheDir, "mock-rebuilt-$index.apk")
                try {
                    ApkPackageRewriter.rewrite(
                        source,
                        rebuilt,
                        packageName,
                        "Mock Clone $index"
                    )
                    assertTrue("Rebuild $index did not produce an APK", rebuilt.isFile && rebuilt.length() > 0L)

                    val signed = ApkExportSigner.signAndVerify(context, rebuilt)
                    outputs += signed
                    assertTrue("Signing $index did not produce an APK", signed.isFile && signed.length() > 0L)
                    assertTrue("Signed APK $index failed signature verification", 
                        com.android.apksig.ApkVerifier.Builder(signed).build().verify().isVerified)

                    val module = com.reandroid.apk.ApkModule.loadApkFile(signed)
                    try {
                        assertEquals(packageName, module.getAndroidManifest().packageName)
                    } finally {
                        module.destroy()
                    }
                } finally {
                    rebuilt.delete()
                }
            }
            assertEquals("Each run should create a distinct output", 3, outputs.map { it.canonicalPath }.distinct().size)
        } finally {
            outputs.forEach { it.delete() }
            source.delete()
        }
    }

    @Test
    fun signingSameApkTwiceProducesDistinctVerifiedFilesWithStableCertificate() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val source = File(context.cacheDir, "mock-signing-source.apk")
        instrumentation.context.assets.open("mock-test-target.apk").use { input ->
            source.outputStream().use { output -> input.copyTo(output) }
        }
        val first = ApkExportSigner.signAndVerify(context, source)
        val second = ApkExportSigner.signAndVerify(context, source)
        try {
            assertTrue(first.isFile && first.length() > 0L)
            assertTrue(second.isFile && second.length() > 0L)
            assertTrue(first.canonicalPath != second.canonicalPath)
            val firstResult = com.android.apksig.ApkVerifier.Builder(first).build().verify()
            val secondResult = com.android.apksig.ApkVerifier.Builder(second).build().verify()
            assertTrue("First signature is invalid", firstResult.isVerified)
            assertTrue("Second signature is invalid", secondResult.isVerified)
            assertEquals(
                firstResult.signerCertificates.single().encoded.toList(),
                secondResult.signerCertificates.single().encoded.toList()
            )
        } finally {
            first.delete()
            second.delete()
            source.delete()
        }
    }

    @Test
    fun tamperedSignedApkIsRejectedByVerifier() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val source = File(context.cacheDir, "mock-tamper-source.apk")
        instrumentation.context.assets.open("mock-test-target.apk").use { input ->
            source.outputStream().use { output -> input.copyTo(output) }
        }
        val signed = ApkExportSigner.signAndVerify(context, source)
        val tampered = File(context.cacheDir, "mock-tampered.apk")
        try {
            signed.copyTo(tampered, overwrite = true)
            java.io.RandomAccessFile(tampered, "rw").use { file ->
                val position = (file.length() / 2).coerceAtLeast(0L)
                file.seek(position)
                val original = file.read()
                assertTrue("Could not read APK byte to tamper", original >= 0)
                file.seek(position)
                file.write(original xor 0x01)
            }
            val verification = runCatching {
                com.android.apksig.ApkVerifier.Builder(tampered).build().verify()
            }
            assertTrue(
                "Verifier unexpectedly accepted a modified APK",
                verification.isFailure || verification.getOrNull()?.isVerified == false
            )
        } finally {
            source.delete()
            signed.delete()
            tampered.delete()
        }
    }

}
