package uy.midosis.guardian

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.concurrent.thread

/** Elegir el sonido de un lugar (ver Tonos): los que trae MIDOSIS, los del teléfono o un archivo. Al tocar uno, se escucha al volumen elegido. */
class SonidosActivity : Activity() {
    private val lugar by lazy { intent.getStringExtra("lugar") ?: "dia" }
    private val propio by lazy { lugar.startsWith("x-") }
    private val d by lazy { Datos.de(this) }
    private val mano = Handler(Looper.getMainLooper())
    private var filas: List<Any> = emptyList() // String = título de grupo · Tono · Runnable con nombre (Accion)
    private class Accion(val nombre: String, val f: () -> Unit)
    private lateinit var elegido: Tono
    private lateinit var lista: ListView
    private lateinit var usar: Button
    private lateinit var msg: TextView
    private var musica: MediaPlayer? = null
    private var volumenAntes = -1
    private val parar = Runnable { callar() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        elegido = Tono(Tonos.nombre(this, lugar), Tonos.uri(this, lugar))
        val raiz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(12)) }
        raiz.addView(texto(Tonos.titulo(lugar), 26f, true))
        raiz.addView(texto("Tocá uno para escucharlo.", 15f, false, R.color.suave))
        lista = ListView(this).apply { divider = null; isVerticalScrollBarEnabled = true; adapter = adaptador; contentDescription = "Sonidos"
            setOnItemClickListener { _, _, i, _ -> when (val x = filas[i]) { is Tono -> { elegido = x; msg.text = ""; adaptador.notifyDataSetChanged(); tocar(x) }; is Accion -> { callar(); x.f() } } } }
        raiz.addView(lista, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })
        msg = texto("", 15f, false, R.color.baja); raiz.addView(msg)
        usar = boton("Usar este sonido", true) { guardar() }; raiz.addView(usar, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(6) })
        raiz.addView(boton("Cancelar", false) { finish() }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        setContentView(raiz); armar(emptyList(), emptyList(), emptyList(), true)
        thread {
            val a = Tonos.delTelefono(this, RingtoneManager.TYPE_ALARM); val r = Tonos.delTelefono(this, RingtoneManager.TYPE_RINGTONE); val n = Tonos.delTelefono(this, RingtoneManager.TYPE_NOTIFICATION)
            runOnUiThread { armar(a, r, n, false) }
        }
    }
    private fun armar(a: List<Tono>, r: List<Tono>, n: List<Tono>, cargando: Boolean) {
        val l = ArrayList<Any>()
        if (propio) { l.add("SIN UNO PROPIO"); l.add(Tono(Tonos.igual(lugar), Tonos.IGUAL)) }
        l.add("DE MIDOSIS"); l.addAll(Tonos.propios)
        l.add(if (cargando) "ALARMAS DEL TELÉFONO · BUSCANDO…" else "ALARMAS DEL TELÉFONO"); l.add(Tono("El de la alarma del teléfono", "")); l.addAll(a)
        if (r.isNotEmpty()) { l.add("TONOS DE LLAMADA"); l.addAll(r) }
        if (n.isNotEmpty()) { l.add("NOTIFICACIONES (CORTOS)"); l.addAll(n) }
        l.add("OTROS"); if (elegido.uri.startsWith("content:") && l.none { it is Tono && it.uri == elegido.uri }) l.add(elegido)
        l.add(Accion("Elegir un archivo de audio…") { abrir(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 8) })
        l.add(Accion("Abrir el selector del teléfono…") { abrir(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false).putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Sonido de la alarma"), 9) })
        filas = l; adaptador.notifyDataSetChanged()
    }
    private fun abrir(i: Intent, c: Int) { try { @Suppress("DEPRECATION") startActivityForResult(i, c) } catch (_: Exception) { msg.text = "Este teléfono no lo permite." } }
    @Deprecated("Deprecated in Java") override fun onActivityResult(c: Int, r: Int, i: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(c, r, i)
        if (r != RESULT_OK) return
        @Suppress("DEPRECATION") val u: Uri = (if (c == 8) i?.data else i?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)) ?: return
        val nom = try { if (c == 8) contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } else RingtoneManager.getRingtone(this, u)?.getTitle(this) } catch (_: Exception) { null }
        elegido = Tono((nom ?: "Tono elegido").substringBeforeLast('.').take(60), u.toString())
        filas = filas.toMutableList().also { l -> l.removeAll { it is Tono && it.uri == elegido.uri }; l.add(l.indexOf("OTROS") + 1, elegido) }
        adaptador.notifyDataSetChanged(); lista.setSelection(filas.indexOf(elegido)); tocar(elegido)
    }
    private fun guardar() {
        callar(); usar.isEnabled = false; msg.text = ""; val t = elegido
        thread { val ok = Tonos.elegir(applicationContext, lugar, t); runOnUiThread { usar.isEnabled = true; if (ok) finish() else msg.text = "Ese sonido no se puede usar. Elegí otro: sigue el de antes." } }
    }

    private fun tocar(t: Tono) {
        callar()
        if (Alarma.activa != null) return // está sonando una alarma de verdad
        val am = getSystemService(AudioManager::class.java); val m = MediaPlayer()
        try {
            m.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            val noche = if (propio) d.esNoche() else lugar.endsWith("noche"); val g = Tonos.grupoDeLugar(lugar); val del = Tonos.delGrupo(g, noche)
            val u = if (t.uri == Tonos.IGUAL) Tonos.uri(this, del) else t.uri
            if (u.isEmpty()) m.setDataSource(this, Settings.System.DEFAULT_ALARM_ALERT_URI) else if (t.uri == Tonos.IGUAL) Tonos.ponerElegido(this, m, del) else Tonos.poner(this, m, u)
            m.isLooping = true; m.prepare()
            volumenAntes = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, maxOf(1, Math.round(am.getStreamMaxVolume(AudioManager.STREAM_ALARM) * d.volumen(g, noche) / 100f)), 0)
            m.start(); musica = m; mano.postDelayed(parar, 8_000)
        } catch (_: Exception) { m.release(); callar(); msg.text = "Ese sonido no se puede abrir. Elegí otro." }
    }
    private fun callar() {
        mano.removeCallbacks(parar); try { musica?.stop() } catch (_: Exception) {}; musica?.release(); musica = null
        if (volumenAntes >= 0) { if (Alarma.activa == null) try { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, volumenAntes, 0) } catch (_: Exception) {}; volumenAntes = -1 }
    }
    override fun onPause() { callar(); super.onPause() }

    private val adaptador = object : BaseAdapter() {
        override fun getCount() = filas.size
        override fun getItem(i: Int) = filas[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun isEnabled(i: Int) = filas[i] !is String
        override fun areAllItemsEnabled() = false
        override fun getViewTypeCount() = 1
        override fun getView(i: Int, v: View?, p: ViewGroup?): View {
            val x = filas[i]; val t = (v as? TextView) ?: TextView(this@SonidosActivity)
            val si = x is Tono && x.uri == elegido.uri
            t.text = when (x) { is Tono -> (if (si) "●  " else "○  ") + x.nombre; is Accion -> x.nombre; else -> x.toString() }
            t.textSize = if (x is String) 13f else 18f; t.typeface = Typeface.create("sans-serif", if (x is String || si) Typeface.BOLD else Typeface.NORMAL)
            t.setTextColor(getColor(if (x is String) R.color.suave else if (si || x is Accion) R.color.acento else R.color.tinta))
            t.setPadding(dp(10), dp(if (x is String) 20 else 14), dp(10), dp(if (x is String) 4 else 14)); t.isSelected = si
            t.background = if (si) GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(getColor(R.color.tarjeta)); setStroke(dp(1), getColor(R.color.acento)) } else null
            return t
        }
    }
    private fun texto(t: String, sp: Float, n: Boolean, col: Int = R.color.tinta) = TextView(this).apply { text = t; textSize = sp; setTextColor(getColor(col)); if (n) typeface = Typeface.create("sans-serif", Typeface.BOLD) }
    private fun boton(t: String, lleno: Boolean, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; textSize = 17f; stateListAnimator = null; gravity = Gravity.CENTER
        setTextColor(getColor(if (lleno) R.color.tarjeta else R.color.acento)); background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); if (lleno) setColor(getColor(R.color.acento)) else { setColor(getColor(R.color.tarjeta)); setStroke(dp(1), getColor(R.color.linea)) } }
        setOnClickListener { f() } }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
