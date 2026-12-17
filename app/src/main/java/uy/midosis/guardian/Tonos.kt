package uy.midosis.guardian

import android.content.Context
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import java.io.File

/** Un sonido para elegir. uri: vacío = el de la alarma del teléfono · midosis:nombre = de los que trae la app · content://... = del teléfono */
data class Tono(val nombre: String, val uri: String)

object Tonos {
    private const val P = "midosis:"
    private const val MAX = 20L * 1024 * 1024
    private val recursos = linkedMapOf(
        "campanitas" to ("Campanitas (suave)" to R.raw.s_campanitas), "marimba" to ("Marimba (suave)" to R.raw.s_marimba), "amanecer" to ("Amanecer (suave)" to R.raw.s_amanecer),
        "radar" to ("Radar" to R.raw.s_radar), "monitor" to ("Monitor" to R.raw.s_monitor), "reloj_digital" to ("Reloj digital" to R.raw.s_reloj_digital),
        "despertador" to ("Despertador a cuerda (fuerte)" to R.raw.s_despertador), "bocina" to ("Bocina (fuerte)" to R.raw.s_bocina),
        "urgente" to ("Urgente (muy fuerte)" to R.raw.s_urgente), "sirena" to ("Sirena (muy fuerte)" to R.raw.s_sirena))
    val propios get() = recursos.map { Tono(it.value.first, P + it.key) }

    /** Los que trae el teléfono. tipo: RingtoneManager.TYPE_ALARM, TYPE_RINGTONE o TYPE_NOTIFICATION. No necesita permisos. */
    fun delTelefono(c: Context, tipo: Int): List<Tono> = try {
        val rm = RingtoneManager(c).apply { setType(tipo) }; val cur = rm.cursor; val out = ArrayList<Tono>()
        for (i in 0 until cur.count) { cur.moveToPosition(i); val u = rm.getRingtoneUri(i) ?: continue; out.add(Tono(cur.getString(RingtoneManager.TITLE_COLUMN_INDEX) ?: "Sonido ${i + 1}", u.toString())) }
        out.distinctBy { it.nombre }.sortedBy { it.nombre.lowercase() }
    } catch (e: Exception) { Datos.de(c).anotar("No se pudieron leer los sonidos del teléfono: ${e.javaClass.simpleName}"); emptyList() }

    /*
     * Dónde se usa cada sonido ("lugar"):
     *   dia, noche          alarmas de glucosa
     *   av-dia, av-noche    avisos y esperas: los 15 minutos para comer, la segunda dosis, el aviso de las 23:45
     *   x-baja, x-comer...  uno propio para esa cosa, a cualquier hora. Sin elegir, usa el de su grupo.
     */
    class Cosa(val nombre: String, val grupo: String)
    val COSAS = linkedMapOf(
        "baja" to Cosa("Glucosa baja", "glu"), "alta" to Cosa("Glucosa alta", "glu"), "sinDatos" to Cosa("Sin datos del sensor", "glu"), "hipo" to Cosa("HIPO: volver a medir", "glu"),
        "comer" to Cosa("A comer (15 minutos)", "av"), "grasa" to Cosa("Segunda dosis", "av"), "noche" to Cosa("Aviso de las 23:45", "av"))
    const val IGUAL = "igual" // sacar el propio y volver al del grupo
    private fun cosa(k: String) = when (k) { "bajando" -> "baja"; "subiendo" -> "alta"; "hipo15", "famhipo" -> "hipo"; else -> k }
    fun grupo(k: String) = COSAS[cosa(k)]?.grupo ?: "glu"
    fun grupoDeLugar(l: String) = if (l.startsWith("x-")) grupo(l.removePrefix("x-")) else if (l.startsWith("av-")) "av" else "glu"
    fun delGrupo(g: String, noche: Boolean) = (if (g == "av") "av-" else "") + if (noche) "noche" else "dia"
    /** El que suena para esa alarma a esa hora */
    fun lugarDe(c: Context, k: String, noche: Boolean) = "x-${cosa(k)}".let { if (Datos.de(c).tono(it) != null) it else delGrupo(grupo(k), noche) }
    private val LUGARES get() = listOf("dia", "noche", "av-dia", "av-noche") + COSAS.keys.map { "x-$it" }
    fun titulo(l: String) = when (l) { "dia" -> "Alarmas de glucosa, de día"; "noche" -> "Alarmas de glucosa, de noche"; "av-dia" -> "Avisos y esperas, de día"; "av-noche" -> "Avisos y esperas, de noche"; else -> COSAS[l.removePrefix("x-")]?.nombre ?: "Sonido" }
    private fun deFabrica(l: String) = if (l.startsWith("av-")) P + "reloj_digital" else "" // distinto del de las alarmas desde el primer día

    /** Copia propia del elegido: suena igual recién prendido el teléfono, y aunque lo borren o una actualización lo cambie de lugar. */
    private fun copia(c: Context, l: String) = File(c.createDeviceProtectedStorageContext().filesDir, "tono-$l")

    fun uri(c: Context, l: String) = Datos.de(c).tono(l) ?: if (l.startsWith("x-")) IGUAL else deFabrica(l)
    fun nombre(c: Context, l: String): String {
        val u = uri(c, l)
        return when {
            u == IGUAL -> igual(l)
            u.isEmpty() -> "El de la alarma del teléfono"
            u.startsWith(P) -> recursos[u.removePrefix(P)]?.first ?: "El de la alarma del teléfono"
            else -> Datos.de(c).tonoNom(l).ifEmpty { try { RingtoneManager.getRingtone(c, Uri.parse(u))?.getTitle(c) } catch (_: Exception) { null } ?: "Tono elegido" }
        }
    }
    fun igual(l: String) = if (grupoDeLugar(l) == "av") "El de los avisos y esperas" else "El de las alarmas de glucosa"

    /** Lo deja elegido. false: no se puede usar (no se abre, o pesa demasiado), y queda el de antes. Tarda: fuera del hilo principal. */
    fun elegir(c: Context, l: String, t: Tono): Boolean {
        val d = Datos.de(c); val f = copia(c, l)
        if (t.uri == IGUAL) { f.delete(); d.ponerTono(l, null, "") }
        else { if (t.uri.isEmpty() || t.uri.startsWith(P)) f.delete() else if (!copiar(c, t.uri, f)) return false; d.ponerTono(l, t.uri, t.nombre) }
        d.anotar("${if (l == "dia") "Tono de día" else if (l == "noche") "Tono de noche" else "Tono · " + titulo(l)}: ${t.nombre}"); return true
    }
    /** Para los elegidos con la versión anterior, que no guardaba la copia. */
    fun asegurar(c: Context) { for (l in LUGARES) { val u = uri(c, l); if (u.startsWith("content:") && !copia(c, l).exists()) copiar(c, u, copia(c, l)) } }

    private fun copiar(c: Context, uri: String, f: File): Boolean {
        val tmp = File(f.path + ".tmp"); var m: MediaPlayer? = null
        return try {
            c.contentResolver.openInputStream(Uri.parse(uri))!!.use { e -> tmp.outputStream().use { s -> val b = ByteArray(65536); var n = 0L; while (true) { val k = e.read(b); if (k < 0) break; n += k; if (n > MAX) throw Exception("grande"); s.write(b, 0, k) } } }
            m = MediaPlayer(); m.setDataSource(tmp.path); m.prepare(); if (m.duration == 0) throw Exception("vacío")
            tmp.renameTo(f)
        } catch (e: Exception) { tmp.delete(); false } finally { m?.release() }
    }

    /** Prepara el reproductor con ese sonido. Tira una excepción si no se puede. */
    fun poner(c: Context, m: MediaPlayer, uri: String) {
        if (uri.startsWith(P)) { val r = recursos[uri.removePrefix(P)] ?: throw Exception("no está"); c.resources.openRawResourceFd(r.second).use { m.setDataSource(it.fileDescriptor, it.startOffset, it.length) } }
        else m.setDataSource(c, Uri.parse(uri))
    }
    fun ponerElegido(c: Context, m: MediaPlayer, l: String) { val u = uri(c, l); val f = copia(c, l); if (!u.startsWith(P) && f.exists()) m.setDataSource(f.path) else poner(c, m, u) }
    const val RESPALDO = P + "urgente"
}
