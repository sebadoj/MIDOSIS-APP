package uy.midosis.guardian

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** El día de MIDOSIS, sin Android, para poder probarlo aparte. Misma cuenta que diaDe (web) y diaDe_ (Codigo.gs). */
object Dia {
    const val CORTE = 5 * 60; const val AVISO = 23 * 60 + 45; const val COLACION = 21 * 60
    data class Reg(val fecha: String, val hora: String, val tipo: String, val momento: String, val anulado: Boolean = false)

    fun minutos(h: String): Int? = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(h)?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
    fun correr(f: String, n: Int): String {
        val p = f.split("-").map { it.toIntOrNull() ?: return f }; if (p.size != 3) return f
        val c = Calendar.getInstance(); c.clear(); c.set(p[0], p[1] - 1, p[2], 12, 0); c.add(Calendar.DAY_OF_MONTH, n)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
    }
    /** A qué día pertenece: lo anotado pasada la medianoche es del día que está terminando. */
    fun de(r: Reg): String {
        val m = minutos(r.hora) ?: return r.fecha
        if (r.momento == "Desayuno") return r.fecha
        return if (m < CORTE || (r.momento == "Pre dormir" && m < 12 * 60)) correr(r.fecha, -1) else r.fecha
    }
    /** (falta la NPH, falta la colación) */
    fun falta(l: List<Reg>, dia: String, usaNph: Boolean): Pair<Boolean, Boolean> {
        val d = l.filter { !it.anulado && de(it) == dia }
        return (usaNph && d.none { it.tipo == "dosis" && it.momento == "Pre dormir" }) to d.none { it.tipo == "colacion" && (it.fecha > dia || (minutos(it.hora) ?: 0) >= COLACION) }
    }
    fun texto(nph: Boolean, col: Boolean) = if (nph && col) "Todavía no están anotadas la NPH de la noche ni la colación." else if (nph) "Todavía no está anotada la NPH de la noche." else "Todavía no está anotada la colación de la noche."
}

/** A las 23:45, si falta la NPH o la colación de la noche, avisa en la pantalla. */
object Noche {
    @Volatile private var mirando = false
    private fun hoy() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    private fun minuto() = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
    private fun dia() = if (minuto() < Dia.CORTE) Dia.correr(hoy(), -1) else hoy()
    private fun reg(o: JSONObject) = Dia.Reg(o.optString("fecha"), o.optString("hora"), o.optString("tipo", "dosis").ifEmpty { "dosis" }, o.optString("momento"), o.optBoolean("anulado"))
    private fun local(d: Datos) = try { JSONObject(d.nocheLocal) } catch (_: Exception) { JSONObject() }

    /** Lo que dicen la planilla y lo que este celular todavía no mandó. null: no se pudo saber. */
    private fun mirar(c: Context, dia: String): Pair<Boolean, Boolean>? {
        val d = Datos.de(c); val lo = local(d); val usa = lo.optBoolean("usaNph", true)
        return try {
            val l = ArrayList<Dia.Reg>()
            for (f in listOf(dia, Dia.correr(dia, 1))) { val a = Planilla.pedir(d, "", "&fecha=$f").getJSONArray("registros"); for (i in 0 until a.length()) l.add(reg(a.getJSONObject(i))) }
            Cola.registros(c).forEach { l.add(reg(it)) }
            Dia.falta(l, dia, usa)
        } catch (_: Exception) {
            // Sin internet: el celular que registra sabe lo que anotó; los de la familia, no
            if (d.rol == "principal" && lo.optString("dia") == dia) lo.optBoolean("nph") to lo.optBoolean("col") else null
        }
    }
    /** En cada latido. */
    fun revisar(c: Context, forzar: Boolean = false) {
        val d = Datos.de(c); val m = minuto(); val dia = dia()
        if (!d.conectado || !d.nocheAviso || mirando) return
        if (!forzar && (!(m >= Dia.AVISO || m < 2 * 60) || d.nocheDia == dia)) return
        mirando = true
        Red.correr(c, 70) {
            try {
                val f = mirar(c, dia)
                if (f == null) { if (m in 45 until Dia.AVISO) { d.nocheDia = dia; d.anotar("Aviso de la noche: no se pudo leer la planilla") }; return@correr } // prueba de nuevo en el próximo latido
                d.nocheDia = dia
                if (!f.first && !f.second) { d.anotar("Noche: NPH y colación anotadas"); return@correr }
                Cronos.programar(c, "noche", System.currentTimeMillis(), "FALTA REGISTRAR", Dia.texto(f.first, f.second)); Cronos.vencio(c, "noche")
            } finally { mirando = false }
        }
    }
    /** La página cuenta cómo viene la noche. Si ya está todo, se calla. */
    fun contar(c: Context, t: String) {
        val o = try { JSONObject(t) } catch (_: Exception) { return }; Datos.de(c).nocheLocal = t
        if (!o.optBoolean("nph") && !o.optBoolean("col")) Cronos.cancelar(c, "noche")
    }
    /** Llegó un registro con el aviso puesto (celulares de la familia): puede ser justo el que faltaba. */
    fun llego(c: Context) {
        if (!Cronos.tiene(c, "noche") && Alarma.activa?.k != "noche") return
        Red.correr(c, 70) { val f = mirar(c, dia()); if (f != null && !f.first && !f.second) Cronos.cancelar(c, "noche") }
    }
}
