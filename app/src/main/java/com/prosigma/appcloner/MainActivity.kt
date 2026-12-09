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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class ApkDetails(
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int?,
    val targetSdk: Int?
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var details by remember { mutableStateOf<ApkDetails?>(null) }
                var error by remember { mutableStateOf<String?>(null) }
                var newLabel by remember { mutableStateOf("") }
                var newPackage by remember { mutableStateOf("") }

                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                    if (uri != null) {
                        try {
                            contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        } catch (_: SecurityException) { }
                        try {
                            val info = readApkInfo(uri)
                            details = info
                            newLabel = info.label
                            newPackage = info.packageName
                            error = null
                        } catch (e: Exception) {
                            details = null
                            error = e.message ?: "Could not read this APK."
                        }
                    }
                }

                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("App Cloner", style = MaterialTheme.typography.headlineLarge)
                        Text("Import an APK to inspect its identity and prepare a separate app profile.")
                        Button(onClick = { picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) }) {
                            Text("Select APK")
                        }
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        details?.let { apk ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("APK details", style = MaterialTheme.typography.titleLarge)
                                    DetailLine("Current app name", apk.label)
                                    DetailLine("Package ID", apk.packageName)
                                    DetailLine("Version", "${apk.versionName} (${apk.versionCode})")
                                    DetailLine("Minimum SDK", apk.minSdk?.toString() ?: "Unknown")
                                    DetailLine("Target SDK", apk.targetSdk?.toString() ?: "Unknown")
                                }
                            }
                            Text("Proposed identity", style = MaterialTheme.typography.titleLarge)
                            OutlinedTextField(value = newLabel, onValueChange = { newLabel = it }, label = { Text("New app name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(value = newPackage, onValueChange = { newPackage = it }, label = { Text("New package ID") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Text("These fields are a draft only. APK rebuilding, resource rewriting, signing, and export are not implemented in this version.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Status", style = MaterialTheme.typography.titleMedium)
                                Text("Local APK inspection is available. Export is not available yet.")
                                Text("Only modify APKs you own or are authorized to change. This app does not bypass signature, licensing, or integrity checks.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun readApkInfo(uri: Uri): ApkDetails {
        val path = cacheDir.resolve("selected-" + System.currentTimeMillis() + ".apk")
        contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Cannot open the selected APK." }
            path.outputStream().use { output -> input.copyTo(output) }
        }
        try {
            val info: PackageInfo = if (Build.VERSION.SDK_INT >= 33) {
                packageManager.getPackageArchiveInfo(
                    path.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong())
                )
            } else {
                packageManager.getPackageArchiveInfo(path.absolutePath, PackageManager.GET_ACTIVITIES)
            } ?: throw IllegalArgumentException("The selected file is not a readable APK.")
            val appInfo = info.applicationInfo ?: throw IllegalArgumentException("This APK has no application metadata.")
            appInfo.sourceDir = path.absolutePath
            appInfo.publicSourceDir = path.absolutePath
            val label = packageManager.getApplicationLabel(appInfo).toString()
            val versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            return ApkDetails(label, info.packageName ?: "Unknown", info.versionName ?: "Unknown", versionCode,
                appInfo.minSdkVersion.takeIf { it > 0 }, appInfo.targetSdkVersion.takeIf { it > 0 })
        } finally {
            path.delete()
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
