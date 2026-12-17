"""Planilla simulada para el emulador. GET/POST /exec como el script v27; /poner?v=&tr=&edad=(min)&modo=(bien|caida|clave|libre)&fin=(s); /registros
Claves: prueba (familia) y pruebaP (principal)"""
import json, time, http.server, urllib.parse as u, math
E = dict(v=112, tr='estable', edad=1, modo='bien', fijo=None, fin=900); CLAVES = {'prueba': 'familia', 'pruebaP': 'principal'}; PEDIDOS = []; RESP = []; REG = []; AVISOS = []
ALIM = [dict(id='prueba-arroz', n='Arroz de prueba', t='g', b=100, c=28, g='Otros', f='prueba')]
CONFIG = dict(ratio10=10, low=70, nph=dict(desayuno=7, dormir=5), bands=[{'from': 0, 'to': 179, 'units': 0}, {'from': 180, 'to': 999, 'units': 1}], version='27', at=1, por='')
def aviso(t, **k): AVISOS.append(dict(t=max(t, AVISOS[-1]['t'] + 1 if AVISOS else 0), **k))
class H(http.server.BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def listo(self, r):
        b = json.dumps(r).encode(); self.send_response(200); self.send_header('Content-Type', 'application/json'); self.send_header('Access-Control-Allow-Origin', '*'); self.end_headers(); self.wfile.write(b)
    def do_OPTIONS(self):
        self.send_response(204); [self.send_header('Access-Control-Allow-' + k, '*') for k in ('Origin', 'Headers')]; self.send_header('Access-Control-Allow-Private-Network', 'true'); self.end_headers()
    def manda(self, r):  # como Google: la respuesta de un envío está en otra dirección
        RESP.append(r); self.send_response(302); self.send_header('Location', '/resp?n=%d' % (len(RESP) - 1)); self.send_header('Access-Control-Allow-Origin', '*'); self.end_headers()
    def do_POST(self):
        d = json.loads(self.rfile.read(int(self.headers.get('Content-Length', 0))) or b'{}'); a = int(time.time() * 1000); rol = CLAVES.get(d.get('clave'))
        if E['modo'] == 'caida': self.send_error(500); return
        if not rol: return self.manda(dict(ok=False, error='clave'))
        r = d.get('registro')
        if r and any(x['id'] == r.get('id') for x in REG): return self.manda(dict(ok=True, duplicado=True))
        if r:
            REG.append(r); h = r.get('tipo') == 'hipo'
            if r.get('tipo') not in ('humor', 'deporte'):
                aviso(a, titulo=('HIPO · ' if h else 'MIDOSIS · ') + str(r.get('detalle') if h else r.get('momento')) + ' ' + str(r.get('hora')), cuerpo='Glicemia %s' % r.get('glicemia'), tipo=r.get('tipo'), hipo=int(h), id=r.get('id'), **(dict(fin=a + E['fin'] * 1000, paso=r['detalle']) if h and 'ingesta' in r['detalle'] else {}))
        if d.get('accion') == 'alimentos': ALIM.append('PISADA')  # nadie tiene que mandar alimentos al estrenar un celular
        if d.get('accion') == 'editar': aviso(a, titulo='MIDOSIS · Corrección', cuerpo='Por prueba: ANULADO', tipo='correccion', hipo=0, id=d.get('id'), cancela=1)
        self.manda(dict(ok=True, mails=0, avisos=0, rol=rol, version=27))
    def do_GET(self):
        p = u.urlparse(self.path); q = {k: x[0] for k, x in u.parse_qs(p.query).items()}; a = int(time.time() * 1000); r = {}; rol = CLAVES.get(q.get('clave'))
        if p.path == '/poner':
            for k, x in q.items(): E[k] = int(x) if k in ('v', 'edad', 'fin') else x
            if set(q) - {'fin'}: E['fijo'] = a - E['edad'] * 60000 if 'edad' in q else None
        elif p.path == '/pedidos': r = PEDIDOS
        elif p.path == '/resp': r = RESP[int(q['n'])]
        elif p.path == '/registros': r = REG
        elif p.path == '/exec':  # como Google: primero redirige a otra dirección
            self.send_response(302); self.send_header('Location', '/eco?' + p.query); self.send_header('Access-Control-Allow-Origin', '*'); self.end_headers(); return
        elif E['modo'] == 'caida': self.send_error(500); return
        elif not rol or E['modo'] == 'clave': r = dict(ok=False, error='clave')
        elif q.get('accion') == 'probar': r = dict(ok=True, rol=rol, version=27)
        elif q.get('accion') == 'glucosa':
            PEDIDOS.append(a); t = E['fijo'] or a - 60000
            s = [[t - i * 300000, max(45, min(260, round(E['v'] + 38 * math.sin(i / 7) + i * .4)))] for i in range(1, 72)][::-1]
            r = dict(ok=True, glu=1, version=27, ahora=a, activo=True, configurado=True, consulta=a, error=dict(t=a, msg='x') if E['modo'] == 'libre' else None,
                     ultima=dict(t=t, v=E['v'], tr=E['tr'], nota=''), lecturas=s + [[t, E['v']]], avisos=[x for x in AVISOS if x['t'] > int(q['avisos'])] if 'avisos' in q else [])
        elif q.get('fecha'): r = dict(ok=True, version=27, registros=[x for x in REG if x.get('fecha') == q['fecha']])
        elif q.get('accion') == 'alimentos': r = dict(ok=True, alimentos=ALIM, invalidas=[])
        elif q.get('accion') == 'menus': r = dict(ok=True, menus=[])
        else: r = dict(ok=True, version=27, bot=False, registros=REG, config=CONFIG, alimentos=ALIM, alimInvalidas=[], menus=[], fotos=[])
        self.listo(r)
http.server.ThreadingHTTPServer(('0.0.0.0', 8099), H).serve_forever()
