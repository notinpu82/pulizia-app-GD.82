package it.pulizia.app

import android.content.Context
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import java.io.File

object Vpn {
    private var backend: GoBackend? = null

    private val tunnel = object : Tunnel {
        override fun getName(): String = "proton"
        override fun onStateChange(newState: Tunnel.State) {}
    }

    private fun prefs(c: Context) = c.getSharedPreferences("vpn", Context.MODE_PRIVATE)

    private fun file(c: Context) = File(c.filesDir, "vpn.conf")

    private fun backend(c: Context): GoBackend {
        val b = backend
        if (b != null) return b
        val nuovo = GoBackend(c.applicationContext)
        backend = nuovo
        return nuovo
    }

    fun haConfig(c: Context): Boolean = file(c).exists()

    fun salvaConfig(c: Context, testo: String) {
        Config.parse(testo.byteInputStream())
        file(c).writeText(testo)
    }

    fun cancellaConfig(c: Context) {
        file(c).delete()
    }

    fun server(c: Context): String {
        if (!haConfig(c)) return "-"
        val riga = file(c).readLines().firstOrNull { it.trim().startsWith("Endpoint", true) }
        return riga?.substringAfter("=")?.trim() ?: "sconosciuto"
    }

    fun appScelte(c: Context): Set<String> =
        prefs(c).getStringSet("app", emptySet())?.toSet() ?: emptySet()

    fun salvaApp(c: Context, s: Set<String>) {
        prefs(c).edit().putStringSet("app", s).apply()
    }

    fun attiva(c: Context): Boolean = try {
        backend(c).getState(tunnel) == Tunnel.State.UP
    } catch (e: Exception) {
        false
    }

    fun connetti(c: Context) {
        val testo = file(c).readText()
        val installate = appScelte(c).filter {
            try {
                c.packageManager.getPackageInfo(it, 0)
                true
            } catch (e: Exception) {
                false
            }
        }
        if (installate.isEmpty()) throw IllegalStateException("Nessuna app scelta")
        val riga = "IncludedApplications = " + installate.joinToString(", ")
        val conApp = testo.replaceFirst("[Interface]", "[Interface]\n$riga")
        val config = Config.parse(conApp.byteInputStream())
        backend(c).setState(tunnel, Tunnel.State.UP, config)
    }

    fun disconnetti(c: Context) {
        backend(c).setState(tunnel, Tunnel.State.DOWN, null)
    }
}
