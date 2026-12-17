package uy.midosis.guardian

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class EvaluadorTest {
    private val M = Evaluador.MIN
    private val A = 1_800_000_000_000L

    /** Los casos salen de ejecutar glucosaEvaluar_ del Sensor.gs v23 (pruebas/casos.js). */
    @Test fun igualQueLaPlanilla() {
        val casos = JSONArray(javaClass.getResource("/casos.json")!!.readText())
        assertTrue(casos.length() >= 4000)
        for (i in 0 until casos.length()) {
            val c = casos.getJSONObject(i); val p = c.getJSONObject("p"); val l = c.getJSONObject("l"); val e0 = c.getJSONObject("e0"); val e1 = c.getJSONObject("e1")
            val e = HashMap<String, Long>(); for (k in e0.keys()) e[k] = e0.getLong(k)
            val r = Evaluador.evaluar(Prefs(p.getInt("baja"), p.getInt("alta"), p.getInt("bajando"), p.getInt("subiendo"), p.getInt("sinDatos")),
                Lectura(l.getLong("t"), l.getInt("v"), l.getString("tr"), l.getString("nota")), e, c.getLong("ahora"), c.getBoolean("hipo"))
            val o = c.getJSONArray("o"); assertEquals("caso $i", (0 until o.length()).map { o.getString(it) }, r)
            for (k in e1.keys()) assertEquals("caso $i $k", e1.getLong(k), e[k])
        }
    }
    private fun l(min: Int, v: Int, nota: String = "") = Lectura(A - min * M, v, "estable", nota)
    @Test fun bajaSinAtenderVuelveALosTres() {
        val e = HashMap<String, Long>(); val p = Prefs()
        assertEquals(listOf("baja"), Evaluador.evaluar(p, l(0, 60), e, A))
        Evaluador.reintentarBaja(e, A + 2 * M)
        assertEquals(emptyList<String>(), Evaluador.evaluar(p, l(0, 60), e, A + 4 * M))
        assertEquals(listOf("baja"), Evaluador.evaluar(p, l(0, 60), e, A + 5 * M))
    }
    @Test fun bajaYDespuesSinDatosAvisaALos15() {
        for (p in listOf(Prefs(), Prefs(sinDatos = 0), Prefs(sinDatos = 120)))
            assertEquals(listOf("sinDatos"), Evaluador.evaluar(Evaluador.efectivas(p, l(16, 62)), l(16, 62), hashMapOf("baja" to A), A))
        assertEquals(emptyList<String>(), Evaluador.evaluar(Evaluador.efectivas(Prefs(), l(16, 120)), l(16, 120), HashMap(), A))
    }
    @Test fun laBajaNoSeApaga() { assertEquals(70, Evaluador.limpiar(Prefs(baja = 0)).baja); assertEquals(70, Evaluador.limpiar(Prefs(baja = 40)).baja); assertEquals(0, Evaluador.limpiar(Prefs(alta = 0)).alta) }
    @Test fun estados() {
        assertEquals("ok", Evaluador.estado(l(3, 112), A)); assertEquals("baja", Evaluador.estado(l(3, 69), A)); assertEquals("alta", Evaluador.estado(l(3, 181), A))
        assertEquals("vieja", Evaluador.estado(l(11, 112), A)); assertEquals("nada", Evaluador.estado(null, A)); assertEquals("baja", Evaluador.estado(l(1, 40, "LO"), A))
    }
    @Test fun cuandoPideFresca() {
        val p = Prefs(); fun f(min: Int, v: Int, tr: String = "estable") = Evaluador.pedirFresca(p, Lectura(A - min * M, v, tr, ""), A)
        assertFalse(f(1, 130)); assertFalse(f(2, 200)); assertTrue(f(3, 130)); assertTrue(f(9, 130)); assertTrue(f(0, 99)); assertTrue(f(0, 180, "baja")); assertTrue(f(0, 125, "baja45")); assertTrue(Evaluador.pedirFresca(p, null, A))
    }
    @Test fun diaYNoche() {
        fun n(h: Int, m: Int = 0, a: Int = 22 * 60, b: Int = 8 * 60) = Evaluador.esNoche(h * 60 + m, a, b)
        assertTrue(n(22)); assertTrue(n(0)); assertTrue(n(7, 59)); assertFalse(n(8)); assertFalse(n(21, 59)); assertFalse(n(14))
        assertTrue(n(2, 0, 60, 300)); assertFalse(n(23, 0, 60, 300)); assertFalse(n(10, 0, 600, 600))
    }
    @Test fun direccion() {
        assertTrue(Planilla.direccionOk("https://script.google.com/macros/s/AKfy_cb-1/exec"))
        for (u in listOf("http://script.google.com/macros/s/a/exec", "https://otra.com/exec", "https://script.google.com.otra.com/a/exec", "https://script.google.com/macros/s/a/dev", "")) assertFalse(u, Planilla.direccionOk(u))
    }
    private fun r(f: String, h: String, t: String, m: String, anu: Boolean = false) = Dia.Reg(f, h, t, m, anu)
    @Test fun elDiaVaDelPrimeroAlUltimo() {
        assertEquals("2026-12-17", Dia.de(r("2026-12-18", "00:30", "dosis", "Pre dormir"))); assertEquals("2026-12-17", Dia.de(r("2026-12-18", "04:59", "hipo", "Hipoglicemia")))
        assertEquals("2026-12-18", Dia.de(r("2026-12-18", "05:00", "lectura", "Lectura capilar"))); assertEquals("2026-12-18", Dia.de(r("2026-12-18", "04:40", "dosis", "Desayuno")))
        assertEquals("2026-12-17", Dia.de(r("2026-12-18", "05:40", "dosis", "Pre dormir"))); assertEquals("2026-12-17", Dia.de(r("2026-12-17", "23:50", "dosis", "Pre dormir")))
        assertEquals("2026-12-31", Dia.de(r("2027-01-01", "0:10", "colacion", "Colación"))); assertEquals("2028-02-29", Dia.de(r("2028-03-01", "01:00", "dosis", "Cena · 2ª dosis (grasa)")))
    }
    @Test fun avisoDeLaNoche() {
        val d = "2026-12-17"; val nph = r(d, "22:40", "dosis", "Pre dormir"); val col = r(d, "22:30", "colacion", "Colación")
        assertEquals(true to true, Dia.falta(listOf(r(d, "08:00", "dosis", "Desayuno"), r(d, "17:00", "colacion", "Colación")), d, true)) // la de la tarde no es la nocturna
        assertEquals(false to true, Dia.falta(listOf(nph), d, true)); assertEquals(true to false, Dia.falta(listOf(col), d, true)); assertEquals(false to false, Dia.falta(listOf(nph, col), d, true))
        assertEquals(false to false, Dia.falta(listOf(r("2026-12-18", "00:20", "dosis", "Pre dormir"), r("2026-12-18", "00:10", "colacion", "Colación")), d, true))
        assertEquals(true to false, Dia.falta(listOf(nph.copy(anulado = true), col), d, true)); assertEquals(false to true, Dia.falta(emptyList(), d, false))
        assertEquals(true to true, Dia.falta(listOf(r(d, "00:20", "dosis", "Pre dormir"), r(d, "00:10", "colacion", "Colación")), d, true)) // esos son de la noche anterior
    }
    @Test fun juntaLecturas() {
        val h = 60 * M; fun a(vararg t: Long) = org.json.JSONArray(t.map { org.json.JSONArray(listOf(A - it, 100)) })
        val o = Planilla.juntar(a(25 * h, 20 * h, 7 * h, 5 * h, 1 * h), a(6 * h, 5 * h, 3 * h, 2 * h, 1 * h, 0), A)
        assertEquals(listOf(20 * h, 7 * h, 6 * h, 5 * h, 3 * h, 2 * h, 1 * h, 0L), (0 until o.length()).map { A - o.getJSONArray(it).getLong(0) })
        assertEquals(2, Planilla.juntar(org.json.JSONArray(), a(2 * h, 1 * h), A).length())
    }
}
