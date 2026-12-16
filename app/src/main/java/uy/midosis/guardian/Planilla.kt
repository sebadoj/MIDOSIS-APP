package uy.midosis.guardian

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Pide la glucosa al script de la planilla. Solo lee. */
object Planilla {
    class Falla(val tipo: String, msg: String) : Exception(msg)

    /** Solo la dirección de un script de Google (termina en /exec). La versión de prueba acepta además el emulador. */
    fun direccionOk(u: String) = Regex("^https://script\\.google\\.com/[A-Za-z0-9_/.-]+/exec$").matches(u) ||
        (BuildConfig.DEBUG && (u.startsWith("http://10.0.2.2:") || u.startsWith("http://localhost:")))

    fun pedir(d: Datos, accion: String, extra: String = ""): JSONObject {
        val url = URL(d.url + "?accion=" + accion + "&clave=" + URLEncoder.encode(d.clave, "UTF-8") + extra)
        var c: HttpURLConnection? = null
        val txt = try {
            c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 25_000; c.useCaches = false
            if (c.responseCode !in 200..299) throw Falla("script", "La planilla respondió ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Falla) { throw e
        } catch (e: Exception) { throw Falla("red", "Sin conexión con la planilla") // sin detalle: el mensaje original trae la dirección con la clave
        } finally { c?.disconnect() }
        val o = try { JSONObject(txt) } catch (e: Exception) { throw Falla("script", "La planilla no respondió datos. Revisá la dirección.") }
        if (!o.optBoolean("ok")) throw Falla(if (o.optString("error") == "clave") "clave" else "script", if (o.optString("error") == "clave") "La clave no es correcta" else "La planilla dio un error")
        return o
    }

    /** Trae la última lectura y la guarda. Deja en d.error qué pasó. Devuelve los avisos de registros nuevos (familia). */
    fun actualizar(d: Datos): List<JSONObject> {
        val nuevos = ArrayList<JSONObject>()
        try {
            val antes = System.currentTimeMillis()
            val o = pedir(d, "glucosa", "&horas=6" + (if (Evaluador.pedirFresca(d.prefs, d.lectura, d.ahora())) "&fresco=1" else "") + (if (d.rol == "familia") "&avisos=${maxOf(1L, d.avisoT)}" else ""))
            if (o.optInt("glu") != 1 || o.optBoolean("falta")) throw Falla("script", "Falta instalar Sensor.gs (versión 23) en la planilla")
            val medio = (antes + System.currentTimeMillis()) / 2
            val dif = o.optLong("ahora", medio) - medio
            d.desfase = if (Math.abs(dif) < 30_000) 0 else dif
            d.activo = o.optBoolean("activo")
            val u = o.optJSONObject("ultima")
            if (u != null) {
                val l = Lectura(u.getLong("t"), u.getInt("v"), u.optString("tr", ""), u.optString("nota", ""))
                val p = d.lectura
                if (l.v in 20..600 && l.t <= d.ahora() + 5 * Evaluador.MIN && (p == null || l.t >= p.t)) d.lectura = l
            }
            if (d.rol == "familia") o.optJSONArray("avisos")?.let { l ->
                val desde = d.avisoT
                for (i in 0 until l.length()) { val a = l.getJSONObject(i); if (desde > 0 && a.optLong("t") > desde) nuevos.add(a) }
                // La primera vez solo se toma la hora: no se muestran los de antes
                d.avisoT = maxOf(desde, nuevos.maxOfOrNull { it.optLong("t") } ?: 0L, if (desde == 0L) d.ahora() else 0L)
            }
            o.optJSONArray("lecturas")?.let { d.serie = it.toString() }
            d.ultimaConsultaOk = System.currentTimeMillis()
            val e = o.optJSONObject("error")
            d.error = if (e != null) "libre" else ""; d.errorMsg = e?.optString("msg") ?: ""
        } catch (e: Falla) { d.error = e.tipo; d.errorMsg = e.message ?: ""
        } catch (e: Exception) { d.error = "script"; d.errorMsg = "Respuesta inesperada de la planilla" }
        return nuevos
    }

    /** Por qué no hay lectura nueva, en palabras. */
    fun motivo(d: Datos): String = when {
        d.error == "red" -> "Este celular no tiene conexión con la planilla."
        d.error == "clave" -> "La clave de la planilla no es correcta."
        d.error == "script" -> d.errorMsg
        !d.activo -> "La recepción está apagada en MIDOSIS."
        d.error == "libre" -> "La planilla no puede leer la nube de Abbott."
        else -> "La app del sensor no está mandando lecturas."
    }
}
