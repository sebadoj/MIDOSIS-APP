package uy.midosis.guardian

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import org.json.JSONObject

/**
 * Cuentas regresivas de MIDOSIS (comer, segunda dosis, volver a medir en una HIPO) y el aviso de la noche. Las pide la web por el puente;
 * suenan aunque la app esté cerrada, el teléfono bloqueado o se haya reiniciado.
 * t: cuándo · a, b: título y texto · n: cuántas veces sonó sin que nadie la atienda
 */
object Cronos {
    val CLAVES = listOf("comer", "grasa", "hipo15", "famhipo", "noche")
    private const val VECES = 3
    private const val VIEJA = 60 * Evaluador.MIN // si el teléfono estuvo apagado más de una hora, ya no sirve que suene

    @Synchronized private fun editar(c: Context, f: (JSONObject) -> Unit) { val d = Datos.de(c); val o = leer(d.cronos); f(o); d.cronos = o.toString() }
    private fun leer(t: String) = try { JSONObject(t) } catch (_: Exception) { JSONObject() }

    fun programar(c: Context, k: String, t: Long, a: String, b: String) {
        val ahora = System.currentTimeMillis()
        if (k !in CLAVES || t < ahora - VIEJA || t > ahora + 12 * 60 * Evaluador.MIN) return
        editar(c) { it.put(k, JSONObject().put("t", t).put("a", a.take(60)).put("b", b.take(240)).put("n", 0)) }
        Datos.de(c).anotar("Cuenta $k para las ${Datos.hora(t)}"); poner(c, k, t)
    }
    /** La cuenta se canceló, o ya la atendieron en la pantalla. */
    fun cancelar(c: Context, k: String) {
        if (k !in CLAVES) return
        var estaba = false; editar(c) { estaba = it.remove(k) != null }
        c.getSystemService(AlarmManager::class.java).cancel(intento(c, k))
        if (estaba) Datos.de(c).anotar("Cuenta $k cancelada")
        if (Alarma.activa?.k == k) Alarma.atender(c)
    }
    /** {clave: hora} de lo que todavía no sonó */
    fun pendientes(c: Context): JSONObject { val o = leer(Datos.de(c).cronos); val r = JSONObject(); for (k in CLAVES) o.optJSONObject(k)?.let { if (it.optInt("n") == 0 && it.optLong("t") > System.currentTimeMillis()) r.put(k, it.optLong("t")) }; return r }
    /** Está puesta, aunque ya haya sonado alguna vez */
    fun tiene(c: Context, k: String) = leer(Datos.de(c).cronos).has(k)
    fun enHipo(c: Context): Boolean { val p = pendientes(c); return p.has("hipo15") || p.has("famhipo") }
    fun textos(c: Context, k: String): Pair<String, String> { val o = leer(Datos.de(c).cronosUlt).optJSONObject(k); return (o?.optString("a") ?: "MIDOSIS") to (o?.optString("b") ?: "Se cumplió el tiempo.") }

    /** Vuelve a ponerlas en el reloj del teléfono (tras un reinicio) y hace sonar lo que ya venció. También lo llama cada latido, por las dudas. */
    fun revisar(c: Context, reponer: Boolean = false) {
        val o = leer(Datos.de(c).cronos); val ahora = System.currentTimeMillis()
        for (k in CLAVES) { val x = o.optJSONObject(k) ?: continue; val t = x.optLong("t"); if (t <= ahora) vencio(c, k) else if (reponer) poner(c, k, t) }
    }
    fun vencio(c: Context, k: String) {
        var x: JSONObject? = null
        val ahora = System.currentTimeMillis()
        editar(c) { o -> val y = o.optJSONObject(k); if (y != null && y.optLong("t") <= ahora + 2_000) { x = y; o.remove(k) } }
        val y = x ?: return
        if (ahora - y.optLong("t") > VIEJA) { Datos.de(c).anotar("Cuenta $k vencida hace mucho: no suena"); return }
        val d = Datos.de(c); synchronized(this) { d.cronosUlt = leer(d.cronosUlt).put(k, y).toString() }
        Alarma.sonar(c, k, Lectura(d.ahora(), 0, "", ""))
    }
    /** Nadie la atendió (o la tapó una más importante): vuelve en unos minutos. */
    fun otraVez(c: Context, k: String, min: Int, cuenta: Boolean) {
        val y = leer(Datos.de(c).cronosUlt).optJSONObject(k) ?: return
        val n = y.optInt("n") + if (cuenta) 1 else 0
        if (n >= VECES) return
        val t = System.currentTimeMillis() + min * Evaluador.MIN
        editar(c) { it.put(k, JSONObject(y.toString()).put("t", t).put("n", maxOf(n, 1))) }
        poner(c, k, t)
    }

    private fun intento(c: Context, k: String) = PendingIntent.getBroadcast(c, 40 + CLAVES.indexOf(k), Intent(c, Crono::class.java).setAction("uy.midosis.CRONO.$k").putExtra("k", k), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun poner(c: Context, k: String, t: Long) {
        val am = c.getSystemService(AlarmManager::class.java); val p = intento(c, k)
        try { am.setAlarmClock(AlarmManager.AlarmClockInfo(t, Avisos.abrirApp(c)), p) } catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p) }
    }
}

class Crono : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "midosis:crono").acquire(15_000)
        Cronos.vencio(c.applicationContext, i.getStringExtra("k") ?: return)
        GuardianService.arrancar(c) // mantiene viva la app mientras suena
    }
}
