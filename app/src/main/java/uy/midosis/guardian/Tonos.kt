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

    /** Copia propia del elegido: suena igual recién prendido el teléfono, y aunque lo borren o una actualización lo cambie de lugar. */
    private fun copia(c: Context, noche: Boolean) = File(c.createDeviceProtectedStorageContext().filesDir, if (noche) "tono-noche" else "tono-dia")

    fun uri(c: Context, noche: Boolean) = Datos.de(c).let { if (noche) it.tonoNoche else it.tonoDia }
    fun nombre(c: Context, noche: Boolean): String {
        val d = Datos.de(c); val u = uri(c, noche)
        return when {
            u.isEmpty() -> "El de la alarma del teléfono"
            u.startsWith(P) -> recursos[u.removePrefix(P)]?.first ?: "El de la alarma del teléfono"
            else -> (if (noche) d.tonoNocheNom else d.tonoDiaNom).ifEmpty { try { RingtoneManager.getRingtone(c, Uri.parse(u))?.getTitle(c) } catch (_: Exception) { null } ?: "Tono elegido" }
        }
    }

    /** Lo deja elegido. false: no se puede usar (no se abre, o pesa demasiado), y queda el de antes. Tarda: fuera del hilo principal. */
    fun elegir(c: Context, noche: Boolean, t: Tono): Boolean {
        val d = Datos.de(c); val f = copia(c, noche)
        if (t.uri.isEmpty() || t.uri.startsWith(P)) f.delete() else if (!copiar(c, t.uri, f)) return false
        if (noche) { d.tonoNocheNom = t.nombre; d.tonoNoche = t.uri } else { d.tonoDiaNom = t.nombre; d.tonoDia = t.uri }
        d.anotar("Tono de ${if (noche) "noche" else "día"}: ${t.nombre}"); return true
    }
    /** Para los elegidos con la versión anterior, que no guardaba la copia. */
    fun asegurar(c: Context) { for (n in listOf(true, false)) { val u = uri(c, n); if (u.startsWith("content:") && !copia(c, n).exists()) copiar(c, u, copia(c, n)) } }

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
    fun ponerElegido(c: Context, m: MediaPlayer, noche: Boolean) { val u = uri(c, noche); val f = copia(c, noche); if (!u.startsWith(P) && f.exists()) m.setDataSource(f.path) else poner(c, m, u) }
    const val RESPALDO = P + "urgente"
}
