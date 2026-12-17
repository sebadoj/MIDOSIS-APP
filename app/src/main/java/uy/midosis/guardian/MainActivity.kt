package uy.midosis.guardian

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.io.File

/**
 * MIDOSIS completa. Es la misma web de siempre (se actualiza sola), más un puente con el teléfono: alarmas, cuentas regresivas, micrófono y fotos.
 * Si no hay internet la primera vez, o la publicada es más vieja que la que trae adentro, usa la copia que viene adentro de la app, con la misma dirección y los mismos datos guardados.
 */
class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var tapa: LinearLayout
    private val mano = Handler(Looper.getMainLooper())
    private val d by lazy { Datos.de(this) }
    private var lista = false       // la página ya tiene el puente andando
    private var pedida = false
    private var cambiando = false   // pasando a la copia: los avisos de la página anterior ya no cuentan
    private var evento: String? = null
    private var eventoEn = 0L
    private var pideArchivo: ValueCallback<Array<Uri>>? = null
    private var foto: Pair<File, Uri>? = null
    private var pideVoz = false
    private val voz by lazy { Voz(applicationContext, { t, x -> js("window.__midosisVoz&&__midosisVoz(${JSONObject().put("t", t).put("x", x)})") }, { js("window.__midosisDijo&&__midosisDijo()") }) }
    private val escuchaAlarma: () -> Unit = { mano.post { alarma() } }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        web = WebView(this); web.setBackgroundColor(getColor(R.color.fondo))
        web.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; mediaPlaybackRequiresUserGesture = false; textZoom = 100; allowFileAccess = false; allowContentAccess = true; setSupportMultipleWindows(false); setSupportZoom(false) }
        web.addJavascriptInterface(Puente(), "MidosisNativo")
        web.webViewClient = Cliente(); web.webChromeClient = Cromo()
        ServiceWorkerController.getInstance().setServiceWorkerClient(object : ServiceWorkerClient() { override fun shouldInterceptRequest(r: WebResourceRequest) = copia(r.url) })
        tapa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(getColor(R.color.fondo)); setPadding(dp(28), dp(28), dp(28), dp(28)) }
        setContentView(FrameLayout(this).apply { addView(web, ViewGroup.LayoutParams(-1, -1)); addView(tapa, ViewGroup.LayoutParams(-1, -1)) })
        esperar(); llegar(intent)
        usarCopia = BuildConfig.DEBUG && d.soloCopia
        web.loadUrl(DIRECCION)
        kotlin.concurrent.thread { Tonos.asegurar(applicationContext) }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); llegar(i) }
    private fun llegar(i: Intent?) { val k = i?.getStringExtra("evento") ?: return; i.removeExtra("evento"); evento = k; soltarEvento() }
    private fun soltarEvento() { val k = evento ?: return; if (!lista) return; evento = null; eventoEn = System.currentTimeMillis(); js("__midosisNativo.evento(${JSONObject.quote(k)})") }

    override fun onStart() { super.onStart(); visible = this; web.onResume(); Alarma.escuchar(escuchaAlarma) }
    override fun onResume() {
        super.onResume()
        if (d.conectado) GuardianService.arrancar(this)
        if (lista) js("__midosisNativo.volvio()")
        alarma()
    }
    override fun onStop() { super.onStop(); if (visible === this) visible = null; Alarma.dejar(escuchaAlarma); sonaba = null; web.onPause() }
    override fun onDestroy() { pideArchivo?.onReceiveValue(null); pideArchivo = null; voz.cerrar(); (web.parent as? ViewGroup)?.removeView(web); web.destroy(); super.onDestroy() }

    /** Suena (o dejó de sonar) una alarma con MIDOSIS a la vista: la página muestra o saca el cartel. */
    private var sonaba: String? = null
    private fun alarma() {
        if (!lista) return
        val k = Alarma.activa?.k
        // Al volver, si ya no suena nada, se saca el cartel que haya quedado (menos el que se acaba de abrir desde la alarma)
        if (k == null && System.currentTimeMillis() - eventoEn < 8_000) return
        if (k != null && k == sonaba) return
        if (k != null && k != "prueba") js("__midosisNativo.evento(${JSONObject.quote(k)})") else if (k == null) js("__midosisNativo.callada()")
        sonaba = k
    }
    /** Lo que cuenta el guardián, con MIDOSIS a la vista */
    fun glucosa() { mano.post { if (lista) js("__midosisNativo.glucosa&&__midosisNativo.glucosa()") } }
    fun enviado(err: String) { mano.post { if (lista) js("__midosisNativo.enviado&&__midosisNativo.enviado(${JSONObject.quote(err)})") } }
    fun avisar() { mano.post { if (lista) js("__midosisNativo.aviso()") } }
    private fun js(t: String) { mano.post { try { web.evaluateJavascript(t, null) } catch (_: Exception) {} } }

    @Deprecated("Deprecated in Java") override fun onBackPressed() {
        if (!lista) { moveTaskToBack(true); return }
        web.evaluateJavascript("window.__midosisAtras?__midosisAtras():false") { if (it != "true") moveTaskToBack(true) }
    }

    /* ---- La página ---- */
    private inner class Cliente : WebViewClient() {
        override fun shouldOverrideUrlLoading(w: WebView, r: WebResourceRequest): Boolean {
            val u = r.url
            if (!r.isForMainFrame) return false
            if (u.toString().startsWith(DIRECCION)) return false
            if (u.scheme == "https" || u.scheme == "mailto") try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) {} // Drive y demás, en el navegador
            return true
        }
        override fun shouldInterceptRequest(w: WebView, r: WebResourceRequest) = copia(r.url)
        override fun onReceivedError(w: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) fallo("sin conexión") }
        override fun onReceivedHttpError(w: WebView, r: WebResourceRequest, e: WebResourceResponse) { if (r.isForMainFrame) fallo("respuesta ${e.statusCode}") }
        override fun onPageStarted(w: WebView, u: String, f: android.graphics.Bitmap?) { if (pedida) { pedida = false; cambiando = false } }
        override fun onPageFinished(w: WebView, u: String) {
            if (!u.startsWith(DIRECCION)) return
            w.evaluateJavascript("window.__midosisNativo?(__midosisNativo.web||25):0") {
                if ((it.toIntOrNull() ?: 0) >= WEB) { if (!lista) { lista = true; tapa.visibility = View.GONE; d.anotar("MIDOSIS abierta" + if (usarCopia) " (copia de la app)" else ""); soltarEvento(); alarma() } }
                else fallo("versión anterior")
            }
        }
        override fun onRenderProcessGone(w: WebView, e: RenderProcessGoneDetail): Boolean { d.anotar("La página se cerró sola: se vuelve a abrir"); recreate(); return true }
    }
    private fun fallo(por: String) {
        if (lista || cambiando) return
        if (usarCopia) { noAbre(); return }
        d.anotar("MIDOSIS de internet no disponible ($por): uso la copia"); usarCopia = true; cambiando = true
        mano.post { pedida = true; web.loadUrl(DIRECCION) }
    }
    /** Los archivos de la copia interna, con la dirección de siempre. */
    private fun copia(u: Uri): WebResourceResponse? {
        if (!usarCopia || !u.toString().startsWith(DIRECCION)) return null
        val f = (u.path ?: "").removePrefix("/DOSIS/").ifEmpty { "index.html" }
        return try {
            val tipo = when (f.substringAfterLast('.')) { "html" -> "text/html"; "js" -> "text/javascript"; "webmanifest" -> "application/manifest+json"; "png" -> "image/png"; "woff2" -> "font/woff2"; "css" -> "text/css"; else -> "application/octet-stream" }
            WebResourceResponse(tipo, if (tipo.startsWith("text") || tipo.endsWith("json")) "utf-8" else null, assets.open("web/$f")).apply { responseHeaders = mapOf("Cache-Control" to "no-cache") }
        } catch (_: Exception) { WebResourceResponse("text/plain", "utf-8", 404, "No esta", emptyMap(), null) }
    }
    private fun esperar() { tapa.removeAllViews(); tapa.visibility = View.VISIBLE; texto("MIDOSIS", 34f) }
    private fun noAbre() {
        tapa.removeAllViews(); tapa.visibility = View.VISIBLE
        texto("MIDOSIS no pudo abrir", 24f); texto("La glucosa y las alarmas siguen andando en la notificación.", 17f)
        boton("Probar de nuevo") { recreate() }; boton("Ajustes") { startActivity(Intent(this, AjustesActivity::class.java)) }
    }
    private fun texto(t: String, sp: Float) { tapa.addView(TextView(this).apply { text = t; textSize = sp; gravity = Gravity.CENTER; setTextColor(getColor(R.color.tinta)); setPadding(0, 0, 0, dp(16)) }) }
    private fun boton(t: String, f: () -> Unit) { tapa.addView(Button(this).apply { text = t; isAllCaps = false; textSize = 17f; setOnClickListener { f() } }, LinearLayout.LayoutParams(-1, dp(60)).apply { topMargin = dp(8) }) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /* ---- Fotos y archivos ---- */
    private inner class Cromo : WebChromeClient() {
        override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
            pideArchivo?.onReceiveValue(null); pideArchivo = cb
            return try {
                if (p.isCaptureEnabled) {
                    val f = Fotos.nuevo(this@MainActivity, "foto-${System.currentTimeMillis()}.jpg"); foto = f
                    val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, f.second).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    i.clipData = android.content.ClipData.newRawUri("", f.second)
                    @Suppress("DEPRECATION") startActivityForResult(i, CAMARA)
                } else { foto = null; @Suppress("DEPRECATION") startActivityForResult(p.createIntent(), ARCHIVO) }
                true
            } catch (_: Exception) { pideArchivo = null; foto = null; false }
        }
    }
    @Deprecated("Deprecated in Java") override fun onActivityResult(c: Int, r: Int, i: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(c, r, i)
        if (c != CAMARA && c != ARCHIVO) return
        val cb = pideArchivo ?: return; pideArchivo = null
        val f = foto; foto = null
        cb.onReceiveValue(if (r != RESULT_OK) null else if (c == CAMARA) (if (f != null && f.first.length() > 0) arrayOf(f.second) else null) else WebChromeClient.FileChooserParams.parseResult(r, i))
    }

    /* ---- Micrófono ---- */
    private fun escuchar() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { try { voz.escuchar() } catch (e: Exception) { noVoz("código ${e.javaClass.simpleName}") }; return }
        pideVoz = true; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 5)
    }
    private fun noVoz(x: String) { js("window.__midosisVoz&&__midosisVoz({t:'error',x:${JSONObject.quote(x)}});window.__midosisVoz&&__midosisVoz({t:'fin',x:''})") }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        if (c == 5 && pideVoz) { pideVoz = false; if (r.firstOrNull() == PackageManager.PERMISSION_GRANTED) escuchar() else noVoz("not-allowed") }
        if (lista) js("__midosisNativo.volvio()")
    }

    /* ---- El puente. Solo lo ve la página de MIDOSIS (las demás direcciones se abren en el navegador). Corre en otro hilo. ---- */
    inner class Puente {
        @JavascriptInterface fun info() = JSONObject().put("version", BuildConfig.VERSION_NAME).put("android", Build.VERSION.RELEASE).toString()
        @JavascriptInterface fun conexion() = JSONObject().put("url", d.url).put("clave", d.clave).toString()
        @JavascriptInterface fun conectar(url: String, clave: String, rol: String) {
            if (!Planilla.direccionOk(url) || clave.isEmpty() || rol !in listOf("principal", "familia")) return
            if (url == d.url && clave == d.clave && rol == d.rol) return
            if (url != d.url) { d.lectura = null; d.serie = "[]"; d.serieT = 0; d.meta = ""; d.nocheDia = ""; Guardados.borrar(applicationContext) }
            if (rol != d.rol || url != d.url) d.avisoT = 0
            d.url = url; d.clave = clave; d.rol = rol; d.anotar("Conectado desde MIDOSIS ($rol)")
            mano.post { pedirNotif(); Latido.programar(this@MainActivity); GuardianService.arrancar(this@MainActivity) }
        }
        @JavascriptInterface fun alarmas(): String { val p = d.prefs; return JSONObject().put("baja", p.baja).put("alta", p.alta).put("bajando", p.bajando).put("subiendo", p.subiendo).put("sinDatos", p.sinDatos).toString() }
        @JavascriptInterface fun ponerAlarmas(t: String) {
            val o = try { JSONObject(t) } catch (_: Exception) { return }; val p = d.prefs
            d.prefs = Prefs(o.optInt("baja", p.baja), o.optInt("alta", p.alta), o.optInt("bajando", p.bajando), o.optInt("subiendo", p.subiendo), o.optInt("sinDatos", p.sinDatos))
            if (d.prefs != p) { d.anotar("Alarmas: ${d.prefs}"); mano.post { GuardianService.arrancar(this@MainActivity) } }
        }
        /* Un solo motor: la página no habla con la planilla, se lo pide al guardián */
        @JavascriptInterface fun pedir(n: String, metodo: String, url: String, cuerpo: String, ms: String) {
            val t = (ms.toIntOrNull() ?: 25_000).coerceIn(5_000, 180_000)
            Red.correr(applicationContext, t / 1000L + 15) {
                val r = try { Planilla.red(url, if (metodo == "POST") "POST" else "GET", cuerpo, t) } catch (_: Exception) { null }
                js("window.__midosisRed&&__midosisRed(${JSONObject.quote(n)},${if (r == null) "null" else JSONObject.quote(r)})")
            }
        }
        @JavascriptInterface fun glucosa() = Planilla.paraPagina(d)
        @JavascriptInterface fun refrescar() { mano.post { if (!GuardianService.arrancar(this@MainActivity)) Red.correr(applicationContext, 60) { GuardianService.pasada(applicationContext); glucosa_() } } }
        private fun glucosa_() { this@MainActivity.glucosa() }
        @JavascriptInterface fun encolar(id: String, r: String) { Cola.encolar(applicationContext, id, r) }
        @JavascriptInterface fun sacar(id: String) = Cola.sacar(applicationContext, id)
        @JavascriptInterface fun enviados() = Cola.resultados(applicationContext)
        @JavascriptInterface fun vistos(ids: String) { Cola.vistos(applicationContext, ids.split(",")) }
        @JavascriptInterface fun registros(desde: String) = Guardados.leer(applicationContext, desde.toLongOrNull() ?: 0L)
        @JavascriptInterface fun noche(t: String) { Noche.contar(applicationContext, t) }
        @JavascriptInterface fun avisoNoche(si: Boolean) { if (d.nocheAviso != si) { d.nocheAviso = si; d.anotar("Aviso de las 23:45: ${if (si) "prendido" else "apagado"}"); if (!si) Cronos.cancelar(applicationContext, "noche") } }
        @JavascriptInterface fun cronos() = Cronos.pendientes(this@MainActivity).toString()
        @JavascriptInterface fun programar(k: String, t: String, a: String, b: String) { Cronos.programar(applicationContext, k, t.toLongOrNull() ?: return, a, b) }
        @JavascriptInterface fun cancelar(k: String) { Cronos.cancelar(applicationContext, k) }
        /** Se cerró ese cartel: calla esas alarmas y no las repite. Si suena otra, sigue, y la página la muestra. */
        @JavascriptInterface fun callar(ks: String) {
            val l = ks.split(","); for (k in l) if (k in Cronos.CLAVES) Cronos.cancelar(applicationContext, k)
            val a = Alarma.activa?.k ?: return
            if (a in l) { if (a !in Cronos.CLAVES) Alarma.atender(applicationContext) } else mano.postDelayed({ sonaba = null; alarma() }, 400)
        }
        @JavascriptInterface fun probar() { GuardianService.arrancar(applicationContext, GuardianService.PRUEBA) }
        @JavascriptInterface fun ajustes() { mano.post { startActivity(Intent(this@MainActivity, AjustesActivity::class.java)) } }
        @JavascriptInterface fun sonidos() { mano.post { startActivity(Intent(this@MainActivity, AjustesActivity::class.java).putExtra("sonidos", true)) } }
        @JavascriptInterface fun faltaPermiso() = d.conectado && Permisos.falta(this@MainActivity)
        @JavascriptInterface fun hayVoz() = android.speech.SpeechRecognizer.isRecognitionAvailable(this@MainActivity)
        @JavascriptInterface fun escuchar() { mano.post { this@MainActivity.escuchar() } }
        @JavascriptInterface fun dejarDeEscuchar() { mano.post { voz.dejar() } }
        @JavascriptInterface fun decir(t: String) { mano.post { voz.decir(t.take(400)) } }
        @JavascriptInterface fun compartir(nombre: String, texto: String) {
            val f = Fotos.nuevo(this@MainActivity, nombre); f.first.writeText(texto)
            mano.post { try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/html").putExtra(Intent.EXTRA_STREAM, f.second).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", f.second) }, "Compartir")) } catch (_: Exception) {} }
        }
    }
    private fun pedirNotif() { if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1) }

    companion object {
        const val DIRECCION = "https://sebadoj.github.io/DOSIS/"
        /** Versión de la web que viene adentro (assets/web). Cambiarla junto con la copia. */
        private const val WEB = 27
        private const val CAMARA = 21; private const val ARCHIVO = 22
        @Volatile private var usarCopia = false
        /** MIDOSIS a la vista, si lo está. */
        @Volatile var visible: MainActivity? = null; private set
    }
}
