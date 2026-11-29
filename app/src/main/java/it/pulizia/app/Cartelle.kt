package it.pulizia.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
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
import java.io.File

enum class Stato { RESIDUO, DA_VERIFICARE, IN_USO }

data class Cartella(
    val file: File,
    val dove: String,
    val proprietario: String?,
    val stato: Stato,
    val size: Long
)

val CARTELLE_STANDARD = setOf(
    "android", "dcim", "download", "pictures", "music", "movies", "documents",
    "alarms", "notifications", "ringtones", "podcasts", "audiobooks", "recordings",
    "screenshots", "miui", "lost.dir", ".thumbnails"
)

val PAROLE_COMUNI = setOf(
    "com", "org", "net", "android", "google", "mobile", "apps", "application",
    "xiaomi", "miui", "client", "free", "lite", "main"
)

fun haAccessoFile(): Boolean =
    Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

@Composable
fun FoldersScreen(refreshKey: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var accesso by remember { mutableStateOf(haAccessoFile()) }
    var lista by remember { mutableStateOf<List<Cartella>?>(null) }
    var filtro by remember { mutableIntStateOf(0) }
    var selezionate by remember { mutableStateOf(setOf<String>()) }
    var conferma by remember { mutableStateOf(false) }
    var scansione by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey, scansione) {
        accesso = haAccessoFile()
        if (accesso) {
            lista = withContext(Dispatchers.IO) { scanCartelle(context) }
        }
    }

    if (!accesso) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(16.dp))
            Text("Per controllare le cartelle serve il permesso \"Accesso a tutti i file\".")
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                try {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                } catch (e: Exception) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }) { Text("Dai il permesso") }
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text(
            "Cartelle",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
        )
        val nomi = listOf("Residui", "Da verificare", "Tutte")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            nomi.forEachIndexed { i, n ->
                val pad = PaddingValues(horizontal = 12.dp)
                if (filtro == i) {
                    Button(onClick = { filtro = i }, contentPadding = pad) { Text(n) }
                } else {
                    OutlinedButton(onClick = { filtro = i }, contentPadding = pad) { Text(n) }
                }
            }
        }
        Text(
            "Android 13 blocca Android/data e Android/obb: le controlleremo con Shizuku.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(vertical = 6.dp)
        )
        val l = lista
        if (l == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val mostrate = when (filtro) {
                0 -> l.filter { it.stato == Stato.RESIDUO }
                1 -> l.filter { it.stato == Stato.DA_VERIFICARE }
                else -> l
            }
            val selSize = l.filter { it.file.path in selezionate }.sumOf { it.size }
            Text(
                "${mostrate.size} cartelle · ${formatSize(mostrate.sumOf { it.size })}",
                style = MaterialTheme.typography.bodySmall
            )
            LazyColumn(Modifier.weight(1f)) {
                items(mostrate, key = { it.file.path }) { c ->
                    val sel = c.file.path in selezionate
                    val cambia = {
                        selezionate = if (sel) selezionate - c.file.path else selezionate + c.file.path
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { cambia() }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = sel, onCheckedChange = { cambia() })
                        Column(Modifier.weight(1f)) {
                            Text(
                                c.file.name,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(c.dove, style = MaterialTheme.typography.bodySmall)
                            val testo = when (c.stato) {
                                Stato.RESIDUO -> "App non più installata"
                                Stato.DA_VERIFICARE -> "Nessuna app collegata trovata"
                                Stato.IN_USO -> "Usata da: ${c.proprietario ?: "?"}"
                            }
                            val colore = when (c.stato) {
                                Stato.RESIDUO -> Color(0xFFFF8A80)
                                Stato.DA_VERIFICARE -> Color(0xFFFFD180)
                                Stato.IN_USO -> Color(0xFFB9F6CA)
                            }
                            Text(testo, color = colore, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(formatSize(c.size), style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
            Button(
                onClick = { conferma = true },
                enabled = selezionate.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            ) {
                Text("Cancella selezionate (${selezionate.size} · ${formatSize(selSize)})")
            }
        }
    }

    if (conferma) {
        val inUso = lista.orEmpty().any { it.file.path in selezionate && it.stato == Stato.IN_USO }
        AlertDialog(
            onDismissRequest = { conferma = false },
            title = { Text("Cancellare ${selezionate.size} cartelle?") },
            text = {
                Column {
                    Text("Le cartelle e tutto il loro contenuto verranno eliminati per sempre.")
                    if (inUso) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Attenzione: hai selezionato cartelle di app ancora installate.",
                            color = Color(0xFFFF8A80)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val daCancellare = selezionate.toList()
                    conferma = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            daCancellare.forEach { File(it).deleteRecursively() }
                        }
                        selezionate = emptySet()
                        scansione++
                    }
                }) { Text("Cancella") }
            },
            dismissButton = {
                TextButton(onClick = { conferma = false }) { Text("Annulla") }
            }
        )
    }
}

fun scanCartelle(context: Context): List<Cartella> {
    val pm = context.packageManager
    val installed = pm.getInstalledApplications(0)
    val pkgSet = installed.map { it.packageName }.toSet()
    val labelByPkg = installed.associate { it.packageName to pm.getApplicationLabel(it).toString() }
    val root = Environment.getExternalStorageDirectory()
    val out = mutableListOf<Cartella>()

    File(root, "Android/media").listFiles()?.filter { it.isDirectory }?.forEach { d ->
        val stato = if (d.name in pkgSet) Stato.IN_USO else Stato.RESIDUO
        out += Cartella(d, "Android/media", labelByPkg[d.name], stato, dimensione(d))
    }

    root.listFiles()
        ?.filter { it.isDirectory && it.name.lowercase() !in CARTELLE_STANDARD }
        ?.forEach { d ->
            val owner = trovaProprietario(d.name, labelByPkg)
            val stato = when {
                owner != null -> Stato.IN_USO
                d.name.contains('.') && !d.name.startsWith(".") -> Stato.RESIDUO
                else -> Stato.DA_VERIFICARE
            }
            out += Cartella(d, "Memoria principale", owner, stato, dimensione(d))
        }
    return out.sortedByDescending { it.size }
}

fun trovaProprietario(nome: String, labelByPkg: Map<String, String>): String? {
    labelByPkg[nome]?.let { return it }
    val n = nome.lowercase().trimStart('.').replace(" ", "").replace("_", "").replace("-", "")
    if (n.length < 3) return null
    for ((pkg, label) in labelByPkg) {
        val l = label.lowercase().replace(" ", "")
        if (l == n) return label
        if (l.length >= 4 && n.contains(l)) return label
        if (n.length >= 4 && l.contains(n)) return label
        val parti = pkg.lowercase().split('.').filter { it.length >= 4 && it !in PAROLE_COMUNI }
        if (parti.any { parte -> parte == n || n.contains(parte) }) return label
    }
    return null
}

fun dimensione(d: File): Long = try {
    d.walkTopDown().filter { it.isFile }.sumOf { it.length() }
} catch (e: Exception) {
    0L
}
