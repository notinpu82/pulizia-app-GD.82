package it.pulizia.app

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppInfo(
    val name: String,
    val pkg: String,
    val icon: ImageBitmap?,
    val apkSize: Long,
    val installed: Long,
    val updated: Long,
    val system: Boolean,
    val installer: String?
)

class MainActivity : ComponentActivity() {
    private val refresh = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainScreen(refresh.intValue)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh.intValue++
    }
}

@Composable
fun MainScreen(refreshKey: Int) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("App", "Cartelle", "Antivirus", "Batteria", "DNS", "VPN")
    val icons = listOf(
        Icons.Filled.Apps,
        Icons.Filled.Folder,
        Icons.Filled.Security,
        Icons.Filled.BatteryFull,
        Icons.Filled.Dns,
        Icons.Filled.VpnKey
    )
    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(icons[i], contentDescription = t) },
                        label = {
                            Text(
                                t,
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> AppsScreen(refreshKey)
                1 -> FoldersScreen(refreshKey)
                2 -> AntivirusScreen(refreshKey)
                3 -> BatteriaScreen(refreshKey)
                4 -> DnsScreen(refreshKey)
                else -> VpnScreen(refreshKey)
            }
        }
    }
}

@Composable
fun AppsScreen(refreshKey: Int) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    var showSystem by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<AppInfo?>(null) }

    LaunchedEffect(refreshKey) {
        apps = withContext(Dispatchers.IO) { loadApps(context) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text(
            "App installate",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Cerca") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = showSystem, onCheckedChange = { showSystem = it })
            Text("Mostra anche le app di sistema")
        }
        val list = apps
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val shown = list.filter {
                (showSystem || !it.system) &&
                    (query.isBlank() || it.name.contains(query, true) || it.pkg.contains(query, true))
            }
            Text(
                "${shown.size} app · ${formatSize(shown.sumOf { it.apkSize })}",
                style = MaterialTheme.typography.bodySmall
            )
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.pkg }) { app ->
                    AppRow(app) { selected = app }
                }
            }
        }
    }
    selected?.let { app -> AppDialog(app, onDismiss = { selected = null }) }
}

@Composable
fun AppRow(app: AppInfo, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val icon = app.icon
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(40.dp))
        } else {
            Icon(Icons.Filled.Android, contentDescription = null, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                app.pkg,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(formatSize(app.apkSize), style = MaterialTheme.typography.bodySmall)
    }
    HorizontalDivider()
}

@Composable
fun AppDialog(app: AppInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(app.name) },
        text = {
            Column {
                Text("Pacchetto: ${app.pkg}")
                Text("Dimensione APK: ${formatSize(app.apkSize)}")
                Text("Installata: ${formatDate(app.installed)}")
                Text("Aggiornata: ${formatDate(app.updated)}")
                Text("Provenienza: ${installerName(app.installer)}")
                if (app.system) Text("App di sistema")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}")))
                onDismiss()
            }) { Text("Disinstalla") }
        },
        dismissButton = {
            TextButton(onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pkg}"))
                )
                onDismiss()
            }) { Text("Impostazioni") }
        }
    )
}

fun loadApps(context: Context): List<AppInfo> {
    val pm = context.packageManager
    val packages = if (Build.VERSION.SDK_INT >= 33) {
        pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
    } else {
        pm.getInstalledPackages(0)
    }
    return packages.mapNotNull { p ->
        val ai: ApplicationInfo = p.applicationInfo ?: return@mapNotNull null
        val installer = try {
            if (Build.VERSION.SDK_INT >= 30) {
                pm.getInstallSourceInfo(p.packageName).installingPackageName
            } else {
                pm.getInstallerPackageName(p.packageName)
            }
        } catch (e: Exception) {
            null
        }
        val icon = try {
            pm.getApplicationIcon(ai).toBitmap(96, 96).asImageBitmap()
        } catch (e: Exception) {
            null
        }
        val base = File(ai.sourceDir ?: "").length()
        val splits = ai.splitSourceDirs?.sumOf { File(it).length() } ?: 0L
        AppInfo(
            name = pm.getApplicationLabel(ai).toString(),
            pkg = p.packageName,
            icon = icon,
            apkSize = base + splits,
            installed = p.firstInstallTime,
            updated = p.lastUpdateTime,
            system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            installer = installer
        )
    }.sortedBy { it.name.lowercase() }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.ITALY, "%.2f GB", bytes / 1073741824.0)
    bytes >= 1L shl 20 -> String.format(Locale.ITALY, "%.1f MB", bytes / 1048576.0)
    bytes >= 1L shl 10 -> String.format(Locale.ITALY, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

fun formatDate(t: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY).format(Date(t))

fun installerName(i: String?): String = when (i) {
    "com.android.vending" -> "Play Store"
    "com.xiaomi.market", "com.xiaomi.mipicks" -> "GetApps (Xiaomi)"
    "com.xiaomi.discover" -> "Aggiornamenti di sistema Xiaomi"
    "com.google.android.packageinstaller",
    "com.android.packageinstaller",
    "com.miui.packageinstaller" -> "Installata da file APK"
    null -> "Sconosciuta / preinstallata"
    else -> i
}
