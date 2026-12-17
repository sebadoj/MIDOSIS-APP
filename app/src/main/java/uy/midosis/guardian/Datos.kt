package uy.midosis.guardian

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lo que el guardián recuerda. Queda en el espacio privado de la app; no entra en las copias de seguridad.
 * Usa el almacenamiento "del dispositivo" para poder arrancar tras un reinicio, antes del primer desbloqueo.
 */
class Datos private constructor(c: Context) {
    private val s: SharedPreferences = c.createDeviceProtectedStorageContext().getSharedPreferences("guardian", Context.MODE_PRIVATE)

    var url: String get() = s.getString("url", "")!!; set(v) = put("url", v)
    var clave: String get() = s.getString("clave", "")!!; set(v) = put("clave", v)
    /** principal, familia o vacío (todavía no se abrió MIDOSIS en esta app) */
    var rol: String get() = s.getString("rol", "")!!; set(v) = put("rol", v)
    /** Hora del último aviso de registro que se mostró (hora de la planilla) */
    var avisoT: Long get() = s.getLong("avisoT", 0); set(v) { s.edit().putLong("avisoT", v).commit() }
    /** Cuentas regresivas puestas, y las últimas que sonaron (ver Cronos) */
    var cronos: String get() = s.getString("cronos", "{}")!!; set(v) { s.edit().putString("cronos", v).commit() }
    var cronosUlt: String get() = s.getString("cronosUlt", "{}")!!; set(v) { s.edit().putString("cronosUlt", v).commit() }
    /** Solo en las pruebas: no ir a internet a buscar la página */
    var soloCopia: Boolean get() = s.getBoolean("soloCopia", false); set(v) { s.edit().putBoolean("soloCopia", v).apply() }
    /** Registros que esperan para ir a la planilla, lo que contestó de los que fueron, y el último problema (ver Cola) */
    var cola: String get() = s.getString("cola", "[]")!!; set(v) { s.edit().putString("cola", v).commit() }
    var enviados: String get() = s.getString("enviados", "{}")!!; set(v) { s.edit().putString("enviados", v).commit() }
    var colaError: String get() = s.getString("colaError", "")!!; set(v) = put("colaError", v)
    var registrosT: Long get() = s.getLong("registrosT", 0); set(v) { s.edit().putLong("registrosT", v).apply() }
    /** Aviso de las 23:45 (ver Noche) */
    var nocheAviso: Boolean get() = s.getBoolean("nocheAviso", true); set(v) { s.edit().putBoolean("nocheAviso", v).apply() }
    var nocheDia: String get() = s.getString("nocheDia", "")!!; set(v) = put("nocheDia", v)
    var nocheLocal: String get() = s.getString("nocheLocal", "{}")!!; set(v) = put("nocheLocal", v)
    val conectado get() = url.isNotEmpty() && clave.isNotEmpty()

    /** Diferencia entre la hora de la planilla y la del celular. */
    var desfase: Long get() = s.getLong("desfase", 0); set(v) { s.edit().putLong("desfase", v).apply() }
    fun ahora() = System.currentTimeMillis() + desfase

    var activo: Boolean get() = s.getBoolean("activo", true); set(v) { s.edit().putBoolean("activo", v).apply() }
    /** "" si la última consulta anduvo; si no: red, clave, script, libre */
    var error: String get() = s.getString("error", "")!!; set(v) = put("error", v)
    var errorMsg: String get() = s.getString("errorMsg", "")!!; set(v) = put("errorMsg", v)
    var ultimoCiclo: Long get() = s.getLong("ciclo", 0); set(v) { s.edit().putLong("ciclo", v).commit() }
    var ultimaConsultaOk: Long get() = s.getLong("consultaOk", 0); set(v) { s.edit().putLong("consultaOk", v).apply() }
    var cadaMin: Int get() = s.getInt("cada", 1); set(v) { s.edit().putInt("cada", v).apply() }
    /* ---- Sonido: uno de día y otro de noche para las alarmas de glucosa, otros dos para los avisos, y uno propio para lo que se quiera (ver Tonos) ---- */
    // De noche arranca con el volumen que ya estaba elegido; de día, más bajo
    var volumenNoche: Int get() = s.getInt("volumenNoche", s.getInt("volumen", 80)).coerceIn(NOCHE_MIN, 100); set(v) { s.edit().putInt("volumenNoche", v).apply() }
    var volumenDia: Int get() = s.getInt("volumenDia", 50).coerceIn(DIA_MIN, 100); set(v) { s.edit().putInt("volumenDia", v).apply() }
    private fun claveTono(l: String) = when (l) { "noche" -> "tonoNoche"; "dia" -> "tonoDia"; else -> "tono:$l" }
    /** El elegido para ese lugar. null: nunca se eligió · vacío: la alarma del teléfono */
    fun tono(l: String): String? = s.getString(claveTono(l), null)
    fun tonoNom(l: String): String = s.getString(claveTono(l) + "Nom", "")!!
    fun ponerTono(l: String, uri: String?, nom: String) { s.edit().apply { if (uri == null) { remove(claveTono(l)); remove(claveTono(l) + "Nom") } else { putString(claveTono(l), uri); putString(claveTono(l) + "Nom", nom) } }.commit() }
    /** Volumen de un grupo (glu = alarmas de glucosa, av = avisos y esperas). El de los avisos arranca igual que el de las alarmas. */
    fun volumen(g: String, noche: Boolean): Int = if (g == "glu") (if (noche) volumenNoche else volumenDia) else s.getInt("volumen:av-" + if (noche) "noche" else "dia", if (noche) volumenNoche else volumenDia).coerceIn(if (noche) NOCHE_MIN else DIA_MIN, 100)
    fun ponerVolumen(g: String, noche: Boolean, v: Int) { if (g == "glu") { if (noche) volumenNoche = v else volumenDia = v } else s.edit().putInt("volumen:av-" + if (noche) "noche" else "dia", v).apply() }
    var nocheDesde: Int get() = s.getInt("nocheDesde", 22 * 60); set(v) { s.edit().putInt("nocheDesde", v).apply() }
    var nocheHasta: Int get() = s.getInt("nocheHasta", 8 * 60); set(v) { s.edit().putInt("nocheHasta", v).apply() }
    fun esNoche(): Boolean { val c = java.util.Calendar.getInstance(); return Evaluador.esNoche(c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE), nocheDesde, nocheHasta) }

    var lectura: Lectura?
        get() = leer(s.getString("lectura", "")!!)
        set(v) = put("lectura", if (v == null) "" else JSONObject().put("t", v.t).put("v", v.v).put("tr", v.tr).put("nota", v.nota).toString())

    /** Lo que contestó la planilla además de las lecturas */
    var meta: String get() = s.getString("meta", "")!!; set(v) = put("meta", v)
    /** Cuándo se trajeron las 24 horas enteras */
    var serieT: Long get() = s.getLong("serieT", 0); set(v) { s.edit().putLong("serieT", v).apply() }
    /** [[hora ms, mg/dL], ...] de las últimas 24 horas */
    var serie: String get() = s.getString("serie", "[]")!!; set(v) = put("serie", v)
    fun puntos(desde: Long): List<Pair<Long, Int>> {
        val out = ArrayList<Pair<Long, Int>>()
        try { val a = JSONArray(serie); for (i in 0 until a.length()) { val p = a.getJSONArray(i); if (p.getLong(0) >= desde) out.add(p.getLong(0) to p.getInt(1)) } } catch (_: Exception) {}
        val l = lectura
        if (l != null && l.t >= desde && (out.isEmpty() || l.t > out.last().first)) out.add(l.t to l.v)
        return out
    }

    var prefs: Prefs
        get() = Evaluador.limpiar(Prefs(s.getInt("baja", 70), s.getInt("alta", 250), s.getInt("bajando", 1), s.getInt("subiendo", 0), s.getInt("sinDatos", 30)))
        set(v) { val p = Evaluador.limpiar(v); s.edit().putInt("baja", p.baja).putInt("alta", p.alta).putInt("bajando", p.bajando).putInt("subiendo", p.subiendo).putInt("sinDatos", p.sinDatos).apply() }

    /** Cuándo sonó cada alarma. */
    @Synchronized fun avisado(): MutableMap<String, Long> {
        val m = HashMap<String, Long>()
        try { val o = JSONObject(s.getString("avisado", "{}")!!); for (k in o.keys()) m[k] = o.getLong(k) } catch (_: Exception) {}
        return m
    }
    @Synchronized fun guardarAvisado(m: Map<String, Long>) { s.edit().putString("avisado", JSONObject(m as Map<*, *>).toString()).commit() }

    /* ---- Bitácora: para la semana de prueba ---- */
    @Synchronized fun anotar(txt: String) {
        val a = bitacora().toMutableList()
        a.add(0, SimpleDateFormat("yyyyMMdd HH:mm:ss", Locale.US).format(Date()) + "  " + txt)
        s.edit().putString("bitacora", a.take(400).joinToString("\n")).commit()
        android.util.Log.i("GUARDIAN", txt)
    }
    fun bitacora(): List<String> = s.getString("bitacora", "")!!.split("\n").filter { it.isNotEmpty() }

    private fun put(k: String, v: String) { s.edit().putString(k, v).apply() }

    companion object {
        const val DIA_MIN = 10; const val NOCHE_MIN = 30
        fun hm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
        @Volatile private var i: Datos? = null
        fun de(c: Context): Datos = i ?: synchronized(this) { i ?: Datos(c.applicationContext).also { i = it } }
        fun leer(t: String): Lectura? = try {
            if (t.isEmpty()) null else { val o = JSONObject(t); Lectura(o.getLong("t"), o.getInt("v"), o.optString("tr", ""), o.optString("nota", "")) }
        } catch (_: Exception) { null }
        fun hora(ms: Long): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))
    }
}
