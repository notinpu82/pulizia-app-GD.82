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
import androidx.compose.ui.graphics.Color
import java.io.File
import java.security.MessageDigest

data class Rischio(
    val app: String,
    val pkg: String,
    val punti: Int,
    val motivi: List<String>,
    val apk: String,
    val nota: String?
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

val PERMESSI_SMS = setOf(
    "android.permission.READ_SMS",
    "android.permission.RECEIVE_SMS",
    "android.permission.SEND_SMS"
)

val STORE_FIDATI = setOf(
    "com.android.vending",
    "com.xiaomi.market",
    "com.xiaomi.mipicks",
    "com.xiaomi.discover",
    "com.amazon.venezia"
)

val PREFISSI_PRODUTTORE = listOf(
    "com.miui.", "com.xiaomi.", "com.mi.", "com.android.",
    "com.google.android.", "com.qualcomm.", "com.mediatek."
)

val APP_NOTE = listOf(
    "com.whatsapp", "org.telegram.", "com.instagram.", "com.facebook.",
    "com.zhiliaoapp.", "com.amazon.", "com.spotify.", "com.google.",
    "com.microsoft.", "com.skype.", "com.viber.", "com.snapchat.",
    "com.netflix.", "com.paypal.", "it.poste.", "com.alibaba.",
    "com.agoda.", "com.booking", "com.ryanair", "com.ebay.",
    "com.twitter.", "com.linkedin.", "com.Meteosolutions."
)

fun livello(p: Int): Pair<String, Color> = when {
    p >= 9 -> "Rischio alto" to Color(0xFFFF8A80)
    p >= 6 -> "Rischio medio" to Color(0xFFFFD180)
    else -> "Rischio basso" to Color(0xFFB9F6CA)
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
        val pkg = p.packageName
        if (pkg == context.packageName) continue

        val inst = try {
            if (Build.VERSION.SDK_INT >= 30) {
                pm.getInstallSourceInfo(pkg).installingPackageName
            } else {
                pm.getInstallerPackageName(pkg)
            }
        } catch (e: Exception) {
            null
        }
        val daStore = inst in STORE_FIDATI
        val produttore = PREFISSI_PRODUTTORE.any { pkg.startsWith(it) } && (inst == null || daStore)
        val nota = !produttore && daStore && APP_NOTE.any { pkg == it || pkg.startsWith(it) }

        var punti = 0
        val motivi = mutableListOf<String>()
        var haSms = false

        val richiesti = p.requestedPermissions ?: emptyArray()
        val stati = p.requestedPermissionsFlags ?: IntArray(0)
        richiesti.forEachIndexed { i, perm ->
            val concesso = i < stati.size && (stati[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            if (concesso && perm in PERMESSI_SMS) haSms = true
            val info = PERMESSI_PERICOLOSI[perm]
            if (concesso && info != null && !produttore && !nota) {
                punti += info.first
                motivi += info.second
            }
        }

        val accAttiva = pkg in accessibilita
        if (accAttiva && !produttore) {
            punti += 4
            motivi += "Servizio di accessibilità ATTIVO (può leggere lo schermo e premere i tasti)"
        }
        if (accAttiva && haSms && !produttore) {
            punti += 4
            motivi += "SMS + accessibilità: combinazione tipica dei virus bancari"
        }
        if (pkg in notifiche && !produttore && !nota) {
            punti += 2
            motivi += "Legge tutte le notifiche"
        }
        if (pkg in admin && !produttore) {
            punti += 4
            motivi += "È amministratore del dispositivo"
        }
        if (!daStore && !produttore) {
            punti += 2
            motivi += "Non arriva dal Play Store (${installerName(inst)})"
        }
        if (!produttore && pm.getLaunchIntentForPackage(pkg) == null) {
            punti += 3
            motivi += "Non ha un'icona: è nascosta"
        }

        val testoNota = when {
            produttore -> "App del produttore del telefono"
            nota -> "App nota scaricata dal Play Store"
            else -> null
        }
        out += Rischio(
            pm.getApplicationLabel(ai).toString(),
            pkg,
            punti,
            motivi,
            ai.sourceDir ?: "",
            testoNota
        )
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
