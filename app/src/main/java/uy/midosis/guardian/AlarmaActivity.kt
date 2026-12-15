package uy.midosis.guardian

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Pantalla completa sobre el teléfono bloqueado. */
class AlarmaActivity : Activity() {
    private lateinit var caja: LinearLayout
    private var abriendo = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(24), dp(32), dp(24), dp(32)) }
        setContentView(caja)
        Alarma.alCambiar = { pintar() }
        pintar()
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); pintar() }
    override fun onDestroy() { Alarma.alCambiar = null; super.onDestroy() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() {} // volver no alcanza: hay que tocar un botón

    private fun pintar() {
        val a = Alarma.activa ?: run { if (!abriendo) finish(); return }
        val (arriba, abajo) = when (a.k) { "baja", "prueba" -> 0xFFE5484D.toInt() to 0xFF9E150F.toInt(); "sinDatos" -> 0xFF4A5B6E.toInt() to 0xFF202C39.toInt(); else -> 0xFFC96F05.toInt() to 0xFF8A4303.toInt() }
        caja.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(arriba, abajo))
        window.statusBarColor = arriba; window.navigationBarColor = abajo
        caja.removeAllViews()
        val (tit, txt) = Avisos.textos(this, a.k, a.l)
        texto(tit.substringBefore(" ·"), 28f, true)
        if (a.k != "sinDatos" && a.k != "prueba") texto("${Evaluador.valor(a.l)} ${Evaluador.flecha(a.l.tr)}", 110f, true)
        texto(txt, 20f, false)
        val baja = a.k == "baja"
        if (baja) boton("Abrir MIDOSIS", true, arriba) { abrirMidosis() }
        boton(if (baja) "Ya lo estoy tratando · silenciar 15 min" else "Entendido", !baja, arriba) { Alarma.atender(this) }
    }

    private fun abrirMidosis() {
        abriendo = true
        Alarma.atender(this) // el sonido para enseguida, aunque falte desbloquear
        val km = getSystemService(KeyguardManager::class.java)
        fun ir() { try { startActivity(Intent(Intent.ACTION_VIEW, Avisos.MIDOSIS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}; finish() }
        if (!km.isKeyguardLocked) { ir(); return }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { ir() }
            override fun onDismissCancelled() { finish() }
            override fun onDismissError() { finish() }
        })
    }
    private fun texto(t: String, sp: Float, negrita: Boolean) {
        caja.addView(TextView(this).apply { text = t; textSize = sp; setTextColor(Color.WHITE); gravity = Gravity.CENTER; includeFontPadding = false
            if (negrita) typeface = Typeface.create("sans-serif", Typeface.BOLD); if (sp > 60) { maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(48, sp.toInt(), 2, android.util.TypedValue.COMPLEX_UNIT_SP) } },
            LinearLayout.LayoutParams(-1, if (sp > 60) dp(140) else -2).apply { bottomMargin = dp(18) })
    }
    private fun boton(t: String, lleno: Boolean, tinta: Int, f: () -> Unit) {
        caja.addView(Button(this).apply { text = t; isAllCaps = false; textSize = 19f; stateListAnimator = null
            setTextColor(if (lleno) tinta else Color.WHITE)
            background = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); if (lleno) setColor(Color.WHITE) else { setColor(0x22FFFFFF); setStroke(dp(2), 0x99FFFFFF.toInt()) } }
            setOnClickListener { f() } }, LinearLayout.LayoutParams(-1, dp(72)).apply { topMargin = dp(12) })
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
