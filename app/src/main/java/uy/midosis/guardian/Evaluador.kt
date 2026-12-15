package uy.midosis.guardian

/** Lógica sin Android, para poder probarla aparte. */
data class Prefs(val baja: Int = 70, val alta: Int = 250, val bajando: Int = 1, val subiendo: Int = 0, val sinDatos: Int = 30)

/** t: hora de la lectura (hora de la planilla, ms) · tr: sube, sube45, estable, baja45, baja · nota: LO, HI o vacío */
data class Lectura(val t: Long, val v: Int, val tr: String, val nota: String)

object Evaluador {
    const val MIN = 60_000L
    const val FRESCA = 10 * MIN
    const val ALTO = 180

    /** Misma cuenta que glucosaEvaluar_ (Sensor.gs) y gluEvaluar (MIDOSIS v23). Si se cambia una, cambiar las tres. */
    fun evaluar(p: Prefs, l: Lectura?, e: MutableMap<String, Long>, ahora: Long, hipo: Boolean = false): List<String> {
        val out = ArrayList<String>()
        if (l == null) return out
        val edad = ahora - l.t
        fun toca(k: String, cada: Int) {
            if (ahora - (e[k] ?: 0L) < cada * MIN - 30_000) return
            e[k] = ahora; out.add(k)
        }
        if (p.sinDatos > 0 && edad >= p.sinDatos * MIN) { if (edad < 12 * 60 * MIN) toca("sinDatos", 120) } else e["sinDatos"] = 0L
        if (edad > 15 * MIN) return out
        val baja = l.v < p.baja || l.nota == "LO"
        if (baja) { if (!hipo || l.v < 55 || l.nota == "LO") toca("baja", 15) } else if (l.v >= p.baja + 5) e["baja"] = 0L
        if (p.alta > 0 && (l.v > p.alta || l.nota == "HI")) toca("alta", 60)
        else if (p.alta == 0 || l.v <= p.alta - 10) e["alta"] = 0L
        if (p.bajando == 1 && l.tr == "baja" && !baja) toca("bajando", 30)
        if (p.subiendo == 1 && l.tr == "sube" && "alta" !in out) toca("subiendo", 30)
        return out
    }

    /** Propio del guardián: si lo último que se supo fue una baja, la falta de datos se avisa a los 15 minutos, aunque esté apagada. */
    fun efectivas(p: Prefs, l: Lectura?): Prefs =
        if (l != null && (l.v < p.baja || l.nota == "LO")) p.copy(sinDatos = if (p.sinDatos == 0) 15 else minOf(15, p.sinDatos)) else p

    fun limpiar(p: Prefs) = Prefs(
        if (p.baja in 70..100) p.baja else 70,
        if (p.alta == 0 || p.alta in 150..400) p.alta else 250,
        if (p.bajando == 0) 0 else 1, if (p.subiendo == 1) 1 else 0,
        if (p.sinDatos == 0 || p.sinDatos in 15..120) p.sinDatos else 30)

    /** ok, baja, alta, vieja (más de 10 min) o nada */
    fun estado(l: Lectura?, ahora: Long): String = when {
        l == null -> "nada"
        ahora - l.t > FRESCA -> "vieja"
        l.v < 70 || l.nota == "LO" -> "baja"
        l.v > ALTO || l.nota == "HI" -> "alta"
        else -> "ok"
    }

    /**
     * ¿Pedirle a la planilla que consulte la nube ya? Si la lectura es reciente y está tranquila alcanza con la que tiene
     * (así no se le pide a Abbott cada minuto todo el día). Cerca de una baja, o si se está poniendo vieja, sí.
     */
    fun pedirFresca(p: Prefs, l: Lectura?, ahora: Long) = l == null || ahora - l.t >= 3 * MIN - 5_000 || l.v < p.baja + 30 || l.nota == "LO" ||
        l.tr == "baja" || (l.tr == "baja45" && l.v < p.baja + 60)

    fun flecha(tr: String) = when (tr) { "sube" -> "↑"; "sube45" -> "↗"; "estable" -> "→"; "baja45" -> "↘"; "baja" -> "↓"; else -> "" }
    fun valor(l: Lectura) = l.nota.ifEmpty { l.v.toString() }
    fun hace(ms: Long): String {
        val m = (ms.coerceAtLeast(0) / MIN).toInt()
        return when { m < 1 -> "recién"; m < 60 -> "hace $m min"; m < 48 * 60 -> "hace ${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else ""); else -> "hace ${m / 1440} días" }
    }

    /** ¿Es de noche? Desde y hasta en minutos del día; puede cruzar la medianoche. Iguales = siempre de día. */
    fun esNoche(min: Int, desde: Int, hasta: Int) = if (desde <= hasta) min in desde until hasta else min >= desde || min < hasta

    /** Si nadie atendió una baja, vuelve a sonar a los 3 minutos (y no a los 15). */
    fun reintentarBaja(e: MutableMap<String, Long>, ahora: Long) { e["baja"] = ahora - (11.5 * MIN).toLong() }
}
