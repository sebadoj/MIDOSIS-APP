package uy.midosis.guardian

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var raiz: LinearLayout
    private lateinit var ahora: LinearLayout
    private lateinit var permisos: LinearLayout
    private val mano = Handler(Looper.getMainLooper())
    private val d by lazy { Datos.de(this) }
    private val tic = object : Runnable { override fun run() { pintarAhora(); mano.postDelayed(this, 10_000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        raiz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(40)) }
        setContentView(ScrollView(this).apply { addView(raiz); isFocusableInTouchMode = true })
        armar()
    }
    override fun onResume() {
        super.onResume()
        GuardianService.alActualizar = { mano.post { pintarAhora() } }
        if (d.conectado) GuardianService.arrancar(this)
        pintarPermisos(); mano.post(tic)
    }
    override fun onPause() { GuardianService.alActualizar = null; mano.removeCallbacks(tic); super.onPause() }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { pintarPermisos(); if (d.conectado) GuardianService.arrancar(this) }

    private fun armar() {
        raiz.removeAllViews()
        texto(raiz, "MIDOSIS Guardián", 26f, true)
        texto(raiz, "Versión ${BuildConfig.VERSION_NAME} · de prueba", 13f, false, R.color.suave)
        if (!d.conectado) { conectar(); return }
        ahora = tarjeta()
        permisos = tarjeta()
        alarmas()
        sonidos()
        val t = tarjeta(); titulo(t, "Este celular")
        boton(t, "Ver la bitácora", false) { bitacora() }
        boton(t, "Cambiar la conexión", false) {
            AlertDialog.Builder(this).setTitle("¿Desconectar este celular?").setMessage("Hasta volver a conectarlo no muestra la glucosa ni suena.").setNegativeButton("No", null)
                .setPositiveButton("Desconectar") { _, _ -> d.clave = ""; d.lectura = null; d.serie = "[]"; d.anotar("Desconectado a mano"); GuardianService.arrancar(this); armar() }.show()
        }
        pintarAhora(); pintarPermisos()
    }

    /* ---- Conexión ---- */
    private fun conectar() {
        val t = tarjeta(); titulo(t, "Conectar con la planilla")
        texto(t, "Los mismos datos que en MIDOSIS → SISTEMA → Registro familiar. Usá la clave de la familia en todos los celulares: el guardián solo lee.", 15f, false, R.color.suave)
        val u = campo(t, "Dirección (termina en /exec)", d.url, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val k = campo(t, "Clave de la familia", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val m = TextView(this).apply { textSize = 15f; setTextColor(getColor(R.color.baja)) }
        lateinit var b: Button
        b = boton(t, "Conectar", true) {
            val url = u.text.toString().trim(); val cl = k.text.toString().trim()
            if (!Planilla.direccionOk(url)) { m.text = "La dirección tiene que empezar con https://script.google.com y terminar en /exec."; return@boton }
            if (cl.isEmpty()) { m.text = "Falta la clave."; return@boton }
            b.isEnabled = false; m.text = "Conectando…"
            val u0 = d.url; val c0 = d.clave
            thread {
                d.url = url; d.clave = cl
                val err = try { Planilla.pedir(d, "probar"); null } catch (e: Exception) { e.message ?: "No se pudo conectar" }
                if (err != null) { d.url = u0; d.clave = c0 }
                runOnUiThread { if (err != null) { m.text = err; b.isEnabled = true } else { d.anotar("Conectado"); pedirNotif(); GuardianService.arrancar(this); armar() } }
            }
        }
        t.addView(m)
    }

    /* ---- Lectura ---- */
    private fun pintarAhora() {
        if (!d.conectado || !::ahora.isInitialized) return
        val l = d.lectura; val h = d.ahora(); val e = Evaluador.estado(l, h)
        val col = getColor(when (e) { "ok" -> R.color.ok; "alta" -> R.color.alta; "baja" -> R.color.baja; else -> R.color.vieja })
        ahora.removeAllViews(); ahora.gravity = Gravity.CENTER_HORIZONTAL
        texto(ahora, when (e) { "ok" -> "EN RANGO"; "alta" -> "ALTA"; "baja" -> "BAJA"; else -> "SIN DATOS" }, 15f, true).setTextColor(col)
        texto(ahora, if (l == null) "---" else "${Evaluador.valor(l)} ${if (e == "vieja") "" else Evaluador.flecha(l.tr)}".trim(), 84f, true).apply { setTextColor(if (e == "vieja" || l == null) getColor(R.color.suave) else getColor(R.color.tinta)); gravity = Gravity.CENTER; if (e == "vieja") alpha = .5f }
        texto(ahora, if (l == null) Planilla.motivo(d) else (if (e == "vieja") "Última lectura " else "") + Evaluador.hace(h - l.t) + " · " + Datos.hora(l.t), 18f, true).gravity = Gravity.CENTER
        if (l != null && (e == "vieja" || d.error.isNotEmpty())) texto(ahora, (if (e == "vieja") "No es el valor de ahora. " else "") + Planilla.motivo(d), 15f, false, R.color.suave).gravity = Gravity.CENTER
        val p = d.puntos(h - 6 * 60 * Evaluador.MIN)
        if (p.isNotEmpty()) {
            ahora.addView(ImageView(this).apply { setImageBitmap(Widget.grafico(p, h - 6 * 60 * Evaluador.MIN, h, 960, 300, getColor(R.color.acento), (getColor(R.color.ok) and 0xFFFFFF) or 0x22000000, 7f)); adjustViewBounds = true; contentDescription = "Glucosa de las últimas 6 horas" }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            texto(ahora, "Últimas 6 horas · la franja es 70 a 180", 12f, false, R.color.suave)
        }
        boton(ahora, "Abrir MIDOSIS", true) { try { startActivity(Intent(Intent.ACTION_VIEW, Avisos.MIDOSIS)) } catch (_: Exception) {} }
        texto(ahora, if (d.ultimaConsultaOk > 0) "Última consulta a la planilla: ${Datos.hora(d.ultimaConsultaOk)}" else "Todavía no pudo consultar la planilla", 13f, false, R.color.suave)
    }

    /* ---- Permisos: sin estos, no es confiable ---- */
    private fun pintarPermisos() {
        if (!d.conectado || !::permisos.isInitialized) return
        permisos.removeAllViews(); titulo(permisos, "Para que suene siempre")
        val nm = getSystemService(NotificationManager::class.java); val paq = Uri.parse("package:$packageName")
        val lista = ArrayList<Triple<String, Boolean, () -> Unit>>()
        lista.add(Triple("Notificaciones", nm.areNotificationsEnabled()) { pedirNotif() })
        lista.add(Triple("Batería sin restricciones", getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) { ir(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, paq)) })
        if (Build.VERSION.SDK_INT >= 34) lista.add(Triple("Pantalla completa con el teléfono bloqueado", nm.canUseFullScreenIntent()) { ir(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, paq)) })
        if (Build.VERSION.SDK_INT >= 31) lista.add(Triple("Alarmas exactas", getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) { ir(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, paq)) })
        val falta = lista.any { !it.second }
        texto(permisos, if (falta) "Falta activar lo que está en rojo." else "Todo activado ✓", 16f, true).setTextColor(getColor(if (falta) R.color.baja else R.color.ok))
        for ((n, si, f) in lista) {
            val r = fila(permisos)
            r.addView(TextView(this).apply { text = (if (si) "✓  " else "✗  ") + n; textSize = 16f; setTextColor(getColor(if (si) R.color.tinta else R.color.baja)) }, LinearLayout.LayoutParams(0, -2, 1f))
            if (!si) r.addView(chico("Activar", f))
        }
        texto(permisos, "En Samsung, además: Ajustes → Batería → Límites de uso en segundo plano → Aplicaciones sin autosuspensión (o «nunca suspendidas») → + → MIDOSIS Guardián.", 14f, false, R.color.suave)
        boton(permisos, "Abrir ajustes de batería", false) { ir(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
    }
    private fun pedirNotif() {
        val p = Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED && !d.bitacora().any { it.endsWith("Pedido de notificaciones") }) { d.anotar("Pedido de notificaciones"); requestPermissions(arrayOf(p), 1) }
        else if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled()) ir(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }
    private fun ir(i: Intent) { try { startActivity(i) } catch (_: Exception) { try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } catch (_: Exception) {} } }

    /* ---- Alarmas ---- */
    /* ---- Sonido de día y de noche ---- */
    private var tonoDe = false // cuál se está eligiendo: true = noche
    private val nomTono = HashMap<Boolean, Button>()
    private fun tono(noche: Boolean) = if (noche) d.tonoNoche else d.tonoDia
    private fun nombreTono(noche: Boolean): String {
        val u = tono(noche); if (u.isEmpty()) return "El de la alarma del teléfono"
        return try { RingtoneManager.getRingtone(this, Uri.parse(u))?.getTitle(this) ?: "Tono elegido" } catch (_: Exception) { "Tono elegido" }
    }
    private fun sonidos() {
        val t = tarjeta(); titulo(t, "Sonido de las alarmas")
        texto(t, "Uno para el día y otro para la noche. Suenan aunque el teléfono esté en silencio.", 14f, false, R.color.suave)
        val cual = TextView(this).apply { textSize = 14f; setTextColor(getColor(R.color.ok)) }
        lateinit var horas: Array<Button>
        fun pintarCual() {
            horas[0].text = "De noche desde las ${Datos.hm(d.nocheDesde)}"; horas[1].text = "Hasta las ${Datos.hm(d.nocheHasta)}"
            cual.text = if (d.nocheDesde == d.nocheHasta) "Las dos horas son iguales: suena siempre el de día." else "Ahora vale el de ${if (d.esNoche()) "noche" else "día"}."
        }
        for (noche in listOf(false, true)) {
            texto(t, if (noche) "NOCHE" else "DÍA", 18f, true).setPadding(0, dp(14), 0, 0)
            nomTono[noche] = boton(t, "", false) {
                tonoDe = noche
                try {
                    @Suppress("DEPRECATION") startActivityForResult(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, if (noche) "Sonido de noche" else "Sonido de día").putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, if (tono(noche).isEmpty()) Settings.System.DEFAULT_ALARM_ALERT_URI else Uri.parse(tono(noche))), 7)
                } catch (_: Exception) { cual.text = "Este teléfono no tiene para elegir tonos." }
            }
            val min = if (noche) Datos.NOCHE_MIN else Datos.DIA_MIN
            val lb = texto(t, "", 15f, false)
            fun vol() = if (noche) d.volumenNoche else d.volumenDia
            fun pintar() { nomTono[noche]!!.text = "♪  " + nombreTono(noche); lb.text = "Volumen: ${vol()} %" }
            t.addView(SeekBar(this).apply { max = 100 - min; progress = vol() - min; contentDescription = "Volumen de " + if (noche) "noche" else "día"
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, v: Int, u: Boolean) { if (u) { if (noche) d.volumenNoche = min + v else d.volumenDia = min + v; pintar() } }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) { d.anotar("Volumen de ${if (noche) "noche" else "día"}: ${vol()} %") } }) }, LinearLayout.LayoutParams(-1, dp(48)))
            boton(t, if (noche) "Probar el de noche" else "Probar el de día", false) { GuardianService.arrancar(this, GuardianService.PRUEBA, noche) }
            pintar()
        }
        fun hora(desde: Boolean): Button = boton(t, "", false) {
            val v = if (desde) d.nocheDesde else d.nocheHasta
            TimePickerDialog(this, { _, h, mi -> if (desde) d.nocheDesde = h * 60 + mi else d.nocheHasta = h * 60 + mi; d.anotar("Noche: de ${Datos.hm(d.nocheDesde)} a ${Datos.hm(d.nocheHasta)}"); pintarCual() }, v / 60, v % 60, true).show()
        }
        texto(t, "HORARIO", 18f, true).setPadding(0, dp(14), 0, 0)
        horas = arrayOf(hora(true), hora(false))
        t.addView(cual); pintarCual()
    }
    @Deprecated("Deprecated in Java") override fun onActivityResult(c: Int, r: Int, i: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(c, r, i)
        if (c != 7 || r != RESULT_OK) return
        @Suppress("DEPRECATION") val u: Uri? = i?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        val v = if (u == null || u == Settings.System.DEFAULT_ALARM_ALERT_URI) "" else u.toString()
        if (tonoDe) d.tonoNoche = v else d.tonoDia = v
        nomTono[tonoDe]?.text = "♪  " + nombreTono(tonoDe); d.anotar("Tono de ${if (tonoDe) "noche" else "día"}: ${nombreTono(tonoDe)}")
    }

    private fun alarmas() {
        val t = tarjeta(); titulo(t, "Alarmas de este celular")
        texto(t, "Son propias del guardián: no cambian las de MIDOSIS. Elegí los mismos valores.", 14f, false, R.color.suave)
        val m = TextView(this).apply { textSize = 14f }
        fun ok(x: String) { m.setTextColor(getColor(R.color.ok)); m.text = x }
        fun numero(nom: String, uni: String, min: Int, max: Int, con: Boolean, ver: (Prefs) -> Int, poner: (Prefs, Int) -> Prefs, def: Int) {
            val r = fila(t); val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            r.addView(col, LinearLayout.LayoutParams(0, -2, 1f)); texto(col, nom, 17f, true); texto(col, uni, 13f, false, R.color.suave)
            var ultimo = ver(d.prefs).let { if (it == 0) def else it }
            val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(ultimo.toString()); textSize = 19f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD; isEnabled = ver(d.prefs) != 0; contentDescription = nom; setSelectAllOnFocus(true) }
            fun guardar() {
                val v = e.text.toString().toIntOrNull()
                if (v == null || v < min || v > max) { e.setText(ultimo.toString()); m.setTextColor(getColor(R.color.baja)); m.text = "$nom: entre $min y $max. Quedó en $ultimo."; return }
                if (v != ultimo) { ultimo = v; d.prefs = poner(d.prefs, v); ok("Guardado ✓"); d.anotar("$nom: $v"); GuardianService.arrancar(this) }
            }
            e.setOnFocusChangeListener { _, f -> if (!f) guardar() }
            e.setOnEditorActionListener { _, _, _ -> guardar(); e.clearFocus(); false }
            r.addView(e, LinearLayout.LayoutParams(dp(78), dp(52)))
            if (con) r.addView(Switch(this).apply { isChecked = ver(d.prefs) != 0; contentDescription = nom; setOnCheckedChangeListener { _, s -> d.prefs = poner(d.prefs, if (s) ultimo else 0); e.isEnabled = s; ok("Guardado ✓"); d.anotar("$nom: ${if (s) "prendida" else "apagada"}") } }, LinearLayout.LayoutParams(dp(64), -2))
            else r.addView(TextView(this).apply { text = "Siempre\nprendida"; textSize = 11f; gravity = Gravity.CENTER; setTextColor(getColor(R.color.ok)) }, LinearLayout.LayoutParams(dp(64), -2))
        }
        fun llave(nom: String, sub: String, ver: (Prefs) -> Int, poner: (Prefs, Int) -> Prefs) {
            val r = fila(t); val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            r.addView(col, LinearLayout.LayoutParams(0, -2, 1f)); texto(col, nom, 17f, true); texto(col, sub, 13f, false, R.color.suave)
            r.addView(Switch(this).apply { isChecked = ver(d.prefs) != 0; contentDescription = nom; setOnCheckedChangeListener { _, s -> d.prefs = poner(d.prefs, if (s) 1 else 0); ok("Guardado ✓"); d.anotar("$nom: ${if (s) "prendida" else "apagada"}") } }, LinearLayout.LayoutParams(dp(64), -2))
        }
        numero("Baja", "Menos de (mg/dL)", 70, 100, false, { it.baja }, { p, v -> p.copy(baja = v) }, 70)
        numero("Alta", "Más de (mg/dL)", 150, 400, true, { it.alta }, { p, v -> p.copy(alta = v) }, 250)
        llave("Bajando rápido ↓", "Flecha para abajo", { it.bajando }, { p, v -> p.copy(bajando = v) })
        llave("Subiendo rápido ↑", "Flecha para arriba", { it.subiendo }, { p, v -> p.copy(subiendo = v) })
        numero("Sin datos", "Minutos sin lecturas. Si lo último fue una baja, avisa a los 15", 15, 120, true, { it.sinDatos }, { p, v -> p.copy(sinDatos = v) }, 30)
        t.addView(m)
        boton(t, "Probar bloqueado: suena en 15 segundos", false) {
            ok("Bloqueá el teléfono ahora.")
            val w = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "midosis:prueba"); w.acquire(20_000)
            val c = applicationContext; Handler(Looper.getMainLooper()).postDelayed({ Alarma.sonar(c, "prueba", Lectura(d.ahora(), 0, "", "PRUEBA")) }, 15_000)
        }
        texto(t, "Las alarmas de la app del sensor quedan prendidas. El guardián depende de internet y de la app del sensor.", 14f, false, R.color.suave)
    }

    private fun bitacora() {
        val t = "MIDOSIS Guardián ${BuildConfig.VERSION_NAME} · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}\n\n" + d.bitacora().joinToString("\n")
        AlertDialog.Builder(this).setTitle("Bitácora").setMessage(t).setPositiveButton("Cerrar", null)
            .setNeutralButton("Compartir") { _, _ -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Compartir la bitácora")) }.show()
    }

    /* ---- Piezas ---- */
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun tarjeta() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(18))
        background = GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(getColor(R.color.tarjeta)); setStroke(dp(1), getColor(R.color.linea)) }
        raiz.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
    }
    private fun titulo(p: ViewGroup, t: String) = texto(p, t.uppercase(), 13f, true, R.color.suave)
    private fun texto(p: ViewGroup, t: String, sp: Float, negrita: Boolean, color: Int = R.color.tinta) = TextView(this).apply {
        text = t; textSize = sp; setTextColor(getColor(color)); if (negrita) typeface = Typeface.create("sans-serif", Typeface.BOLD); setPadding(0, dp(3), 0, dp(3)); if (sp > 60) includeFontPadding = false
        p.addView(this, LinearLayout.LayoutParams(-1, -2))
        if (p !== ahoraO()) return@apply
        gravity = Gravity.CENTER
    }
    private fun ahoraO(): View? = if (::ahora.isInitialized) ahora else null
    private fun fila(p: ViewGroup) = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(8)); p.addView(this, LinearLayout.LayoutParams(-1, -2)) }
    private fun campo(p: ViewGroup, t: String, v: String, tipo: Int): EditText {
        texto(p, t, 15f, true)
        return EditText(this).apply { setText(v); inputType = tipo; textSize = 16f; contentDescription = t; isSaveEnabled = false; p.addView(this, LinearLayout.LayoutParams(-1, dp(54))) }
    }
    private fun boton(p: ViewGroup, t: String, lleno: Boolean, f: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 17f; stateListAnimator = null
        setTextColor(if (lleno) getColor(R.color.tarjeta) else getColor(R.color.acento))
        background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); if (lleno) setColor(getColor(R.color.acento)) else { setColor(getColor(R.color.tarjeta)); setStroke(dp(1), getColor(R.color.linea)) } }
        setOnClickListener { f() }; p.addView(this, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(10) })
    }
    private fun chico(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; textSize = 15f; backgroundTintList = ColorStateList.valueOf(getColor(R.color.acento)); setTextColor(getColor(R.color.tarjeta)); setOnClickListener { f() } }
}
