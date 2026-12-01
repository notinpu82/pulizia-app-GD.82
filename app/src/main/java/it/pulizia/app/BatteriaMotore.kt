package it.pulizia.app

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.os.Build
import android.os.PowerManager

data class Consumo(
    val app: String,
    val pkg: String,
    val sottofondoMs: Long,
    val schermoMs: Long,
    val datiSottofondo: Long,
    val senzaLimiti: Boolean,
    val punti: Int,
    val motivi: List<String>
)

fun durata(ms: Long): String {
    val minuti = ms / 60000
    return if (minuti >= 60) "${minuti / 60}h ${minuti % 60}m" else "$minuti min"
}

fun livelloBatteria(p: Int): String = when {
    p >= 6 -> "Consumo alto"
    p >= 3 -> "Consumo medio"
    else -> "Consumo basso"
}

private fun datiInSottofondo(context: Context, inizio: Long, fine: Long): Map<Int, Long> {
    val risultato = mutableMapOf<Int, Long>()
    val nsm = context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
    for (tipo in listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) {
        try {
            val stats = nsm.querySummary(tipo, null, inizio, fine)
            val b = NetworkStats.Bucket()
            while (stats.hasNextBucket()) {
                stats.getNextBucket(b)
                if (b.state == NetworkStats.Bucket.STATE_DEFAULT) {
                    risultato[b.uid] = (risultato[b.uid] ?: 0L) + b.rxBytes + b.txBytes
                }
            }
            stats.close()
        } catch (e: Exception) {
        }
    }
    return risultato
}

fun analizzaBatteria(context: Context, giorni: Int): List<Consumo> {
    val pm = context.packageManager
    val fine = System.currentTimeMillis()
    val periodo = giorni * 24L * 60 * 60 * 1000
    val inizio = fine - periodo
    val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val uso = usm.queryAndAggregateUsageStats(inizio, fine)
    val dati = datiInSottofondo(context, inizio, fine)

    val out = mutableListOf<Consumo>()
    for (ai in pm.getInstalledApplications(0)) {
        val pkg = ai.packageName
        if (pkg == context.packageName) continue
        val u = uso[pkg]
        val sottofondoGrezzo = if (u != null && Build.VERSION.SDK_INT >= 29) u.totalTimeForegroundServiceUsed else 0L
        val schermoGrezzo = when {
            u == null -> 0L
            Build.VERSION.SDK_INT >= 29 -> u.totalTimeVisible
            else -> u.totalTimeInForeground
        }
        val sottofondo = minOf(sottofondoGrezzo, periodo)
        val schermo = minOf(schermoGrezzo, periodo)
        val datiBg = if (ai.uid >= 10000) dati[ai.uid] ?: 0L else 0L
        if (sottofondo < 60_000 && datiBg < 1_000_000) continue

        val sistema = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
            PREFISSI_PRODUTTORE.any { pkg.startsWith(it) }
        val senzaLimiti = try {
            power.isIgnoringBatteryOptimizations(pkg)
        } catch (e: Exception) {
            false
        }

        var punti = 0
        val motivi = mutableListOf<String>()
        val mezzora = 30L * 60 * 1000
        if (sottofondo > mezzora / 2) {
            val p = minOf((sottofondo / mezzora).toInt() + 1, 6)
            punti += if (sistema) minOf(p, 2) else p
            motivi += "Lavora in sottofondo per ${durata(sottofondo)}"
        }
        if (!sistema && sottofondo > 15 * 60_000 && sottofondo > schermo * 3) {
            punti += 2
            motivi += "Lavora molto più di quanto la usi (a schermo: ${durata(schermo)})"
        }
        if (datiBg > 20_000_000) {
            punti += minOf((datiBg / 50_000_000).toInt() + 1, 4)
            motivi += "Usa ${formatSize(datiBg)} di internet in sottofondo"
        }
        if (!sistema && senzaLimiti && punti > 0) {
            punti += 1
            motivi += "È esclusa dal risparmio batteria"
        }
        if (sistema) {
            motivi += "ℹ App di sistema: resta sempre attiva ma di solito consuma poco. Meglio non limitarla."
        }

        val nome = try {
            pm.getApplicationLabel(ai).toString()
        } catch (e: Exception) {
            pkg
        }
        out += Consumo(nome, pkg, sottofondo, schermo, datiBg, senzaLimiti, punti, motivi)
    }
    return out.sortedWith(compareByDescending<Consumo> { it.punti }.thenByDescending { it.sottofondoMs })
}
