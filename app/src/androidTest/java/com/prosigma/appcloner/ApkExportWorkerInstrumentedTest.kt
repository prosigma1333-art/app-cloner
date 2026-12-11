package com.prosigma.appcloner

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import kotlinx.coroutines.runBlocking
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ApkExportWorkerInstrumentedTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun missingSourcePathReturnsActionableFailure() = runBlocking {
        val worker = TestListenableWorkerBuilder<ApkExportWorker>(context)
            .setInputData(
                workDataOf(
                    ApkExportWorker.KEY_PACKAGE to "com.example.clone",
                    ApkExportWorker.KEY_LABEL to "Clone"
                )
            )
            .build()

        val result = worker.doWork()

        assertFalse("Missing source must not succeed", result is ListenableWorker.Result.Success)
        assertEquals(
            "Source APK path is missing.",
            result.outputData.getString(ApkExportWorker.KEY_ERROR)
        )
    }

    @Test
    fun emptySourceFileReturnsActionableFailure() = runBlocking {
        val emptySource = File(context.cacheDir, "empty-worker-source.apk").apply {
            writeBytes(byteArrayOf())
        }
        try {
            val worker = TestListenableWorkerBuilder<ApkExportWorker>(context)
                .setInputData(
                    workDataOf(
                        ApkExportWorker.KEY_INPUT_PATH to emptySource.absolutePath,
                        ApkExportWorker.KEY_PACKAGE to "com.example.clone",
                        ApkExportWorker.KEY_LABEL to "Clone"
                    )
                )
                .build()

            val result = worker.doWork()

            assertFalse("Empty source must not succeed", result is ListenableWorker.Result.Success)
            assertEquals(
                "Source APK is missing or empty.",
                result.outputData.getString(ApkExportWorker.KEY_ERROR)
            )
        } finally {
            emptySource.delete()
        }
    }
}
