package com.prosigma.appcloner

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.util.UUID

class ApkExportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sourcePath = inputData.getString(KEY_INPUT_PATH)
            ?: return failure("Source APK path is missing.")
        val packageName = inputData.getString(KEY_PACKAGE)
            ?: return failure("New package ID is missing.")
        val label = inputData.getString(KEY_LABEL)
            ?: return failure("New app name is missing.")
        val source = File(sourcePath)
        if (!source.isFile || source.length() == 0L) return failure("Source APK is missing or empty.")

        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            notificationManager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "APK export", NotificationManager.IMPORTANCE_LOW)
            )
        }

        return try {
            setForeground(createForegroundInfo("Rebuilding APK…"))
            setProgress(workDataOf(KEY_STAGE to "Rebuilding APK…"))
            require(ApkPackageRewriter.isValidPackageName(packageName)) {
                "Enter a valid package ID, such as com.example.clone."
            }
            require(label.isNotBlank()) { "App name cannot be empty." }

            val rebuilt = File(applicationContext.cacheDir, "rebuilt-${UUID.randomUUID()}.apk")
            try {
                ApkPackageRewriter.rewrite(source, rebuilt, packageName, label)
                setProgress(workDataOf(KEY_STAGE to "Signing and verifying APK…"))
                setForeground(createForegroundInfo("Signing and verifying APK…"))
                val signed = ApkExportSigner.signAndVerify(applicationContext, rebuilt)
                try {
                    val outputDir = File(applicationContext.filesDir, "exports").apply { mkdirs() }
                    val output = File(outputDir, "app-clone-${UUID.randomUUID()}.apk")
                    signed.inputStream().buffered().use { input ->
                        output.outputStream().buffered().use { stream -> input.copyTo(stream, 1024 * 1024) }
                    }
                    check(output.isFile && output.length() > 0L) { "Could not persist the exported APK." }
                    Result.success(workDataOf(KEY_OUTPUT_PATH to output.absolutePath))
                } finally {
                    signed.delete()
                }
            } finally {
                rebuilt.delete()
            }
        } catch (e: Exception) {
            failure(e.message ?: "APK export failed.")
        }
    }

    private fun failure(message: String): Result =
        Result.failure(workDataOf(KEY_ERROR to message))

    private fun createForegroundInfo(message: String): ForegroundInfo {
        val notification: Notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(applicationContext, CHANNEL_ID)
                .setContentTitle("App Cloner")
                .setContentText(message)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(applicationContext)
                .setContentTitle("App Cloner")
                .setContentText(message)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true)
                .build()
        }
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_INPUT_PATH = "input_path"
        const val KEY_PACKAGE = "package_name"
        const val KEY_LABEL = "app_label"
        const val KEY_STAGE = "stage"
        const val KEY_ERROR = "error"
        const val KEY_OUTPUT_PATH = "output_path"
        private const val CHANNEL_ID = "apk_export_channel"
        private const val NOTIFICATION_ID = 4107
    }
}
