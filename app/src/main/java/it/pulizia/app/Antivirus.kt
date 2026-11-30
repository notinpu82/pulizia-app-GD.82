package it.pulizia.app

import android.content.Intent
import android.net.Uri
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
            val nota = x.nota
            if (nota != null) {
                Text("ℹ $nota", style = MaterialTheme.typography.bodySmall)
            }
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
                val nota = x.nota
                if (nota != null) Text("ℹ $nota")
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
