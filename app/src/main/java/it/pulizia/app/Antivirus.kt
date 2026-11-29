package it.pulizia.app

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

data class Rischio(
    val app: String,
    val pkg: String,
    val punti: Int,
    val motivi: List<String>,
    val apk: String
)

val PERMESSI_PERICOLOSI = mapOf(
    "android.permission.READ_SMS" to Pair(3, "Legge gli SMS"),
    "android.permission.RECEIVE_SMS" to Pair(3, "Riceve gli SMS"),
    "android.permission.SEND_SMS" to Pair(3, "Può inviare SMS"),
    "android.permission.READ_CALL_LOG" to Pair(2, "Legge il registro chiamate"),
    "android.permission.REQUEST_INSTALL_PACKAGES" to Pair(2, "Può installare altre app"),
    "android.permission.ACCESS_BACKGROUND_LOCATION" to Pair(2, "Conosce la posizione anche in background"),
    "android.permission.SYSTEM_ALERT_WINDOW" to Pair(1, "Può disegnare sopra le altre app"),
    "android.permission.RECORD_AUDIO" to Pair(1, "Usa il microfono"),
    "android.permission.CAMERA" to Pair(1, "Usa la fotocamera"),
    "android.permission.READ_CONTACTS" to Pair(1, "Legge i contatti"),
    "android.permission.ACCESS_FINE_LOCATION" to Pair(1, "Conosce la posizione precisa"),
    "android.permission.MANAGE_EXTERNAL_STORAGE" to Pair(1, "Accesso a tutti i file")
)

fun livello(p: Int): Pair<String, Color> = when {
    p >= 9 -> "Rischio alto" to Color(0xFFFF8A80)
    p >= 6 -> "Rischio medio" to Color(0xFFFFD180)
    else -> "Rischio basso" to Color(0xFFB9F6CA)
}

@Composable
fun AntivirusScreen(refreshKey: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var risultati by remember { mutableStateOf<List<Rischio>?>(null) }
    var apk by remember { mutableStateOf<List<File>>(emptyList()) }
    var inCorso by remember { mutableStateOf(false) }
    var soloSospette by remember { mutableStateOf(true) }
    var scelta by remember { mutableStateOf<Rischio?>(null) }

    fun avvia() {
        inCorso = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { analizza(context) }
            val a = withContext(Dispatchers.IO) {
                if (haAccessoFile()) apkScaricati() else emptyList()
            }
            risultati = r
            apk = a
            inCorso = false
        }
    }

    LaunchedEffect(refreshKey) {
        if (risultati != null && !inCorso) avvia()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text(
            "Antivirus",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
        )
        Button(
            onClick = { avvia() },
            enabled = !inCorso,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (risultati == null) "Avvia scansione" else "Ripeti scansione")
        }
        if (inCorso) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        }
        val r = risultati
        if (r == null) {
            Text(
                "Controlla permessi pericolosi, provenienza delle app, app nascoste, " +
                    "servizi di accessibilità e amministratori del dispositivo. " +
                    "Per ogni app puoi verificare l'impronta del file su VirusTotal.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp)
            )
        } else {
            val alte = r.count { it.punti >= 9 }
            val medie = r.count { it.punti in 6..8 }
            Text(
                "${r.size} app controllate · $alte rischio alto · $medie rischio medio",
                modifier = Modifier.padding(vertical = 8.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = soloSospette, onCheckedChange = { soloSospette = it })
                Text("Mostra solo le app sospette")
            }
            val mostrate = if (soloSospette) r.filter { it.punti >= 6 } else r
            LazyColumn(Modifier.weight(1f)) {
                if (apk.isNotEmpty()) {
                    item {
                        Text(
                            "File APK in Download",
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    items(apk, key = { "apk:" + it.path }) { f ->
                        ApkRow(f) { apk = apk - f }
                    }
                    item {
                        Text(
                            "App installate",
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
                if (mostrate.isEmpty()) {
                    item {
                        Text("Nessuna app sospetta trovata. 👍", modifier = Modifier.padding(16.dp))
                    }
                }
                items(mostrate, key = { it.pkg }) { x ->
                    RischioRow(x) { scelta = x }
                }
            }
        }
    }
    scelta?.let { x -> RischioDialog(x) { scelta = null } }
}

@Composable
fun RischioRow(x: Rischio, onClick: () -> Unit) {
    val (testo, colore) = livello(x.punti)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Shield, contentDescription = null, tint = colore, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(x.app, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "$testo · ${x.motivi.size} segnalazioni",
                color = colore,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
    HorizontalDivider()
}

@Composable
fun RischioDialog(x: Rischio, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var calcolo by remember { mutableStateOf(false) }
    val (testo, colore) = livello(x.punti)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(x.app) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(testo, color = colore, fontWeight = FontWeight.Bold)
                Text(x.pkg, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                if (x.motivi.isEmpty()) Text("Nessuna segnalazione.")
                x.motivi.forEach { Text("• $it") }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    enabled = !calcolo,
                    onClick = {
                        calcolo = true
                        scope.launch {
                            val h = withContext(Dispatchers.IO) {
                                try { sha256(x.apk) } catch (e: Exception) { null }
                            }
                            calcolo = false
                            if (h != null) apriVirusTotal(context, h)
                        }
                    }
                ) {
                    Text(if (calcolo) "Calcolo impronta…" else "Controlla su VirusTotal")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${x.pkg}")))
                onDismiss()
            }) { Text("Disinstalla") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Chiudi") }
        }
    )
}

@Composable
fun ApkRow(f: File, onDeleted: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var calcolo by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.Android,
            contentDescription = null,
            tint = Color(0xFFFFD180),
            modifier = Modifier.size(32.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatSize(f.length()), style = MaterialTheme.typography.bodySmall)
        }
        TextButton(
            enabled = !calcolo,
            onClick = {
                calcolo = true
                scope.launch {
                    val h = withContext(Dispatchers.IO) {
                        try { sha256(f.path) } catch (e: Exception) { null }
                    }
                    calcolo = false
                    if (h != null) apriVirusTotal(context, h)
                }
            }
        ) { Text(if (calcolo) "…" else "VirusTotal") }
        IconButton(onClick = { if (f.delete()) onDeleted() }) {
            Icon(Icons.Filled.Delete, contentDescription = "Cancella")
        }
    }
    HorizontalDivider()
}

fun analizza(context: Context): List<Rischio> {
    val pm = context.packageManager
    val flags = PackageManager.GET_PERMISSIONS
    val pkgs = if (Build.VERSION.SDK_INT >= 33) {
        pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
    } else {
        pm.getInstalledPackages(flags)
    }
    val cr = context.contentResolver
    val accessibilita = (Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
        .split(':').map { it.substringBefore('/') }.toSet()
    val notifiche = (Settings.Secure.getString(cr, "enabled_notification_listeners") ?: "")
        .split(':').map { it.substringBefore('/') }.toSet()
    val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    val admin = dpm.activeAdmins?.map { it.packageName }?.toSet() ?: emptySet()

    val out = mutableListOf<Rischio>()
    for (p in pkgs) {
        val ai = p.applicationInfo ?: continue
        if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
        if (p.packageName == context.packageName) continue
        var punti = 0
        val motivi = mutableListOf<String>()

        val richiesti = p.requestedPermissions ?: emptyArray()
        val stati = p.requestedPermissionsFlags ?: IntArray(0)
        richiesti.forEachIndexed { i, perm ->
            val concesso = i < stati.size && (stati[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            val info = PERMESSI_PERICOLOSI[perm]
            if (concesso && info != null) {
                punti += info.first
                motivi += info.second
            }
        }
        if (p.packageName in accessibilita) {
            punti += 4
            motivi += "Servizio di accessibilità ATTIVO (può leggere lo schermo e premere i tasti)"
        }
        if (p.packageName in notifiche) {
            punti += 2
            motivi += "Legge tutte le notifiche"
        }
        if (p.packageName in admin) {
            punti += 4
            motivi += "È amministratore del dispositivo"
        }
        val inst = try {
            if (Build.VERSION.SDK_INT >= 30) {
                pm.getInstallSourceInfo(p.packageName).installingPackageName
            } else {
                pm.getInstallerPackageName(p.packageName)
            }
        } catch (e: Exception) {
            null
        }
        if (inst != "com.android.vending" && inst != "com.xiaomi.market" && inst != "com.xiaomi.mipicks") {
            punti += 2
            motivi += "Non arriva dal Play Store (${installerName(inst)})"
        }
        if (pm.getLaunchIntentForPackage(p.packageName) == null) {
            punti += 3
            motivi += "Non ha un'icona: è nascosta"
        }
        out += Rischio(pm.getApplicationLabel(ai).toString(), p.packageName, punti, motivi, ai.sourceDir ?: "")
    }
    return out.sortedByDescending { it.punti }
}

fun apkScaricati(): List<File> =
    File(Environment.getExternalStorageDirectory(), "Download")
        .walkTopDown()
        .maxDepth(3)
        .filter { it.isFile && it.name.endsWith(".apk", true) }
        .toList()

fun sha256(path: String): String {
    val md = MessageDigest.getInstance("SHA-256")
    File(path).inputStream().use { input ->
        val buf = ByteArray(65536)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

fun apriVirusTotal(context: Context, hash: String) {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.virustotal.com/gui/file/$hash")))
}
