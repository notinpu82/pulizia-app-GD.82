package it.pulizia.app

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import rikka.shizuku.Shizuku

object Dns {
    private const val PREFS = "dns"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun appScelte(c: Context): Set<String> =
        prefs(c).getStringSet("app", emptySet())?.toSet() ?: emptySet()

    fun salvaApp(c: Context, s: Set<String>) {
        prefs(c).edit().putStringSet("app", s).apply()
    }

    fun attivo(c: Context): Boolean = prefs(c).getBoolean("attivo", false)

    fun setAttivo(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("attivo", v).apply()
    }

    fun puoScrivere(c: Context): Boolean =
        c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    fun puoLeggereApp(c: Context): Boolean {
        val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName)
        } else {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun modoAttuale(c: Context): String =
        Settings.Global.getString(c.contentResolver, "private_dns_mode") ?: "off"

    fun hostAttuale(c: Context): String =
        Settings.Global.getString(c.contentResolver, "private_dns_specifier") ?: ""

    fun descrizione(c: Context): String = when (val m = modoAttuale(c)) {
        "off" -> "Spento"
        "opportunistic" -> "Automatico"
        "hostname" -> "Attivo (${hostAttuale(c)})"
        else -> m
    }

    fun haNormale(c: Context): Boolean = prefs(c).contains("modo")

    fun memorizzaNormale(c: Context) {
        val m = modoAttuale(c)
        if (m != "off") {
            prefs(c).edit().putString("modo", m).putString("host", hostAttuale(c)).apply()
        }
    }

    fun spegni(c: Context) {
        if (modoAttuale(c) != "off") {
            memorizzaNormale(c)
            Settings.Global.putString(c.contentResolver, "private_dns_mode", "off")
        }
    }

    fun riaccendi(c: Context) {
        val m = prefs(c).getString("modo", null) ?: return
        val h = prefs(c).getString("host", "") ?: ""
        if (m == "hostname" && h.isNotEmpty()) {
            Settings.Global.putString(c.contentResolver, "private_dns_specifier", h)
        }
        if (modoAttuale(c) != m) {
            Settings.Global.putString(c.contentResolver, "private_dns_mode", m)
        }
    }

    fun shizukuPronto(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Exception) {
        false
    }

    fun shizukuAutorizzato(): Boolean = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Exception) {
        false
    }

    private fun eseguiShizuku(cmd: String): Int {
        val metodo = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        metodo.isAccessible = true
        val processo = metodo.invoke(null, arrayOf("sh", "-c", cmd), null, null) as java.lang.Process
        return processo.waitFor()
    }

    fun concediPermessi(c: Context): Boolean {
        val pkg = c.packageName
        eseguiShizuku("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS")
        eseguiShizuku("appops set $pkg GET_USAGE_STATS allow")
        return puoScrivere(c)
    }
}

class DnsService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var ultimaApp: String? = null

    private val controllo = object : Runnable {
        override fun run() {
            try {
                controlla()
            } catch (e: Exception) {
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        avviaNotifica()
        handler.removeCallbacks(controllo)
        handler.post(controllo)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(controllo)
        try {
            Dns.riaccendi(this)
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    private fun controlla() {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val ora = System.currentTimeMillis()
        val eventi = usm.queryEvents(ora - 10_000, ora)
        val e = UsageEvents.Event()
        while (eventi.hasNextEvent()) {
            eventi.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                ultimaApp = e.packageName
            }
        }
        val app = ultimaApp ?: return
        if (app in Dns.appScelte(this)) {
            Dns.spegni(this)
        } else if (Dns.modoAttuale(this) == "off") {
            Dns.riaccendi(this)
        }
    }

    private fun avviaNotifica() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("dns", "DNS per app", NotificationManager.IMPORTANCE_MIN)
        )
        val apri = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, "dns")
            .setContentTitle("DNS per app attivo")
            .setContentText("Spengo il DNS privato nelle app che hai scelto")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentIntent(apri)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    companion object {
        fun avvia(c: Context) {
            c.startForegroundService(Intent(c, DnsService::class.java))
        }

        fun ferma(c: Context) {
            c.stopService(Intent(c, DnsService::class.java))
        }
    }
}

class AvvioReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED &&
            Dns.attivo(context) && Dns.puoScrivere(context)
        ) {
            DnsService.avvia(context)
        }
    }
}
