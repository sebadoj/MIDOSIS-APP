"""Planilla simulada para el emulador. GET /exec como Sensor.gs v23; /poner?v=&tr=&edad=(min)&modo=(bien|caida|clave|libre)"""
import json, time, http.server, urllib.parse as u
E = dict(v=112, tr='estable', edad=1, modo='bien', fijo=None); CLAVE = 'prueba'; PEDIDOS = []
class H(http.server.BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self):
        p = u.urlparse(self.path); q = {k: x[0] for k, x in u.parse_qs(p.query).items()}; a = int(time.time() * 1000); r = {}
        if p.path == '/poner':
            for k, x in q.items(): E[k] = int(x) if k in ('v', 'edad') else x
            E['fijo'] = a - E['edad'] * 60000 if 'edad' in q else None
        elif p.path == '/pedidos': r = PEDIDOS
        elif p.path == '/exec':  # como Google: primero redirige a otra dirección
            self.send_response(302); self.send_header('Location', '/eco?' + p.query); self.end_headers(); return
        elif E['modo'] == 'caida': self.send_error(500); return
        elif q.get('clave') != CLAVE or E['modo'] == 'clave': r = dict(ok=False, error='clave')
        elif q.get('accion') == 'probar': r = dict(ok=True, rol='familia', version=23)
        else:
            PEDIDOS.append(a); t = E['fijo'] or a - 60000
            s = [[t - i * 300000, max(45, min(260, round(E['v'] + 38 * __import__('math').sin(i / 7) + i * .4)))] for i in range(1, 72)][::-1]
            r = dict(ok=True, glu=1, version=23, ahora=a, activo=True, configurado=True, consulta=a, error=dict(t=a, msg='x') if E['modo'] == 'libre' else None,
                     ultima=dict(t=t, v=E['v'], tr=E['tr'], nota=''), lecturas=s + [[t, E['v']]])
        b = json.dumps(r).encode(); self.send_response(200); self.send_header('Content-Type', 'application/json'); self.end_headers(); self.wfile.write(b)
http.server.ThreadingHTTPServer(('0.0.0.0', 8099), H).serve_forever()
