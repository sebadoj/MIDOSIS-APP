package uy.midosis.guardian

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** La única puerta a la planilla: la glucosa, los pedidos de la página y los registros. */
object Planilla {
    class Falla(val tipo: String, msg: String) : Exception(msg)

    /** Solo la dirección de un script de Google (termina en /exec). La versión de prueba acepta además el emulador. */
    fun direccionOk(u: String) = Regex("^https://script\\.google\\.com/[A-Za-z0-9_/.-]+/exec$").matches(u) ||
        (BuildConfig.DEBUG && (u.startsWith("http://10.0.2.2:") || u.startsWith("http://localhost:")))

    /** Un pedido a la planilla y su respuesta, tal cual. Google contesta los envíos con una redirección: se sigue sola. */
    fun red(url: String, metodo: String, cuerpo: String, ms: Int): String {
        if (!direccionOk(url.substringBefore('?'))) throw Falla("script", "La dirección de la planilla no es correcta")
        var c: HttpURLConnection? = null
        return try {
            c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = ms; c.useCaches = false
            if (metodo == "POST") { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "text/plain;charset=utf-8"); c.outputStream.use { it.write(cuerpo.toByteArray()) } }
            if (c.responseCode !in 200..299) throw Falla("script", "La planilla respondió ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Falla) { throw e
        } catch (e: Exception) { throw Falla("red", "Sin conexión con la planilla") // sin detalle: el mensaje original trae la dirección con la clave
        } finally { c?.disconnect() }
    }

    fun pedir(d: Datos, accion: String, extra: String = ""): JSONObject {
        val txt = red(d.url + "?clave=" + URLEncoder.encode(d.clave, "UTF-8") + (if (accion.isEmpty()) "" else "&accion=$accion") + extra, "GET", "", 25_000)
        val o = try { JSONObject(txt) } catch (e: Exception) { throw Falla("script", "La planilla no respondió datos. Revisá la dirección.") }
        if (!o.optBoolean("ok")) throw Falla(if (o.optString("error") == "clave") "clave" else "script", if (o.optString("error") == "clave") "La clave no es correcta" else "La planilla dio un error")
        return o
    }

    /** Trae la última lectura y la guarda. Deja en d.error qué pasó. Devuelve los avisos de registros nuevos (familia). */
    fun actualizar(d: Datos): List<JSONObject> {
        val nuevos = ArrayList<JSONObject>()
        try {
            val antes = System.currentTimeMillis()
            // Con MIDOSIS a la vista, siempre la última que haya. Las 24 horas enteras solo cada tanto: en cada latido alcanza con las últimas 6
            val vista = MainActivity.visible != null; val edad = antes - d.serieT
            val todo = edad !in 0 until (if (vista) 10 else 60) * Evaluador.MIN
            val fresca = Evaluador.pedirFresca(d.prefs, d.lectura, d.ahora()) || (vista && d.ahora() - (d.lectura?.t ?: 0L) > 55_000)
            val o = pedir(d, "glucosa", "&horas=${if (todo) 24 else 6}" + (if (fresca) "&fresco=1" else "") + (if (d.rol == "familia") "&avisos=${maxOf(1L, d.avisoT)}" else ""))
            if (o.optBoolean("falta")) d.meta = JSONObject().put("falta", true).toString()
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
            o.optJSONArray("lecturas")?.let { n -> d.serie = juntar(if (todo) JSONArray() else try { JSONArray(d.serie) } catch (_: Exception) { JSONArray() }, n, d.ahora()).toString(); if (todo) d.serieT = antes }
            // Lo demás que muestra la página (recepción, versión de la planilla...)
            d.meta = JSONObject().also { m -> for (k in o.keys()) if (k !in listOf("lecturas", "avisos", "ahora", "ok")) m.put(k, o.get(k)) }.toString()
            d.ultimaConsultaOk = System.currentTimeMillis()
            val e = o.optJSONObject("error")
            d.error = if (e != null) "libre" else ""; d.errorMsg = e?.optString("msg") ?: ""
        } catch (e: Falla) { d.error = e.tipo; d.errorMsg = e.message ?: ""
        } catch (e: Exception) { d.error = "script"; d.errorMsg = "Respuesta inesperada de la planilla" }
        return nuevos
    }

    /** La parte nueva reemplaza a las últimas 6 horas: así entran también las que la app del sensor manda tarde. */
    fun juntar(antes: JSONArray, nuevas: JSONArray, ahora: Long): JSONArray {
        val corte = ahora - 6 * 60 * Evaluador.MIN; val out = JSONArray(); var ult = 0L
        for (i in 0 until antes.length()) { val p = antes.getJSONArray(i); val t = p.getLong(0); if (t < corte && t >= ahora - 24 * 60 * Evaluador.MIN && t > ult) { out.put(p); ult = t } }
        for (i in 0 until nuevas.length()) { val p = nuevas.getJSONArray(i); if (p.getLong(0) > ult) { out.put(p); ult = p.getLong(0) } }
        return out
    }

    /** Lo último que se sabe, con la forma de la respuesta de la planilla, para la página. Vacío: todavía nada. */
    fun paraPagina(d: Datos): String {
        if (d.meta.isEmpty() && d.error.isEmpty()) return ""
        val o = try { JSONObject(d.meta) } catch (_: Exception) { JSONObject() }
        val l = d.lectura
        o.put("ok", true).put("glu", 1).put("ahora", d.ahora()).put("activo", d.activo).put("lecturas", try { JSONArray(d.serie) } catch (_: Exception) { JSONArray() })
        if (l != null) o.put("ultima", JSONObject().put("t", l.t).put("v", l.v).put("tr", l.tr).put("nota", l.nota))
        return o.put("err", when (d.error) { "red" -> "red"; "clave" -> "clave"; "script" -> if (o.optBoolean("falta")) "" else "error"; else -> "" }).toString()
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
