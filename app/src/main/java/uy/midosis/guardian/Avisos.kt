package uy.midosis.guardian

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Icon

/** Notificación fija con el valor y notificación de alarma. */
object Avisos {
    const val FIJO = 1
    const val ALARMA = 2
    private const val CH_VALOR = "valor"
    private const val CH_ALARMA = "alarma_v1"
    private const val CH_REGISTROS = "registros_v1"
    private const val CH_HIPO = "registros_hipo_v1"

    fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)!!

    fun canales(c: Context) {
        nm(c).createNotificationChannel(NotificationChannel(CH_VALOR, "Glucosa siempre a la vista", NotificationManager.IMPORTANCE_LOW).apply {
            description = "El valor del sensor, fijo en la barra y en la pantalla bloqueada"
            setShowBadge(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        nm(c).createNotificationChannel(NotificationChannel(CH_REGISTROS, "Avisos de registros", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Cada dosis, comida o lectura que se registra en MIDOSIS"; lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        nm(c).createNotificationChannel(NotificationChannel(CH_HIPO, "Avisos de hipoglicemia", NotificationManager.IMPORTANCE_HIGH).apply { description = "Cuando se registra una hipoglicemia"; enableVibration(true); vibrationPattern = longArrayOf(0, 900, 250, 900, 250, 900); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        nm(c).createNotificationChannel(NotificationChannel(CH_ALARMA, "Alarmas", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Pantalla completa. El sonido lo pone la app por el volumen de alarma"
            setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
    }

    /** Los registros de la persona que usa el sensor, en los celulares de la familia. */
    fun registro(c: Context, t: Long, titulo: String, cuerpo: String, hipo: Boolean) {
        nm(c).notify("registro", (t % 100_000).toInt() + 1000, Notification.Builder(c, if (hipo) CH_HIPO else CH_REGISTROS).setSmallIcon(R.drawable.ic_gota).setContentTitle(titulo).setContentText(cuerpo)
            .setStyle(Notification.BigTextStyle().bigText(cuerpo)).setColor(color(if (hipo) "baja" else "ok")).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setShowWhen(true).setWhen(t - Datos.de(c).desfase).setContentIntent(abrirApp(c)).apply { if (modo == 2) setGroup("registros") }.build())
        if (modo == 2) nm(c).notify("registro", 999, Notification.Builder(c, CH_REGISTROS).setSmallIcon(R.drawable.ic_gota).setGroup("registros").setGroupSummary(true).setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN).setAutoCancel(true).setContentIntent(abrirApp(c)).build())
    }
    fun midosis(c: Context, evento: String = ""): Intent = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (evento.isNotEmpty()) putExtra("evento", evento) }

    private fun servicio(c: Context, accion: String, cod: Int) = PendingIntent.getForegroundService(c, cod,
        Intent(c, GuardianService::class.java).setAction(accion), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun abrirApp(c: Context): PendingIntent = PendingIntent.getActivity(c, 10,
        midosis(c), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun pantallaAlarma(c: Context): PendingIntent = PendingIntent.getActivity(c, 11,
        Intent(c, AlarmaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun color(e: String) = when (e) { "ok" -> 0xFF0B7A53.toInt(); "alta" -> 0xFFA84A06.toInt(); "baja" -> 0xFFBE1B1B.toInt(); else -> 0xFF3F5061.toInt() }

    /** Ícono de la barra: el número mismo. Sin lectura fresca, "--". */
    private fun icono(txt: String): Icon {
        val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); textAlign = Paint.Align.CENTER; textSize = 78f }
        while (p.measureText(txt) > 96f) p.textSize -= 2f
        Canvas(b).drawText(txt, 48f, 48f - (p.ascent() + p.descent()) / 2, p)
        return Icon.createWithBitmap(b)
    }

    fun fijo(c: Context): Notification {
        val d = Datos.de(c); val l = d.lectura; val ahora = d.ahora(); val e = Evaluador.estado(l, ahora)
        val n = Notification.Builder(c, CH_VALOR).setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(abrirApp(c)).setDeleteIntent(servicio(c, GuardianService.REPONER, 12))
            .setColor(color(e)).setColorized(true)
        if (android.os.Build.VERSION.SDK_INT >= 31) n.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        when {
            !d.conectado -> n.setSmallIcon(icono("--")).setContentTitle("MIDOSIS").setContentText("Abrila para conectarla con la planilla").setShowWhen(false)
            l == null -> n.setSmallIcon(icono("--")).setContentTitle("Sin lecturas todavía").setContentText(Planilla.motivo(d)).setShowWhen(false)
            e == "vieja" -> n.setSmallIcon(icono("--")).setContentTitle("SIN DATOS · la última fue ${Evaluador.valor(l)} a las ${Datos.hora(l.t)}")
                .setContentText("No es el valor de ahora. " + Planilla.motivo(d)).setStyle(Notification.BigTextStyle().bigText("No es el valor de ahora. " + Planilla.motivo(d)))
                .setShowWhen(true).setWhen(l.t - d.desfase).setUsesChronometer(true)
            else -> n.setSmallIcon(icono(Evaluador.valor(l))).setContentTitle("${Evaluador.valor(l)} ${Evaluador.flecha(l.tr)}   " + when (e) { "baja" -> "BAJA"; "alta" -> "ALTA"; else -> "En rango" })
                .setContentText("Sensor, ${Datos.hora(l.t)}" + if (d.error.isNotEmpty()) " · " + Planilla.motivo(d) else "")
                // El contador corre solo: si Android frenara la app, igual se ve cuánto hace de la lectura
                .setShowWhen(true).setWhen(l.t - d.desfase).setUsesChronometer(true)
        }
        return n.build()
    }

    @Volatile var modo = 0
    fun alarma(c: Context, k: String, l: Lectura, sonando: Boolean): Notification {
        val (tit, txt) = textos(c, k, l)
        val n = Notification.Builder(c, CH_ALARMA).setSmallIcon(R.drawable.ic_gota).setContentTitle(tit).setContentText(txt).setStyle(Notification.BigTextStyle().bigText(txt))
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setColor(color(if (k == "baja" || k == "hipo15" || k == "famhipo") "baja" else if (k == "comer") "ok" else if (k == "sinDatos") "vieja" else "alta")).setColorized(true)
            .setContentIntent(pantallaAlarma(c)).setDeleteIntent(servicio(c, GuardianService.ATENDER, 13)).setOngoing(sonando).setOnlyAlertOnce(!sonando)
            .addAction(Notification.Action.Builder(null, if (k == "baja") "Silenciar 15 min" else "Entendido", servicio(c, GuardianService.ATENDER, 14)).build())
        if (modo == 3) n.setGroup("alarma").setGroupSummary(true)
        if (modo == 4) n.setGroup("alarma")
        if (sonando) n.setFullScreenIntent(pantallaAlarma(c), true)
        return n.build()
    }

    fun textos(c: Context, k: String, l: Lectura): Pair<String, String> {
        val d = Datos.de(c); val p = d.prefs; val v = Evaluador.valor(l); val f = Evaluador.flecha(l.tr)
        val cuando = "Sensor, ${Datos.hora(l.t)} · ${Evaluador.hace(d.ahora() - l.t)}."
        return when (k) {
            "baja" -> "BAJA · $v $f" to "Menos de ${p.baja} mg/dL. $cuando"
            "alta" -> "ALTA · $v $f" to "Más de ${p.alta} mg/dL. $cuando"
            "bajando" -> "BAJANDO RÁPIDO · $v ↓" to cuando
            "subiendo" -> "SUBIENDO RÁPIDO · $v ↑" to cuando
            "sinDatos" -> "SIN DATOS del sensor" to "La última lectura fue $v a las ${Datos.hora(l.t)}, ${Evaluador.hace(d.ahora() - l.t)}. ${Planilla.motivo(d)} Medí con el dedo si hace falta."
            in Cronos.CLAVES -> Cronos.textos(c, k)
            else -> "PRUEBA de alarma" to "Así suena y se ve. No es una lectura."
        }
    }
}
