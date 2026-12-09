package com.prosigma.appcloner

import android.Manifest
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Observer
import androidx.lifecycle.lifecycleScope
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class ApkDetails(
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int?,
    val targetSdk: Int?,
    val sourceFile: File
)

class MainActivity : ComponentActivity() {
    private val workState = mutableStateOf<WorkInfo?>(null)
    private var pendingSavePath: String? = null
    private var workObserver: Observer<WorkInfo?>? = null
    private var observedWorkId: UUID? = null
    private val workManager by lazy { WorkManager.getInstance(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val savedWorkId = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getString(KEY_WORK_ID, null)?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        savedWorkId?.let { observeWork(it) }

        setContent {
            MaterialTheme {
                var details by remember { mutableStateOf(restoreApkDetails()) }
                var error by remember { mutableStateOf<String?>(null) }
                var lastSavePromptWorkId by remember { mutableStateOf<String?>(null) }
                var savedMessage by remember { mutableStateOf<String?>(null) }
                val savedPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                var newLabel by remember { mutableStateOf(savedPrefs.getString(KEY_LABEL, details?.label).orEmpty()) }
                var newPackage by remember { mutableStateOf(savedPrefs.getString(KEY_PACKAGE, details?.packageName).orEmpty()) }
                val info by workState
                val busy = info?.state == WorkInfo.State.ENQUEUED ||
                    info?.state == WorkInfo.State.RUNNING ||
                    info?.state == WorkInfo.State.BLOCKED
                val outputPath = info?.outputData?.getString(ApkExportWorker.KEY_OUTPUT_PATH)
                val outputReady = info?.state == WorkInfo.State.SUCCEEDED &&
                    !outputPath.isNullOrBlank() && File(outputPath).isFile

                val savePicker = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
                ) { uri: Uri? ->
                    val path = pendingSavePath
                    pendingSavePath = null
                    if (uri != null && !path.isNullOrBlank()) {
                        savedMessage = null
                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    File(path).inputStream().buffered().use { input ->
                                        val output = contentResolver.openOutputStream(uri, "w")
                                            ?: error("Android could not open the selected save location.")
                                        output.buffered().use { stream -> input.copyTo(stream, 1024 * 1024) }
                                    }
                                }
                                savedMessage = "APK saved successfully."
                                error = null
                            } catch (e: Exception) {
                                error = "Save failed: " + (e.message ?: "Could not write the APK.")
                                savedMessage = null
                            }
                        }
                    }
                }

                val enqueueExport: () -> Unit = {
                    details?.let { apk ->
                        error = null
                        val input = Data.Builder()
                            .putString(ApkExportWorker.KEY_INPUT_PATH, apk.sourceFile.absolutePath)
                            .putString(ApkExportWorker.KEY_PACKAGE, newPackage.trim())
                            .putString(ApkExportWorker.KEY_LABEL, newLabel.trim())
                            .build()
                        val request = OneTimeWorkRequestBuilder<ApkExportWorker>()
                            .setInputData(input)
                            .build()
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                            .putString(KEY_WORK_ID, request.id.toString()).apply()
                        observeWork(request.id)
                        workManager.enqueue(request)
                    }
                }
                val notificationPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { enqueueExport() }

                LaunchedEffect(info?.id, info?.state, outputReady) {
                    val workId = info?.id?.toString()
                    if (outputReady && !workId.isNullOrBlank() && lastSavePromptWorkId != workId) {
                        lastSavePromptWorkId = workId
                        pendingSavePath = outputPath
                        savePicker.launch("app-clone-signed.apk")
                    }
                }

                val openPicker = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri: Uri? ->
                    if (uri != null) {
                        try {
                            val apk = readApkInfo(uri)
                            details = apk
                            newLabel = apk.label
                            newPackage = apk.packageName
                            saveForm(apk.label, apk.packageName)
                            error = null
                            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(KEY_WORK_ID, null)
                                ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                                ?.let { workManager.cancelWorkById(it) }
                            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().remove(KEY_WORK_ID).apply()
                            clearWorkObserver()
                            workState.value = null
                        } catch (e: Exception) {
                            details = null
                            error = e.message ?: "Could not read this APK."
                        }
                    }
                }

                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("App Cloner", style = MaterialTheme.typography.headlineLarge)
                        Text("Import an APK, inspect it, and export a separately signed copy.")
                        Button(
                            onClick = { openPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
                            enabled = !busy
                        ) { Text("Select APK") }

                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        savedMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                        details?.let { apk ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("APK details", style = MaterialTheme.typography.titleLarge)
                                    DetailLine("App name", apk.label)
                                    DetailLine("Package ID", apk.packageName)
                                    DetailLine("Version", "${apk.versionName} (${apk.versionCode})")
                                    DetailLine("Minimum SDK", apk.minSdk?.toString() ?: "Unknown")
                                    DetailLine("Target SDK", apk.targetSdk?.toString() ?: "Unknown")
                                }
                            }
                            Text("Proposed identity", style = MaterialTheme.typography.titleLarge)
                            OutlinedTextField(newLabel, { newLabel = it; saveForm(newLabel, newPackage) },
                                label = { Text("New app name") }, modifier = Modifier.fillMaxWidth(),
                                singleLine = true, enabled = !busy)
                            OutlinedTextField(newPackage, { newPackage = it; saveForm(newLabel, newPackage) },
                                label = { Text("New package ID") }, modifier = Modifier.fillMaxWidth(),
                                singleLine = true, enabled = !busy)
                            Text(
                                "The package rename updates matching DEX class/type references. Arbitrary strings, native libraries, and app-specific identifiers are not rewritten automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Button(
                                onClick = {
                                    if (outputReady) {
                                        pendingSavePath = outputPath
                                        savePicker.launch("${safeName(apk.label)}-signed.apk")
                                    } else if (Build.VERSION.SDK_INT >= 33 &&
                                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        enqueueExport()
                                    }
                                },
                                enabled = !busy && (outputReady || details != null),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(when {
                                    busy -> "Processing in background…"
                                    outputReady -> "Save exported APK"
                                    else -> "Start background export"
                                })
                            }
                        }

                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Status", style = MaterialTheme.typography.titleMedium)
                                Text(when (info?.state) {
                                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> "Waiting for background processing."
                                    WorkInfo.State.RUNNING -> info?.progress?.getString(ApkExportWorker.KEY_STAGE)
                                        ?: "Rebuilding APK in background. You can leave this screen."
                                    WorkInfo.State.SUCCEEDED -> if (outputReady) "APK is ready. The save dialog should open automatically." else "Export finished, but its output file is unavailable."
                                    WorkInfo.State.FAILED -> info?.outputData?.getString(ApkExportWorker.KEY_ERROR) ?: "Export failed."
                                    WorkInfo.State.CANCELLED -> "Export cancelled."
                                    else -> "Select an APK to begin."
                                })
                                if (outputReady) {
                                    Button(
                                        onClick = {
                                            pendingSavePath = outputPath
                                            savePicker.launch("app-clone-signed.apk")
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Save APK again") }
                                }
                                Text(
                                    "The export runs as a foreground background task with a notification. Your selected APK and settings are saved so they can be restored after the app is reopened. Android may still stop work if the app is force-stopped or the device is shut down.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "The new signature is not the original developer's signature. Apps that depend on original signing certificates or app-specific identifiers may not work. Only modify APKs you own or are authorized to change.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun observeWork(id: UUID) {
        clearWorkObserver()
        val liveData = workManager.getWorkInfoByIdLiveData(id)
        val observer = Observer<WorkInfo?> { info -> workState.value = info }
        workObserver = observer
        observedWorkId = id
        liveData.observe(this, observer)
    }

    private fun clearWorkObserver() {
        val observer = workObserver ?: return
        observedWorkId?.let { id ->
            workManager.getWorkInfoByIdLiveData(id).removeObserver(observer)
        }
        workObserver = null
        observedWorkId = null
    }

    private fun saveForm(label: String, packageName: String) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putString(KEY_LABEL, label)
            .putString(KEY_PACKAGE, packageName)
            .apply()
    }

    private fun restoreApkDetails(): ApkDetails? {
        val file = File(filesDir, SOURCE_APK_NAME)
        if (!file.isFile || file.length() == 0L) return null
        return try { inspectApkFile(file) } catch (_: Exception) { null }
    }

    private fun readApkInfo(uri: Uri): ApkDetails {
        val file = File(filesDir, SOURCE_APK_NAME)
        val temp = File(filesDir, "source-import.tmp")
        try {
            contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Cannot open the selected APK." }
                temp.outputStream().buffered().use { output -> input.copyTo(output, 1024 * 1024) }
            }
            check(temp.renameTo(file) || temp.copyTo(file, overwrite = true).exists()) {
                "Could not save the selected APK."
            }
            temp.delete()
            return inspectApkFile(file)
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private fun inspectApkFile(file: File): ApkDetails {
        val info: PackageInfo = if (Build.VERSION.SDK_INT >= 33) {
            packageManager.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong())
            )
        } else {
            packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_ACTIVITIES)
        } ?: error("The selected file is not a readable APK.")
        val appInfo = info.applicationInfo ?: error("This APK has no application metadata.")
        appInfo.sourceDir = file.absolutePath
        appInfo.publicSourceDir = file.absolutePath
        val label = packageManager.getApplicationLabel(appInfo).toString()
        val version = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val details = ApkDetails(
            label, info.packageName ?: "Unknown", info.versionName ?: "Unknown", version,
            appInfo.minSdkVersion.takeIf { it > 0 }, appInfo.targetSdkVersion.takeIf { it > 0 }, file
        )
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_LABEL, prefs.getString(KEY_LABEL, label) ?: label)
            .putString(KEY_PACKAGE, prefs.getString(KEY_PACKAGE, details.packageName) ?: details.packageName)
            .apply()
        return details
    }

    companion object {
        const val EXPORT_WORK_NAME = "app-cloner-export"
        private const val PREFS_NAME = "app_cloner_state"
        private const val SOURCE_APK_NAME = "selected-source.apk"
        private const val KEY_LABEL = "new_label"
        private const val KEY_PACKAGE = "new_package"
        private const val KEY_WORK_ID = "active_export_work_id"
    }
}

private fun safeName(name: String): String =
    name.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').ifBlank { "app" }

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
