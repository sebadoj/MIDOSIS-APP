package uy.midosis.guardian

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager

/** Servicio permanente: en cada latido consulta la planilla, revisa las alarmas y actualiza lo que se ve. */
class GuardianService : Service() {
    private lateinit var hilo: HandlerThread
    private lateinit var mano: Handler
    @Volatile private var enCiclo = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        hilo = HandlerThread("guardian").also { it.start() }; mano = Handler(hilo.looper)
        Datos.de(this).anotar("Guardián en marcha"); Cronos.revisar(this, true)
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        mostrar()
        when (i?.action) {
            ATENDER -> Alarma.atender(this)
            REPONER -> {}
            PRUEBA -> Alarma.sonar(this, "prueba", Lectura(Datos.de(this).ahora(), 0, "", "PRUEBA"), i.getStringExtra("lugar"))
            else -> { Latido.programar(this); ciclo() }
        }
        return START_STICKY
    }

    private fun mostrar() {
        val n = Avisos.fijo(this)
        if (android.os.Build.VERSION.SDK_INT >= 34) startForeground(Avisos.FIJO, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(Avisos.FIJO, n)
    }

    private fun ciclo() {
        if (enCiclo) return
        enCiclo = true
        val w = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "midosis:ciclo"); w.acquire(60_000)
        mano.post {
            try { pasada(this); mostrar(); Widget.actualizar(this); alActualizar?.invoke()
            } catch (e: Exception) { Datos.de(this).anotar("Error en el ciclo: ${e.javaClass.simpleName}")
            } finally { enCiclo = false; if (w.isHeld) w.release(); MainActivity.visible?.glucosa() }
        }
    }

    override fun onDestroy() { hilo.quitSafely(); super.onDestroy() }

    companion object {
        const val CICLO = "uy.midosis.CICLO"; const val ATENDER = "uy.midosis.ATENDER"; const val REPONER = "uy.midosis.REPONER"; const val PRUEBA = "uy.midosis.PRUEBA"
        @Volatile var alActualizar: (() -> Unit)? = null

        fun arrancar(c: Context, accion: String = CICLO, lugar: String? = null): Boolean = try {
            c.startForegroundService(Intent(c, GuardianService::class.java).setAction(accion).apply { if (lugar != null) putExtra("lugar", lugar) }); true
        } catch (e: Exception) { Datos.de(c).anotar("Android no dejó arrancar el guardián: ${e.javaClass.simpleName}"); false }

        /** Aviso de un registro nuevo (solo en los celulares de la familia). Una HIPO deja puesta la alarma para volver a medir. */
        private fun registro(c: Context, d: Datos, a: org.json.JSONObject) {
            val hipo = a.optString("tipo") == "hipo"
            Avisos.registro(c, a.optLong("t"), a.optString("titulo"), a.optString("cuerpo"), a.optInt("hipo") == 1)
            d.anotar("Aviso: ${a.optString("titulo")}")
            val fin = a.optLong("fin")
            if (hipo && fin > System.currentTimeMillis()) Cronos.programar(c, "famhipo", fin, "HIPO: 15 MINUTOS", "Pasaron los 15 minutos de la ${a.optString("paso").lowercase()}. Hay que volver a medir la glicemia.")
            else if ((hipo && fin == 0L) || a.optInt("cancela") == 1) Cronos.cancelar(c, "famhipo")
            MainActivity.visible?.avisar()
        }

        @Synchronized fun pasada(c: Context) {
            val d = Datos.de(c); val t = System.currentTimeMillis()
            val hueco = t - d.ultimoCiclo
            if (d.ultimoCiclo > 0 && hueco > (d.cadaMin + 3) * Evaluador.MIN) d.anotar("HUECO: el guardián estuvo ${hueco / Evaluador.MIN} min sin correr")
            d.ultimoCiclo = t
            Cronos.revisar(c)
            if (!d.conectado) return
            val antes = d.error
            val nuevos = Planilla.actualizar(d); nuevos.forEach { registro(c, d, it) }
            MainActivity.visible?.glucosa() // la página la muestra ya; lo demás sigue
            if (nuevos.isNotEmpty()) { if (MainActivity.visible == null) Guardados.traer(c); Noche.llego(c) }
            Cola.mandar(c); Noche.revisar(c)
            if (d.error != antes) d.anotar(if (d.error.isEmpty()) "Conexión recuperada" else "Problema: ${Planilla.motivo(d)}")
            val l = d.lectura ?: return
            // Solo este hilo evalúa; la marca de cada alarma se relee por si justo la atendieron
            val e = d.avisado()
            val l2 = Evaluador.evaluar(Evaluador.efectivas(d.prefs, l), l, e, d.ahora(), Cronos.enHipo(c))
            d.guardarAvisado(e)
            listOf("baja", "bajando", "alta", "subiendo", "sinDatos").firstOrNull { it in l2 }?.let { Alarma.sonar(c, it, l) }
        }
    }
}
