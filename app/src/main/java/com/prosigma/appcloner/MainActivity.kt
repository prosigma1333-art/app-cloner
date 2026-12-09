package com.prosigma.appcloner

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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    private var pendingExport: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var details by remember { mutableStateOf<ApkDetails?>(null) }
                var error by remember { mutableStateOf<String?>(null) }
                var status by remember { mutableStateOf("Select an APK to begin.") }
                var busy by remember { mutableStateOf(false) }
                var newLabel by remember { mutableStateOf("") }
                var newPackage by remember { mutableStateOf("") }

                val savePicker = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
                ) { uri: Uri? ->
                    val file = pendingExport
                    if (uri != null && file != null) {
                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    contentResolver.openOutputStream(uri, "wt").use { out ->
                                        requireNotNull(out) { "Cannot open the export destination." }
                                        file.inputStream().use { it.copyTo(out) }
                                    }
                                }
                                status = "APK exported. Its signature passed verification."
                            } catch (e: Exception) {
                                error = e.message ?: "Could not save the APK."
                                status = "Export failed."
                            } finally {
                                file.delete()
                                pendingExport = null
                                busy = false
                            }
                        }
                    } else {
                        file?.delete()
                        pendingExport = null
                        busy = false
                        status = "Export cancelled."
                    }
                }

                val openPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                    if (uri != null) {
                        try {
                            val apk = readApkInfo(uri)
                            details = apk
                            newLabel = apk.label
                            newPackage = apk.packageName
                            error = null
                            status = "APK loaded."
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
                        Button(onClick = { openPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) }, enabled = !busy) {
                            Text("Select APK")
                        }
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
                            OutlinedTextField(newLabel, { newLabel = it }, label = { Text("New app name") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
                            OutlinedTextField(newPackage, { newPackage = it }, label = { Text("New package ID") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
                            Text("The package rename also updates matching DEX class/type references. Arbitrary package strings, native libraries, and app-specific identifiers are not rewritten automatically.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                            Button(
                                onClick = {
                                    busy = true
                                    error = null
                                    status = "Rebuilding APK with the new identity…"
                                    lifecycleScope.launch {
                                        try {
                                            val signed = withContext(Dispatchers.IO) {
                                                require(ApkPackageRewriter.isValidPackageName(newPackage.trim())) {
                                                    "Enter a valid package ID, such as com.example.clone."
                                                }
                                                require(newLabel.isNotBlank()) { "App name cannot be empty." }
                                                val rebuilt = cacheDir.resolve("rebuilt-" + System.currentTimeMillis() + ".apk")
                                                try {
                                                    ApkPackageRewriter.rewrite(apk.sourceFile, rebuilt, newPackage.trim(), newLabel.trim())
                                                    ApkExportSigner.signAndVerify(this@MainActivity, rebuilt)
                                                } finally {
                                                    rebuilt.delete()
                                                }
                                            }
                                            pendingExport = signed
                                            status = "Signature verified. Select a save location."
                                            savePicker.launch("${safeName(apk.label)}-signed.apk")
                                        } catch (e: Exception) {
                                            error = e.message ?: "Signing failed."
                                            status = "Signing failed."
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (busy) "Processing…" else "Sign & Export APK")
                            }
                        }
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Status", style = MaterialTheme.typography.titleMedium)
                                Text(status)
                                Text("The app rewrites the manifest, resource table, and matching DEX class/type references, then signs the result with a private local key. It does not rewrite arbitrary strings, native libraries, or app-specific identifiers. The new signature is not the original developer's signature. Apps that depend on those values or check the original signer may not work. Only modify APKs you own or are authorized to change.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun readApkInfo(uri: Uri): ApkDetails {
        val file = cacheDir.resolve("selected-${System.currentTimeMillis()}.apk")
        contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Cannot open the selected APK." }
            file.outputStream().use { output -> input.copyTo(output) }
        }
        try {
            val info: PackageInfo = if (Build.VERSION.SDK_INT >= 33) {
                packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong()))
            } else {
                packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_ACTIVITIES)
            } ?: error("The selected file is not a readable APK.")
            val appInfo = info.applicationInfo ?: error("This APK has no application metadata.")
            appInfo.sourceDir = file.absolutePath
            appInfo.publicSourceDir = file.absolutePath
            val label = packageManager.getApplicationLabel(appInfo).toString()
            val version = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            return ApkDetails(label, info.packageName ?: "Unknown", info.versionName ?: "Unknown", version,
                appInfo.minSdkVersion.takeIf { it > 0 }, appInfo.targetSdkVersion.takeIf { it > 0 }, file)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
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
