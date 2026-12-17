package uy.midosis.guardian

import android.content.Context
import android.os.PowerManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/*
 * Un solo motor (1.2): todo lo que MIDOSIS le pide o le manda a la planilla pasa por acá. La página solo muestra y registra.
 */
object Red {
    /** Los pedidos de la página. La glucosa va por el hilo del guardián y nunca espera a estos. */
    val hilos = Executors.newFixedThreadPool(3)!!

    /** Corre algo corto de red con el teléfono despierto. */
    fun correr(c: Context, seg: Long, f: () -> Unit) {
        val w = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "midosis:red").apply { setReferenceCounted(false); acquire(seg * 1000) }
        hilos.execute { try { f() } catch (e: Exception) { Datos.de(c).anotar("Error de red: ${e.javaClass.simpleName}") } finally { if (w.isHeld) w.release() } }
    }
}

/**
 * Los registros que todavía no llegaron a la planilla, en orden. Salen enseguida y, si no hay internet, en cada latido, aunque MIDOSIS esté cerrada.
 * Repetir un envío no duplica: la planilla reconoce cada registro por su código.
 */
object Cola {
    private val candado = Any()
    private var mandando: String? = null
    private var corriendo = false

    private fun leer(d: Datos) = try { JSONArray(d.cola) } catch (_: Exception) { JSONArray() }
    private fun sin(a: JSONArray, id: String) = JSONArray().also { n -> for (i in 0 until a.length()) if (a.getJSONObject(i).optString("id") != id) n.put(a.get(i)) }
    private fun resultados(d: Datos) = try { JSONObject(d.enviados) } catch (_: Exception) { JSONObject() }

    fun cuantos(c: Context) = synchronized(candado) { leer(Datos.de(c)).length() }
    /** Los registros que esperan (para saber qué se anotó aunque no haya internet). */
    fun registros(c: Context): List<JSONObject> = synchronized(candado) { val a = leer(Datos.de(c)); (0 until a.length()).mapNotNull { a.getJSONObject(it).optJSONObject("r") } }

    fun encolar(c: Context, id: String, r: String) {
        val o = try { JSONObject(r) } catch (_: Exception) { return }
        if (id.isEmpty() || o.optString("id") != id) return
        synchronized(candado) {
            val d = Datos.de(c)
            if (mandando != id) {
                val a = leer(d); var estaba = false
                for (i in 0 until a.length()) if (a.getJSONObject(i).optString("id") == id) { a.getJSONObject(i).put("r", o); estaba = true }
                if (!estaba) a.put(JSONObject().put("id", id).put("r", o))
                d.cola = a.toString()
                d.enviados = resultados(d).also { it.remove(id) }.toString() // se vuelve a mandar: el resultado de antes ya no vale
            }
        }
        mandar(c)
    }
    /** Lo saca para corregirlo o anularlo antes de mandarlo. false: se está mandando, o ya se mandó. */
    fun sacar(c: Context, id: String): Boolean = synchronized(candado) {
        val d = Datos.de(c)
        if (mandando == id || resultados(d).has(id)) return false
        d.cola = sin(leer(d), id).toString(); true
    }
    /** {código: respuesta de la planilla} de lo que la página todavía no vio */
    fun resultados(c: Context): String = synchronized(candado) { Datos.de(c).enviados }
    fun vistos(c: Context, ids: List<String>) = synchronized(candado) { val d = Datos.de(c); d.enviados = resultados(d).also { o -> ids.forEach { o.remove(it) } }.toString() }

    fun mandar(c0: Context) {
        val c = c0.applicationContext; val d = Datos.de(c)
        synchronized(candado) { if (corriendo || !d.conectado || leer(d).length() == 0) return; corriendo = true }
        Red.correr(c, 120) {
            var err = ""; var n = 0
            try {
                while (true) {
                    val x = synchronized(candado) { leer(d).optJSONObject(0)?.also { mandando = it.optString("id") } } ?: break
                    val id = x.optString("id")
                    var res: JSONObject? = null
                    try { res = JSONObject(Planilla.red(d.url, "POST", JSONObject().put("clave", d.clave).put("registro", x.getJSONObject("r")).toString(), 30_000)) }
                    catch (e: Planilla.Falla) { err = if (e.tipo == "red") "red" else "error" } catch (e: Exception) { err = "error" }
                    synchronized(candado) {
                        mandando = null
                        val r = res
                        if (r != null) {
                            val e = r.optString("error")
                            // Clave mala o planilla con problemas: queda esperando. Si la planilla lo rechazó por el contenido, lo muestra la página.
                            if (r.optBoolean("ok") || e !in listOf("", "clave", "error")) { n++; d.cola = sin(leer(d), id).toString(); d.enviados = resultados(d).put(id, JSONObject().put("ok", r.optBoolean("ok")).put("error", e)).toString() }
                            else err = e.ifEmpty { "error" }
                        }
                    }
                    if (err.isNotEmpty()) break
                }
            } finally { synchronized(candado) { mandando = null; corriendo = false } }
            if (n > 0) d.anotar(if (n == 1) "Registro guardado en la planilla" else "$n registros guardados en la planilla")
            if (err != d.colaError) { d.colaError = err; if (err.isNotEmpty()) d.anotar("Registros esperando: ${if (err == "red") "sin conexión con la planilla" else "la planilla respondió «$err»"}") }
            MainActivity.visible?.enviado(err)
            if (err.isEmpty() && cuantos(c) > 0) mandar(c) // entró otro justo al final
        }
    }
}

/** Los registros de los últimos días, traídos cuando llega un aviso con MIDOSIS cerrada: al abrirla ya están. */
object Guardados {
    private fun archivo(c: Context) = File(c.filesDir, "registros.json")
    fun traer(c: Context) = Red.correr(c, 60) {
        val d = Datos.de(c); val t = System.currentTimeMillis()
        try {
            val o = Planilla.pedir(d, "", "&dias=31"); if (o.optJSONArray("registros") == null) return@correr
            val f = archivo(c); val tmp = File(f.path + ".tmp"); tmp.writeText(JSONObject().put("t", t).put("r", o).toString()); if (tmp.renameTo(f)) d.registrosT = t
        } catch (_: Exception) {} // sin desbloquear o sin internet: los pide la página al abrir
    }
    fun leer(c: Context, desde: Long): String = try { if (Datos.de(c).registrosT > desde) archivo(c).readText() else "" } catch (_: Exception) { "" }
    fun borrar(c: Context) { Datos.de(c).registrosT = 0; try { archivo(c).delete() } catch (_: Exception) {} }
}
