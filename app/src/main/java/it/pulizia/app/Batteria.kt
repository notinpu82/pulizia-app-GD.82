package it.pulizia.app

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun coloreBatteria(p: Int): Color = when {
    p >= 6 -> Color(0xFFFF8A80)
    p >= 3 -> Color(0xFFFFD180)
    else -> Color(0xFFB9F6CA)
}

@Composable
fun BatteriaScreen(refreshKey: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var giorni by remember { mutableIntStateOf(1) }
    var risultati by remember { mutableStateOf<List<Consumo>?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    var scelta by remember { mutableStateOf<Consumo?>(null) }
    var permesso by remember { mutableStateOf(Dns.puoLeggereApp(context)) }

    LaunchedEffect(refreshKey) {
        permesso = Dns.puoLeggereApp(context)
    }

    fun scansiona() {
        inCorso = true
        scope.launch {
            risultati = withContext(Dispatchers.IO) { analizzaBatteria(context, giorni) }
            inCorso = false
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text(
            "Batteria",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
        )
        Text(
            "App che lavorano quando non le usi. Sono stime basate sull'attività, non consumi esatti.",
            style = MaterialTheme.typography.bodySmall
        )

        if (!permesso) {
            Text(
                "Serve il permesso \"Accesso ai dati di utilizzo\".",
                color = Color(0xFFFFD180),
                modifier = Modifier.padding(top = 8.dp)
            )
            Button(
                onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            ) { Text("Dai il permesso") }
            return@Column
        }

        Row(
            Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(1 to "24 ore", 7 to "7 giorni").forEach { (g, nome) ->
                if (giorni == g) {
                    Button(onClick = { giorni = g }) { Text(nome) }
                } else {
                    OutlinedButton(onClick = { giorni = g }) { Text(nome) }
                }
            }
        }
        Button(
            onClick = { scansiona() },
            enabled = !inCorso,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Scansiona") }
        if (inCorso) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        }

        val r = risultati
        if (r != null) {
            val alti = r.count { it.punti >= 6 }
            val medi = r.count { it.punti in 3..5 }
            Text(
                "${r.size} app attive in sottofondo · $alti consumo alto · $medi medio",
                modifier = Modifier.padding(vertical = 8.dp)
            )
            LazyColumn(Modifier.weight(1f)) {
                if (r.isEmpty()) {
                    item { Text("Nessuna app attiva in sottofondo. 👍", modifier = Modifier.padding(16.dp)) }
                }
                items(r, key = { it.pkg }) { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { scelta = c }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.BatteryAlert,
                            contentDescription = null,
                            tint = coloreBatteria(c.punti),
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.app, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                livelloBatteria(c.punti),
                                color = coloreBatteria(c.punti),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Sottofondo ${durata(c.sottofondoMs)} · Schermo ${durata(c.schermoMs)} · " +
                                    "Dati ${formatSize(c.datiSottofondo)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    scelta?.let { c ->
        AlertDialog(
            onDismissRequest = { scelta = null },
            title = { Text(c.app) },
            text = {
                Column {
                    Text(livelloBatteria(c.punti), color = coloreBatteria(c.punti), fontWeight = FontWeight.Bold)
                    Text(c.pkg, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    if (c.motivi.isEmpty()) Text("Attività in sottofondo bassa.")
                    c.motivi.forEach { Text("• $it") }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Per limitarla: nella pagina dell'app tocca Batteria e scegli una modalità con restrizioni.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${c.pkg}")
                        )
                    )
                    scelta = null
                }) { Text("Apri impostazioni app") }
            },
            dismissButton = {
                TextButton(onClick = { scelta = null }) { Text("Chiudi") }
            }
        )
    }
}
