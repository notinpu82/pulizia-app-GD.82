package it.pulizia.app

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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

@Composable
fun VpnScreen(refreshKey: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var haConfig by remember { mutableStateOf(Vpn.haConfig(context)) }
    var connessa by remember { mutableStateOf(false) }
    var scelte by remember { mutableStateOf(Vpn.appScelte(context)) }
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    var query by remember { mutableStateOf("") }
    var messaggio by remember { mutableStateOf<String?>(null) }
    var lavoro by remember { mutableStateOf(false) }

    fun connetti() {
        lavoro = true
        scope.launch {
            val errore = withContext(Dispatchers.IO) {
                try {
                    Vpn.connetti(context)
                    null
                } catch (e: Exception) {
                    e.message ?: e.toString()
                }
            }
            connessa = withContext(Dispatchers.IO) { Vpn.attiva(context) }
            messaggio = if (errore == null) "VPN connessa ✅" else "Errore: $errore"
            lavoro = false
        }
    }

    fun disconnetti() {
        lavoro = true
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    Vpn.disconnetti(context)
                } catch (e: Exception) {
                }
            }
            connessa = false
            messaggio = "VPN spenta"
            lavoro = false
        }
    }

    val permessoVpn = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { r ->
        if (r.resultCode == Activity.RESULT_OK) connetti() else messaggio = "Permesso VPN negato"
    }

    val scegliFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val testo = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.use { it.readText() } ?: ""
                Vpn.salvaConfig(context, testo)
                haConfig = true
                messaggio = "File importato ✅ Server: ${Vpn.server(context)}"
            } catch (e: Exception) {
                messaggio = "File non valido: ${e.message}"
            }
        }
    }

    LaunchedEffect(refreshKey) {
        connessa = withContext(Dispatchers.IO) { Vpn.attiva(context) }
        if (apps == null) {
            apps = withContext(Dispatchers.IO) {
                loadApps(context).filter {
                    it.pkg != context.packageName &&
                        context.packageManager.getLaunchIntentForPackage(it.pkg) != null
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text(
            "VPN",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
        )

        if (!haConfig) {
            Text(
                "Importa il file .conf scaricato da Proton VPN (cartella Download).",
                style = MaterialTheme.typography.bodyMedium
            )
            Button(
                onClick = { scegliFile.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            ) { Text("Importa file .conf") }
        } else {
            Text(
                if (connessa) "🟢 Connessa" else "⚪ Spenta",
                fontWeight = FontWeight.Bold,
                color = if (connessa) Color(0xFFB9F6CA) else Color.Unspecified
            )
            Text("Server: ${Vpn.server(context)}", style = MaterialTheme.typography.bodySmall)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    enabled = !lavoro,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (connessa) {
                            disconnetti()
                        } else if (scelte.isEmpty()) {
                            messaggio = "Spunta almeno un'app qui sotto."
                        } else {
                            val richiesta = VpnService.prepare(context)
                            if (richiesta != null) permessoVpn.launch(richiesta) else connetti()
                        }
                    }
                ) { Text(if (connessa) "Disconnetti" else "Connetti") }
                OutlinedButton(
                    enabled = !lavoro && !connessa,
                    onClick = { scegliFile.launch(arrayOf("*/*")) }
                ) { Text("Cambia file") }
            }
            if (lavoro) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        messaggio?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
        }

        Text(
            "App che passano dalla VPN (${scelte.size} scelte):",
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            "Se cambi le app con la VPN accesa, premi Disconnetti e poi Connetti.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(bottom = 4.dp)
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
                            Vpn.salvaApp(context, scelte)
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
