package uy.midosis.guardian

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings

/**
 * La alarma que está sonando (una por vez). Usa el volumen de ALARMA: suena aunque el teléfono esté en silencio o vibrar.
 * Una baja sin atender suena 2 minutos, descansa y vuelve a los 3.
 */
object Alarma {
    data class Activa(val k: String, val l: Lectura, val desde: Long)
    @Volatile var activa: Activa? = null; private set
    private val escuchas = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    fun escuchar(f: () -> Unit) { escuchas.add(f) }
    fun dejar(f: () -> Unit) { escuchas.remove(f) }
    private fun avisar() { escuchas.forEach { it() } }
    private val orden = listOf("baja", "hipo15", "famhipo", "bajando", "grasa", "comer", "alta", "subiendo", "noche", "sinDatos", "prueba")
    private val mano = Handler(Looper.getMainLooper())
    private var musica: MediaPlayer? = null
    private var fin: Runnable? = null
    private var volumenAntes = -1
    private var despierto: PowerManager.WakeLock? = null

    private val ATRIB = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    /** lugar: solo en las pruebas, cuál se quiere oír (ver Tonos). Si no, el que toca por la hora y por lo que suena. */
    fun sonar(c0: Context, k: String, l: Lectura, lugar: String? = null) {
        val c = c0.applicationContext
        mano.post {
            val a = activa
            if (a != null && orden.indexOf(a.k) < orden.indexOf(k)) { 
                val d = Datos.de(c); d.anotar("ALARMA $k ${Evaluador.valor(l)}: ya sonaba ${a.k}")
                // Ninguna se pierde: vuelve al minuto, cuando la otra ya se atendió
                if (k in Cronos.CLAVES) Cronos.otraVez(c, k, 1, false) else if (a.k in Cronos.CLAVES) d.guardarAvisado(d.avisado().also { it[k] = 0L })
                return@post
            }
            if (a != null && a.k != k && a.k in Cronos.CLAVES) Cronos.otraVez(c, a.k, 1, false)
            callar(c)
            activa = Activa(k, l, System.currentTimeMillis())
            val seg = when (k) { "baja", "hipo15", "famhipo" -> 120L; "comer", "grasa", "noche" -> 60L; "sinDatos" -> 45L; "prueba" -> 60L; else -> 30L }
            despierto = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "midosis:alarma").apply { acquire((seg + 5) * 1000) }
            val n = if (lugar != null) lugar.endsWith("noche") else Datos.de(c).esNoche()
            val donde = lugar ?: Tonos.lugarDe(c, k, n); val grupo = if (lugar != null) Tonos.grupoDeLugar(lugar) else Tonos.grupo(k)
            Datos.de(c).anotar("ALARMA $k ${if (k in Cronos.CLAVES) "" else "${Evaluador.valor(l)} (lectura de las ${Datos.hora(l.t)}) "}· sonido de ${if (n) "noche" else "día"}${if (grupo == "av") " (avisos)" else ""}${if (donde.startsWith("x-")) " (propio)" else ""}")
            Avisos.nm(c).cancel(Avisos.ALARMA) // para que vuelva a abrir la pantalla completa
            Avisos.nm(c).cancel(Avisos.PASADA); AlarmaService.mostrar(c)
            sonido(c, donde, grupo, n); vibrar(c, k)
            fin = Runnable { vencida(c) }.also { mano.postDelayed(it, seg * 1000) }
            avisar()
        }
    }

    /** Alguien la atendió: silencio. Si sigue baja, vuelve a avisar a los 15 minutos. */
    fun atender(c0: Context) {
        val c = c0.applicationContext
        mano.post {
            val a = activa
            if (a != null) {
                val d = Datos.de(c)
                d.anotar("ALARMA ${a.k} atendida a los ${(System.currentTimeMillis() - a.desde) / 1000} s")
                if (a.k == "baja") d.guardarAvisado(d.avisado().also { it["baja"] = d.ahora() })
            }
            callar(c); activa = null; AlarmaService.sacar()
            Avisos.nm(c).cancel(Avisos.ALARMA); Avisos.nm(c).cancel(Avisos.PASADA)
            avisar()
        }
    }

    private fun vencida(c: Context) {
        val a = activa ?: return
        callar(c); activa = null; AlarmaService.sacar(); Avisos.nm(c).cancel(Avisos.ALARMA)
        val d = Datos.de(c)
        d.anotar("ALARMA ${a.k} sin atender")
        if (a.k in Cronos.CLAVES && !(a.k == "noche" && d.rol == "familia")) Cronos.otraVez(c, a.k, 3, true) // el de la noche, a la familia, una sola vez
        if (a.k == "baja") d.guardarAvisado(d.avisado().also { Evaluador.reintentarBaja(it, d.ahora()) })
        Avisos.nm(c).notify(Avisos.PASADA, Avisos.alarma(c, a.k, a.l, false)) // queda el aviso, sin sonido
        avisar()
    }

    private fun sonido(c: Context, lugar: String, grupo: String, noche: Boolean) {
        val d = Datos.de(c); val am = c.getSystemService(AudioManager::class.java)
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM); val quiero = Math.max(1, Math.round(max * d.volumen(grupo, noche) / 100f))
            volumenAntes = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, quiero, 0)
        } catch (e: Exception) { volumenAntes = -1; Datos.de(c).anotar("No se pudo subir el volumen de alarma") }
        fun probar(f: (MediaPlayer) -> Unit): Boolean {
            val m = MediaPlayer()
            return try { m.setAudioAttributes(ATRIB); f(m); m.isLooping = true; m.setWakeMode(c, PowerManager.PARTIAL_WAKE_LOCK); m.prepare(); m.start(); musica = m; true } catch (e: Exception) { m.release(); false }
        }
        // El elegido; si no se puede abrir (lo borraron), los del sistema; y si el teléfono no da ninguno, uno de los propios
        if (Tonos.uri(c, lugar).isNotEmpty()) { if (probar { Tonos.ponerElegido(c, it, lugar) }) return; d.anotar("No se pudo abrir el tono elegido: suena el del teléfono") }
        for (u in listOf(Settings.System.DEFAULT_ALARM_ALERT_URI, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))) if (u != null && probar { it.setDataSource(c, u) }) return
        if (probar { Tonos.poner(c, it, Tonos.RESPALDO) }) return
        // Sin ningún tono en el teléfono: un pitido propio
        try {
            val f = java.io.File(c.createDeviceProtectedStorageContext().cacheDir, "pitido.wav"); if (!f.exists()) f.writeBytes(Pitido.wav())
            musica = MediaPlayer().apply { setAudioAttributes(ATRIB); setDataSource(f.path); isLooping = true; prepare(); start() }
        } catch (e: Exception) { Datos.de(c).anotar("NO SE PUDO SONAR: ${e.javaClass.simpleName}") }
    }

    private fun vibrar(c: Context, k: String) {
        val v = c.getSystemService(Vibrator::class.java) ?: return
        val ef = VibrationEffect.createWaveform(if (k == "baja" || k == "hipo15" || k == "famhipo") longArrayOf(0, 900, 250, 900, 250, 900, 900) else longArrayOf(0, 500, 400, 500, 1200), 0)
        if (android.os.Build.VERSION.SDK_INT >= 33) v.vibrate(ef, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        else @Suppress("DEPRECATION") v.vibrate(ef, ATRIB)
    }

    private fun callar(c: Context) {
        fin?.let { mano.removeCallbacks(it) }; fin = null
        try { musica?.stop() } catch (_: Exception) {}
        musica?.release(); musica = null
        c.getSystemService(Vibrator::class.java)?.cancel()
        if (volumenAntes >= 0) { try { c.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, volumenAntes, 0) } catch (_: Exception) {}; volumenAntes = -1 }
        despierto?.let { if (it.isHeld) it.release() }; despierto = null
    }
}

object Pitido {
    /** WAV de 1,2 s: dos pitidos de 880 Hz. */
    fun wav(): ByteArray {
        val hz = 22050; val n = (hz * 1.2).toInt(); val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(hz).putInt(hz * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
        for (i in 0 until n) { val t = i.toDouble() / hz; val on = t < .3 || (t > .4 && t < .7); b.putShort(if (on) (Math.sin(2 * Math.PI * 880 * t) * 28000).toInt().toShort() else 0) }
        return b.array()
    }
}
