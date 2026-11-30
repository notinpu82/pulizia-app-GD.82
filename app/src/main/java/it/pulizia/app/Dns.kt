package it.pulizia.app

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

@Composable
fun DnsScreen(refreshKey: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shizuku by remember { mutableStateOf(false) }
    var shizukuOk by remember { mutableStateOf(false) }
    var scrivere by remember { mutableStateOf(false) }
    var leggere by remember { mutableStateOf(false) }
    var attivo by remember { mutableStateOf(Dns.attivo(context)) }
    var scelte by remember { mutableStateOf(Dns.appScelte(context)) }
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    var query by remember { mutableStateOf("") }
    var messaggio by remember { mutableStateOf<String?>(null) }
    var modo by remember { mutableStateOf("") }
    var aggiorna by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey, aggiorna) {
        shizuku = Dns.shizukuPronto()
        shizukuOk = shizuku && Dns.shizukuAutorizzato()
        scrivere = Dns.puoScrivere(context)
        leggere = Dns.puoLeggereApp(context)
        modo = Dns.descrizione(context)
        if (apps == null) {
            apps = withContext(Dispatchers.IO) {
                loadApps(context).filter {
                    it.pkg != context.packageName &&
                        context.packageManager.getLaunchIntentForPackage(it.pkg) != null
                }
            }
        }
    }

    val pronto = scrivere && leggere

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text(
            "DNS per app",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
        )
        Text("DNS privato adesso: $modo", style = MaterialTheme.typography.bodyMedium)

        if (modo == "Spento" && !Dns.haNormale(context)) {
            Text(
                "⚠ Il DNS privato è spento. Prima impostalo in Impostazioni → " +
                    "Connessione e condivisione → DNS privato.",
                color = Color(0xFFFFD180),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (!pronto) {
            Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Configurazione (una volta sola)", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text((if (shizuku) "✅" else "❌") + " Shizuku in esecuzione")
                    Text((if (shizukuOk) "✅" else "❌") + " Shizuku autorizzato")
                    Text((if (scrivere) "✅" else "❌") + " Permesso di cambiare il DNS")
                    Text((if (leggere) "✅" else "❌") + " Permesso di vedere l'app aperta")
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        when {
                            !shizuku -> messaggio = "Apri Shizuku e avvialo con il Debug wireless."
                            !shizukuOk -> try {
                                Shizuku.requestPermission(1)
                            } catch (e: Exception) {
                                messaggio = "Errore: ${e.message}"
                            }
                            else -> scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    try {
                                        Dns.concediPermessi(context)
                                    } catch (e: Exception) {
                                        false
                                    }
                                }
                                messaggio = if (ok) {
                                    "Permessi concessi! Da ora Shizuku non serve più."
                                } else {
                                    "Non riuscito: controlla che \"Debug USB (Impostazioni di sicurezza)\" sia attivo."
                                }
                                aggiorna++
                            }
                        }
                    }) {
                        Text(if (shizuku && !shizukuOk) "Autorizza in Shizuku" else "Concedi i permessi")
                    }
                    messaggio?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Attiva DNS per app", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Switch(checked = attivo, onCheckedChange = { v ->
                    attivo = v
                    Dns.setAttivo(context, v)
                    if (v) {
                        Dns.memorizzaNormale(context)
                        DnsService.avvia(context)
                    } else {
                        DnsService.ferma(context)
                    }
                    aggiorna++
                })
            }
            TextButton(onClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            }) {
                Text("Batteria e avvio automatico (consigliato su Xiaomi)")
            }
        }

        Text(
            "Spunta le app che vogliono il DNS privato SPENTO (${scelte.size} scelte):",
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Cerca") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        val l = apps
        if (l == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val mostrate = l.filter { query.isBlank() || it.name.contains(query, true) }
            LazyColumn(Modifier.weight(1f)) {
                items(mostrate, key = { it.pkg }) { app ->
                    val sel = app.pkg in scelte
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            scelte = if (sel) scelte - app.pkg else scelte + app.pkg
                            Dns.salvaApp(context, scelte)
                        }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val icon = app.icon
                        if (icon != null) {
                            Image(icon, contentDescription = null, modifier = Modifier.size(36.dp))
                        } else {
                            Icon(Icons.Filled.Android, contentDescription = null, modifier = Modifier.size(36.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            app.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Checkbox(checked = sel, onCheckedChange = null)
                    }
                }
            }
        }
    }
}
