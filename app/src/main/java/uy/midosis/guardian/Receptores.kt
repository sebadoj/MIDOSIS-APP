package uy.midosis.guardian

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager

/** El latido: una alarma del sistema por minuto. Si Android cierra la app, el próximo latido la vuelve a levantar. */
class Latido : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "midosis:latido").acquire(15_000)
        programar(c)
        if (!GuardianService.arrancar(c)) { Widget.actualizar(c); try { Avisos.nm(c).notify(Avisos.FIJO, Avisos.fijo(c)) } catch (_: Exception) {} }
    }
    companion object {
        fun programar(c: Context) {
            val am = c.getSystemService(AlarmManager::class.java)
            val p = PendingIntent.getBroadcast(c, 1, Intent(c, Latido::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val t = System.currentTimeMillis() + Datos.de(c).cadaMin * Evaluador.MIN
            try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p) } catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p) }
        }
    }
}

/** Al prender el teléfono o actualizar la app. */
class Arranque : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action !in listOf(Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        if (!Datos.de(c).conectado) return
        Datos.de(c).anotar(when (i.action) { Intent.ACTION_LOCKED_BOOT_COMPLETED -> "Teléfono prendido (sin desbloquear)"; Intent.ACTION_BOOT_COMPLETED -> "Teléfono prendido"; else -> "Guardián actualizado" })
        Cronos.revisar(c, true); Latido.programar(c); GuardianService.arrancar(c)
    }
}
