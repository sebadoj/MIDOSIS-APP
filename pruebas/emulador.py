"""Prueba MIDOSIS en un emulador: lo que tiene que pasar con el teléfono bloqueado, dormido y recién prendido, y la web adentro de la app."""
import subprocess, time, os, re, sys, urllib.request, html, json
P = 'uy.midosis.guardian'; S = sys.argv[1]; os.makedirs(S, exist_ok=True); R = []; CORTA = len(sys.argv) > 4 and sys.argv[4] == 'corta'
def sh(*a, t=60):
    try: return subprocess.run(['adb', 'shell', *a], capture_output=True, text=True, errors='replace', timeout=t).stdout
    except subprocess.TimeoutExpired: return ''
def adb(*a, t=180): return subprocess.run(['adb', *a], capture_output=True, text=True, errors='replace', timeout=t)
def poner(**k): urllib.request.urlopen('http://127.0.0.1:8099/poner?' + '&'.join(f'{a}={b}' for a, b in k.items())).read()
def foto(n): open(f'{S}/{n}.png', 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout)
def ok(n, c, extra=''): R.append((bool(c), n)); print(('OK   ' if c else 'MAL  ') + n + (f'   [{extra}]' if extra != '' else ''), flush=True)
def espera(f, seg, paso=2):
    t = time.time()
    while time.time() - t < seg:
        try:
            if f(): return round(time.time() - t, 1) or .1
        except Exception: pass
        time.sleep(paso)
    return 0
def bit(): f = f'cat /data/user_de/0/{P}/shared_prefs/guardian.xml'; m = re.search(r'name="bitacora">(.*?)</string>', sh(f'run-as {P} {f}') or sh(f), re.S); return html.unescape(m.group(1)) if m else ''
def notif():
    """Textos de las notificaciones de la app"""
    d = sh('dumpsys notification --noredact'); return ' || '.join(re.findall(r'android\.(?:title|text)=String \((.*?)\)\n', '\n'.join(x for x in re.split(r'(?=NotificationRecord\()', d) if f'pkg={P} ' in x[:200])))
def arriba(): return 'AlarmaActivity' in ''.join(re.findall(r'(?:topResumedActivity|mResumedActivity|ResumedActivity:).*', sh('dumpsys activity activities')))
def sonando(): return any('USAGE_ALARM' in l and 'state:started' in l for l in sh('dumpsys audio').split('\n'))
def prendida(): return 'mWakefulness=Awake' in sh('dumpsys power')
def volumen(): m = re.search(r'STREAM_ALARM:.*?streamVolume:(\d+)', sh('dumpsys audio'), re.S); return m and m.group(1)
def apagar():
    if prendida(): sh('input keyevent 223')
    time.sleep(3)
def cfg(*a): sh(f'am broadcast --receiver-foreground -n {P}/.Prueba ' + ' '.join(a)); time.sleep(1)
def tocar(t):
    for _ in range(3):
        sh('rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml'); x = sh('cat /sdcard/u.xml'); m = re.search(r'text="' + re.escape(t) + r'[^"]*"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
        if m: break
        time.sleep(1)
    if not m: return False
    a, b, c, d = map(int, m.groups()); sh(f'input tap {(a + c) // 2} {(b + d) // 2}'); return True
def abrir(): sh(f'am start -W -f 0x14000000 -n {P}/.AjustesActivity'); time.sleep(3)
def ajustes_sonidos(): sh(f'am start -W -f 0x14008000 -n {P}/.AjustesActivity --ez sonidos true'); time.sleep(4); sh('input swipe 500 1900 500 1300 400'); time.sleep(1)
def bloqueado(): return bool(re.search(r'mCurrentFocus=.*(NotificationShade|Keyguard|Bouncer)', sh('dumpsys window')))
def desbloquear():
    for _ in range(4):
        sh('input keyevent 224'); time.sleep(1); sh('wm dismiss-keyguard'); time.sleep(2)
        if not bloqueado(): break
        sh('input text 1234; input keyevent 66'); time.sleep(3)
        if not bloqueado(): break
    sh('locksettings clear --old 1234'); time.sleep(1); return not bloqueado()
def midosis(): sh(f'am start -W -n {P}/.MainActivity'); time.sleep(3)
def resumida(): return ''.join(re.findall(r'(?:topResumedActivity|mResumedActivity|ResumedActivity:).*', sh('dumpsys activity activities')))
def js(e, t=20):
    """Corre algo en la página de MIDOSIS (solo la versión de prueba deja)"""
    import websocket
    pid = sh(f'pidof {P}').strip().split(' ')[0]; adb('forward', 'tcp:9333', f'localabstract:webview_devtools_remote_{pid}')
    l = [x for x in json.load(urllib.request.urlopen('http://127.0.0.1:9333/json', timeout=10)) if x.get('type') == 'page']
    w = websocket.create_connection(l[0]['webSocketDebuggerUrl'].replace('localhost', '127.0.0.1'), timeout=t, suppress_origin=True)
    w.send(json.dumps(dict(id=1, method='Runtime.evaluate', params=dict(expression=e, returnByValue=True, awaitPromise=True, userGesture=True))))
    while True:
        m = json.loads(w.recv())
        if m.get('id') == 1: break
    w.close(); r = m['result']
    if 'exceptionDetails' in r: raise RuntimeError(str(r['exceptionDetails'])[:300])
    return r['result'].get('value')
def jsi(e, d=None):
    try: return js(e)
    except Exception as x: print('   js:', str(x)[:200]); return d
ve = lambda i: f"(e=>!!e&&!e.hidden&&e.offsetParent!==null||!!e&&getComputedStyle(e).position==='fixed'&&!e.hidden)(document.getElementById('{i}'))"
clic = lambda i: jsi(f"document.getElementById('{i}').click()")
def registrar(**k): urllib.request.urlopen(urllib.request.Request('http://127.0.0.1:8099/exec', data=json.dumps(dict(dict(clave='pruebaP'), **k)).encode())).read()
def registros(): return json.load(urllib.request.urlopen('http://127.0.0.1:8099/registros'))
def arranco(): return espera(lambda: sh('getprop sys.boot_completed').strip() == '1', 240, 3)

sdk = sh('getprop ro.build.version.sdk').strip(); print('Android API', sdk)
sh('settings put global window_animation_scale 0; settings put system screen_off_timeout 600000'); sh('cmd notification set_dnd off')
# Los dos APK firmados de verdad: la nueva encima de la anterior, como en los teléfonos
VIEJA, NUEVA = 'instalar/MIDOSIS-1.1-beta1.apk', 'instalar/MIDOSIS-1.2-beta1.apk'
if os.path.exists(NUEVA):
    print(adb('install', VIEJA).stdout); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(8); sh(f'pm grant {P} android.permission.POST_NOTIFICATIONS; dumpsys deviceidle whitelist +{P}'); x = adb('install', '-r', NUEVA); ok('se instala encima de la anterior', 'Success' in x.stdout, x.stdout + x.stderr)
    midosis(); time.sleep(25); foto('00-encima'); d = sh(f'dumpsys package {P}'); ok('queda la nueva, con los permisos que ya tenía', 'versionName=1.2-beta1' in d and 'POST_NOTIFICATIONS: granted=true' in d and P in sh('dumpsys deviceidle whitelist') and 'MainActivity' in resumida() and 'FATAL' not in adb('logcat', '-d', '-s', 'AndroidRuntime').stdout); adb('uninstall', P); time.sleep(10)
# Primero el APK final, el que se instala de verdad: que abra
print(adb('install', sys.argv[3]).stdout); midosis(); time.sleep(25); foto('00-final'); ok('el APK final abre', 'uy.midosis' in sh('dumpsys activity activities | grep -i ResumedActivity') and 'FATAL' not in adb('logcat', '-d', '-s', 'AndroidRuntime').stdout)
ok('el APK final no trae las piezas de prueba', '.Prueba' not in sh(f'dumpsys package {P}')); adb('uninstall', P)
print(adb('install', '-r', '-g', sys.argv[2]).stdout); sh('input keyevent 82')
midosis(); ok('la página abre y es la última', espera(lambda: js('window.__midosisNativo&&__midosisNativo.web') == int(re.search(r'WEB = (\d+)', open('app/src/main/java/uy/midosis/guardian/MainActivity.kt').read()).group(1)), 60), bit()); print('\n'.join('   ' + l[:240] for l in adb('logcat', '-b', 'events,system', '-d').stdout.split('\n') if P in l and re.search(r'am_kill|am_crash|am_proc_died|Killing|Force stop', l))[-3000:]); foto('01-conectar'); ok('abre sin conectar', 'uy.midosis' in sh('dumpsys activity activities | grep -i ResumedActivity'))
cfg('--es url http://10.0.2.2:8099/exec --es clave prueba'); sh(f'am force-stop {P}'); abrir(); time.sleep(6); foto('02-principal-sin-bateria')
sh(f'dumpsys deviceidle whitelist +{P}'); sh('input keyevent 3'); abrir(); time.sleep(3)
ok('notificación fija con 112', '112' in notif(), notif()); foto('03-principal')
for i in range(3): sh('input swipe 500 1800 500 500 400'); time.sleep(1); foto(f'04-principal-{i}')
sh('cmd uimode night yes'); time.sleep(2); abrir(); foto('05-oscuro'); sh('cmd uimode night no')
sh(f'am start -n {P}/.WidgetPrueba'); time.sleep(2); foto('06-widget'); sh('input keyevent 3'); time.sleep(1)
sh('cmd statusbar expand-notifications'); time.sleep(2); foto('07-notificaciones'); sh('cmd statusbar collapse')
sh('locksettings set-pin 1234'); v0 = volumen()

if not CORTA:
    print('--- teléfono bloqueado'); apagar(); ok('pantalla apagada', not prendida())
    t = time.time(); poner(v=62, tr='baja45'); e = espera(lambda: 'ALARMA baja 62' in bit(), 100); ok('la baja llega bloqueado, en menos de 75 s', 0 < e < 75, f'{e} s')
    time.sleep(3); ok('prende la pantalla', prendida()); ok('pantalla completa sobre el bloqueo', arriba()); ok('suena por el canal de alarma', sonando()); foto('08-baja-bloqueado')
    ok('sigue bloqueado', re.search(r'(mKeyguardShowing|isKeyguardShowing|showing)=true', sh('dumpsys window') + sh('dumpsys activity activities')))
    sh('input keyevent 4'); time.sleep(1); ok('volver no la cierra', arriba() and sonando())
    ok('toca silenciar', tocar('Ya lo estoy tratando')); ok('se calla', espera(lambda: not sonando(), 8, 1)); ok('vuelve el volumen de antes', espera(lambda: volumen() == v0, 5, 1), f'{v0} -> {volumen()}'); ok('se cierra la pantalla', not arriba())
    apagar(); time.sleep(70); ok('atendida: no vuelve enseguida', bit().count('ALARMA baja 62') == 1 and not sonando())

    print('--- sin atender'); cfg('--ez olvidar true'); apagar(); poner(v=58, tr='baja'); ok('suena', espera(lambda: 'ALARMA baja 58' in bit(), 100))
    e = espera(lambda: 'baja sin atender' in bit(), 150); ok('para sola a los 2 min', 100 < e + 5 < 150, f'{e} s'); ok('silencio', not sonando()); ok('queda el aviso', 'BAJA' in notif(), notif())
    apagar(); e = espera(lambda: bit().count('ALARMA baja 58') == 2, 290); ok('vuelve a sonar a los 3 min', 120 < e < 260, f'{e} s'); time.sleep(3); ok('suena y prende otra vez', sonando() and prendida() and arriba())
    foto('09-baja-2'); cfg('--ez atender true')

    print('--- dormido (Doze)'); poner(v=110, tr='estable'); espera(lambda: '110' in notif(), 100); apagar(); sh('dumpsys battery unplug'); print(sh('dumpsys deviceidle force-idle').strip())
    n = len(json.load(urllib.request.urlopen('http://127.0.0.1:8099/pedidos'))); time.sleep(300); d = json.load(urllib.request.urlopen('http://127.0.0.1:8099/pedidos'))[n:]
    print('   estado:', sh('dumpsys deviceidle get deep').strip()); ok('consulta al menos 4 veces en 5 min', len(d) >= 4, f'{len(d)}, espera máx {max([b - a for a, b in zip(d, d[1:])] or [0]) / 1000:.0f} s')
    cfg('--ez olvidar true'); sh('dumpsys deviceidle force-idle'); poner(v=61, tr='baja45'); e = espera(lambda: 'ALARMA baja 61' in bit(), 130); ok('la baja suena dormido', 0 < e < 90, f'{e} s'); time.sleep(3); ok('prende y suena', sonando() and prendida()); cfg('--ez atender true')
    sh('dumpsys deviceidle unforce; dumpsys battery reset')

    print('--- Android mata la app'); poner(v=115, tr='estable'); espera(lambda: '115' in notif(), 100); apagar(); adb('root'); time.sleep(4); adb('wait-for-device'); pid = sh(f'pidof {P}').strip(); sh(f'kill -9 {pid}')
    e = espera(lambda: sh(f'pidof {P}').strip() not in ('', pid), 130); ok('vuelve sola', e, f'{e} s'); poner(v=117); ok('y actualiza', espera(lambda: '117' in notif(), 130))

    print('--- sin datos'); cfg('--ez olvidar true'); poner(v=120, edad=12); ok('a los 12 min dice SIN DATOS', espera(lambda: 'SIN DATOS' in notif(), 100), notif()); sh('cmd statusbar expand-notifications'); time.sleep(2); sh('cmd statusbar collapse')
    sh('input keyevent 224'); sh('locksettings clear --old 1234; wm dismiss-keyguard'); time.sleep(2); abrir(); foto('10-vieja'); sh('locksettings set-pin 1234'); sh('input keyevent 3'); ok('sin alarma todavía', 'ALARMA sinDatos' not in bit())
    cfg('--ez olvidar true'); apagar(); poner(v=120, edad=31); ok('a los 31 min suena', espera(lambda: 'ALARMA sinDatos' in bit(), 100)); time.sleep(3); foto('11-sin-datos'); cfg('--ez atender true')
    sh('input keyevent 3'); poner(v=64, edad=16); n = bit().count('ALARMA sinDatos'); cfg('--ez olvidar true'); apagar(); ok('baja y 16 min sin datos: suena', espera(lambda: bit().count('ALARMA sinDatos') > n, 100)); cfg('--ez atender true')
    poner(v=118, tr='estable', modo='caida'); cfg('--ez olvidar true'); ok('sin conexión: lo dice y no inventa', espera(lambda: '500' in notif() and '118' not in notif() and ('Sin lecturas' in notif() or 'SIN DATOS' in notif()), 100), notif()); poner(v=118, modo='bien')

    cfg('--ez delTelefono true'); time.sleep(3); ok('elige uno del teléfono para la noche y el día', bit().count('Tono de noche') == 1, bit().split(chr(10))[:2]); print('--- reinicio, sin desbloquear'); espera(lambda: '118' in notif(), 100); adb('reboot'); time.sleep(15); adb('wait-for-device'); arranco(); adb('root'); time.sleep(4); adb('wait-for-device')
    e = espera(lambda: '118' in notif(), 200); ok('arranca antes de poner el PIN', e, f'{e} s'); ok('lo hizo sin desbloquear', 'sin desbloquear' in bit())
    cfg('--ez olvidar true'); apagar(); poner(v=60, tr='baja'); e = espera(lambda: 'ALARMA baja 60' in bit(), 120); ok('la baja suena sin desbloquear', e, f'{e} s'); time.sleep(4); ok('suena y se ve', sonando() and arriba()); ok('con el sonido elegido, aun sin desbloquear', 'No se pudo abrir' not in ' '.join(bit().split(chr(10))[:3]), bit().split(chr(10))[:3]); foto('12-reinicio'); cfg('--ez atender true')
    sh('input keyevent 82'); time.sleep(1); sh('input text 1234; input keyevent 66'); ok('desbloqueado sigue', espera(lambda: re.search('prendido$', bit(), re.M), 90)); ok('sin errores en los ciclos', 'Error en el ciclo' not in bit()); sh('locksettings clear --old 1234')
    poner(v=130, tr='estable'); cfg('--ez olvidar true'); apagar(); espera(lambda: '130' in notif(), 100); poner(v=265, tr='sube'); ok('la alta suena', espera(lambda: 'ALARMA alta 265' in bit(), 100)); time.sleep(3); foto('13-alta'); ok('toca Entendido', tocar('Entendido')); ok('se calla', espera(lambda: not sonando(), 8, 1))
print('--- sonido de día y de noche'); desbloquear(); cfg('--ez olvidar true')
mx = int(re.search(r'STREAM_ALARM:.*?Max: (\d+)', sh('dumpsys audio'), re.S).group(1)); esp = lambda p: str(max(1, int(mx * p / 100 + .5)))
ah = int(sh("date +%H").strip()) * 60
for nom, de, ha, pc in (('día', (ah + 180) % 1440, (ah + 240) % 1440, 50), ('noche', (ah - 60) % 1440, (ah + 120) % 1440, 80)):
    cfg(f'--ei desde {de} --ei hasta {ha} --ez olvidar true'); apagar(); poner(v=61, tr='baja45'); espera(lambda: bit().split('\n')[0].startswith('2') and 'ALARMA baja 61' in bit().split('\n')[0], 100); time.sleep(2)
    ok(f'de {nom}: usa su sonido, al {pc} %', f'sonido de {nom}' in bit().split('\n')[0] and volumen() == esp(pc) and sonando(), f'{volumen()} de {mx}, {bit().split(chr(10))[0]}'); cfg('--ez atender true'); ok('y después vuelve el volumen', espera(lambda: volumen() == v0, 6, 1), volumen())
cfg('--es tonoDia content://no/existe --ez olvidar true --ei desde 0 --ei hasta 0'); apagar(); espera(lambda: 'No se pudo abrir el tono' in bit(), 130); time.sleep(2); ok('si el tono elegido no está, suena el del teléfono', sonando() and 'No se pudo abrir el tono' in bit().split('\n')[0] and 'ALARMA baja 61' in bit().split('\n')[1], bit().split('\n')[:2]); cfg('--ez atender true')
cfg("--es tonoDia '' --ez olvidar true"); poner(v=120, tr='estable'); desbloquear(); ajustes_sonidos()
for i in range(4): foto(f'18-sonido-{i}'); sh('input swipe 500 1900 500 600 400'); time.sleep(1)
ajustes_sonidos()
ok('abre para elegir el sonido', tocar('♪')); time.sleep(4); foto('19-elegir-tono'); v1 = volumen()
ok('muestra los de MIDOSIS', tocar('○  Marimba')); time.sleep(2); ok('al tocarlo se escucha, al volumen de día', sonando() and volumen() == esp(50), volumen()); foto('19-marimba'); ok('usa ese', tocar('Usar este sonido')); time.sleep(2); ok('queda elegido y el volumen vuelve', 'Tono de día: Marimba' in bit() and not sonando() and volumen() == v1, bit().split(chr(10))[0])
tocar('♪'); time.sleep(4); sh('input swipe 500 1700 500 700 500'); time.sleep(2); foto('19-telefono'); sh('uiautomator dump /sdcard/u.xml'); x = re.findall(r'text="(○  [^"]+|[A-ZÁÉÍÓÚ ()·]{6,})"', sh('cat /sdcard/u.xml')); tel = [y for y in x[x.index('ALARMAS DEL TELÉFONO') + 2:] if y.startswith('○')] if 'ALARMAS DEL TELÉFONO' in x else []; ok('y los sonidos del teléfono', len(tel) >= 2, x)
if tel: ok('se elige uno del teléfono', tocar(tel[0])); time.sleep(2); ok('se escucha', sonando()); tocar('Usar este sonido'); time.sleep(3); ok('queda con su copia', f'Tono de día: {tel[0][3:]}' in bit() and 'tono-dia' in sh(f'run-as {P} ls /data/user_de/0/{P}/files'), bit().split(chr(10))[0])
cfg('--ez olvidar true --ei desde 0 --ei hasta 0'); poner(v=61, tr='baja45'); espera(lambda: 'ALARMA baja 61' in bit().split(chr(10))[0], 100); time.sleep(1); ok('la alarma suena con el elegido', sonando() and 'No se pudo abrir' not in bit().split(chr(10))[0]); cfg('--ez atender true'); poner(v=120, tr='estable'); cfg('--ez olvidar true'); abrir()
ajustes_sonidos(); sh('input swipe 500 1700 500 1300 400'); time.sleep(1)
ok('prueba el de noche desde la pantalla', tocar('Probar el de noche') or (sh('input swipe 500 1500 500 900 300') or tocar('Probar el de noche'))); time.sleep(3); ok('suena', sonando() and 'sonido de noche' in bit().split('\n')[0], bit().split('\n')[0]); cfg('--ez atender true'); sh('input keyevent 3')
print('--- cada cosa con su sonido'); desbloquear(); sh('input keyevent 3'); cfg('--ez olvidar true'); poner(v=120, tr='estable'); cfg('--es crono comer --ei seg 5'); e = espera(lambda: re.search(r'ALARMA comer · sonido de (día|noche) \(avisos\)$', bit().split(chr(10))[0]), 40, 1); time.sleep(1); ok('la espera para comer usa el sonido de los avisos', e and sonando() and 'No se pudo' not in bit().split(chr(10))[0], bit().split(chr(10))[0]); cfg('--ez atender true')
cfg('--es propio x-comer,midosis:bocina'); time.sleep(2); cfg('--es crono comer --ei seg 5'); ok('o uno propio', espera(lambda: bit().split(chr(10))[0].endswith('(avisos) (propio)'), 40, 1), bit().split(chr(10))[0]); cfg('--ez atender true'); cfg('--es crono grasa --ei seg 5'); ok('sin tocar los demás', espera(lambda: re.search(r'ALARMA grasa · .*\(avisos\)$', bit().split(chr(10))[0]), 40, 1), bit().split(chr(10))[0]); cfg('--ez atender true'); cfg('--es propio x-comer,igual'); time.sleep(1); ok('y se puede volver', 'Tono · A comer (15 minutos): igual' in bit())
print('--- con el teléfono en uso'); desbloquear(); abrir(); sh('input keyevent 3'); poner(v=63, tr='baja45'); ok('la baja suena en uso', espera(lambda: 'ALARMA baja 63' in bit(), 100, 1)); time.sleep(1); foto('14-en-uso'); ok('se oye', sonando())
# El contador de la notificación no deja usar uiautomator acá: se toca por posición (pantalla de 1080 x 2400)
sh('cmd statusbar expand-notifications'); time.sleep(2); foto('15-en-uso-panel'); sh('input tap 350 833'); ok('el botón del aviso la calla', espera(lambda: not sonando(), 8, 1)); ok('queda anotada como atendida', 'atendida' in bit().split('\n')[0], bit().split('\n')[0]); sh('cmd statusbar collapse')
sh('locksettings set-pin 1234'); cfg('--ez olvidar true'); apagar(); poner(v=59, tr='baja'); espera(lambda: 'ALARMA baja 59' in bit(), 100); time.sleep(3); ok('toca Abrir MIDOSIS bloqueado', tocar('Abrir MIDOSIS')); ok('se calla enseguida', espera(lambda: not sonando(), 5, 1)); time.sleep(2); foto('16-pide-pin')
sh('input text 1234; input keyevent 66'); time.sleep(12); foto('17-midosis'); ok('abre MIDOSIS en la app', 'MainActivity' in resumida(), resumida()[:120]); sh('locksettings clear --old 1234')
print('--- MIDOSIS completa'); ok('desbloqueado', desbloquear()); adb('reverse', 'tcp:8099', 'tcp:8099'); cfg('--ez atender true --ez olvidar true'); poner(v=112, tr='estable'); midosis()
def conectar(quien, clave, espera_rol):
    if not jsi(ve('ov-mudar')): clic('tab-sistema'); clic('nat-quien')
    time.sleep(1); jsi(f"document.querySelector('#mu-quien [data-v=\"{quien}\"]').click()"); jsi("document.getElementById('mu-url').value='http://localhost:8099/exec'"); jsi(f"document.getElementById('mu-key').value='{clave}'"); foto('20-quien'); clic('mu-ok')
    return espera(lambda: f'Conectado desde MIDOSIS ({espera_rol})' in bit(), 30)
espera(lambda: js('!!window.__midosisNativo'), 60); ok('pregunta quién lo usa', jsi(ve('ov-mudar'))); ok('se conecta como familia', conectar('Mamá', 'prueba', 'familia'), jsi("document.getElementById('mu-msg').textContent"))
ok('muestra 112 en la página', espera(lambda: js("document.getElementById('glu-val').textContent") == '112', 20)); time.sleep(2); foto('21-midosis')
jsi("(()=>{const e=document.getElementById('ga-alta');e.focus();e.value='260';e.dispatchEvent(new Event('input'));e.blur()})()"); ok('cambiar una alarma en la página cambia la de la app', espera(lambda: 'alta=260' in bit(), 8), bit()[:200])
ok('sabe si falta algún permiso', jsi("typeof MidosisNativo.faltaPermiso()") == 'boolean', jsi('MidosisNativo.faltaPermiso()')); ok('hay reconocimiento de voz (informativo)', True, jsi('MidosisNativo.hayVoz()'))
espera(lambda: 'avisoT' in sh(f'run-as {P} cat /data/user_de/0/{P}/shared_prefs/guardian.xml'), 80); sh('locksettings set-pin 1234')
hh = time.strftime('%H:%M'); id1 = 'md-' + format(0, 'x') + 'prueba1'; poner(fin=150); apagar(); reg = dict(id=id1, fecha=time.strftime('%Y-%m-%d'), hora=hh, tipo='hipo', momento='Hipoglicemia', detalle='Primera ingesta', glicemia=62, tendencia='')
registrar(registro=reg); e = espera(lambda: 'HIPO · Primera ingesta' in notif(), 90); ok('a la familia le llega el aviso de la HIPO', e, f'{e} s · {notif()}'); ok('y queda puesta la alarma para volver a medir', 'Cuenta famhipo para las' in bit() and 'CRONO.famhipo' in sh('dumpsys alarm'))
pid = sh(f'pidof {P}').strip(); adb('root'); time.sleep(4); adb('wait-for-device'); adb('reverse', 'tcp:8099', 'tcp:8099'); sh(f'kill -9 {pid}'); e = espera(lambda: 'ALARMA famhipo' in bit(), 200); ok('suena a su hora, bloqueado y con la app cerrada', e, f'{e} s'); time.sleep(3); ok('pantalla completa y sonido', arriba() and sonando() and prendida()); foto('22-hipo15')
ok('toca apagar', tocar('Entendido')); ok('se calla', espera(lambda: not sonando(), 8, 1)); time.sleep(2)
registrar(registro=dict(reg, id='md-l', tipo='lectura', momento='Lectura capilar', detalle='')); espera(lambda: 'Lectura capilar' in notif(), 90); cfg('--ez olvidar true'); apagar(); poner(v=61, tr='baja45'); n = bit().count('ALARMA baja 61'); espera(lambda: bit().count('ALARMA baja 61') > n, 100); time.sleep(4)
ok('con otros avisos en la bandeja, la baja igual abre la pantalla', arriba() and prendida() and sonando()); cfg('--ez atender true'); poner(v=112, tr='estable'); ok('y al atenderla se va todo', espera(lambda: not arriba() and not sonando() and 'Menos de' not in notif(), 8, 1), notif())
poner(fin=600); apagar(); registrar(registro=dict(reg, id=id1 + 'b', detalle='Segunda ingesta')); ok('la segunda ingesta vuelve a poner la cuenta', espera(lambda: bit().count('Cuenta famhipo para las') == 2, 90)); registrar(accion='editar', id=id1 + 'b'); ok('si se anula, se saca', espera(lambda: 'Cuenta famhipo cancelada' in bit(), 90))
nc = len(re.findall('ALARMA comer · sonido', bit())); cfg('--es crono hipo15 --ei seg 10'); cfg('--es crono comer --ei seg 13'); espera(lambda: 'ya sonaba hipo15' in bit(), 40, 1); ok('dos a la vez: manda la HIPO y la otra espera', 'ya sonaba hipo15' in bit() and len(re.findall('ALARMA comer · sonido', bit())) == nc, bit().split('\n')[:3]); cfg('--ez atender true'); ok('y suena al minuto', espera(lambda: len(re.findall('ALARMA comer · sonido', bit())) == nc + 1, 90)); time.sleep(2); foto('23-comer')
if not CORTA: ok('sin atender, vuelve a los 3 minutos', espera(lambda: len(re.findall('ALARMA comer · sonido', bit())) >= nc + 2, 290))
tocar('Entendido'); cfg('--ez atender true'); desbloquear()
print('--- aviso de las 23:45'); sh('locksettings set-pin 1234'); apagar(); cfg('--ez noche true'); ok('falta la NPH y la colación: avisa, bloqueado', espera(lambda: 'ALARMA noche' in bit(), 40, 1), bit().split(chr(10))[:2]); time.sleep(3); ok('en la pantalla y con sonido', arriba() and sonando() and 'NPH de la noche ni la colación' in notif(), notif()); foto('23-noche')
hoy = sh('date +%Y-%m-%d').strip(); ro = dict(glicemia=120, tendencia='', detalle=''); registrar(registro=dict(ro, id='md-noche-nph1', fecha=hoy, hora='22:50', tipo='dosis', momento='Pre dormir', nph=5)); registrar(registro=dict(ro, id='md-noche-col1', fecha=hoy, hora='22:40', tipo='colacion', momento='Colación', detalle='yogur')); ok('si se registra desde el otro celular, se calla solo', espera(lambda: not sonando() and not arriba(), 90), bit().split(chr(10))[:4]); cfg('--ez atender true')
cfg('--ez noche true'); ok('con todo anotado no molesta', espera(lambda: 'Noche: NPH y colación anotadas' in bit(), 40) and not sonando()); desbloquear()
if True:
    ng = len(re.findall('ALARMA grasa · sonido', bit())); cfg('--es crono grasa --ei seg 150'); sh('locksettings set-pin 1234'); adb('reboot'); time.sleep(15); adb('wait-for-device'); arranco(); adb('root'); time.sleep(4); adb('wait-for-device'); adb('reverse', 'tcp:8099', 'tcp:8099')
    ok('una cuenta puesta sobrevive al reinicio, sin desbloquear', espera(lambda: len(re.findall('ALARMA grasa · sonido', bit())) > ng, 240)); time.sleep(3); ok('se oye', sonando()); foto('24-grasa-reinicio'); cfg('--ez atender true'); sh('input keyevent 82'); time.sleep(1); time.sleep(2); desbloquear()
print('--- el celular principal'); ok('desbloqueado', desbloquear()); midosis(); espera(lambda: js('!!window.__midosisNativo'), 60); time.sleep(2); ok('cambia a principal', conectar('Juane', 'pruebaP', 'principal'), jsi("document.getElementById('mu-msg').textContent")); time.sleep(2); foto('24-dosis'); ok('muestra las dosis de la planilla', '7 U' in (jsi("document.getElementById('mu-dosis').textContent") or ''), jsi("document.getElementById('mu-dosis').textContent")); clic('mu-si'); time.sleep(8); ok('y no manda nada encima', 'PISADA' not in urllib.request.urlopen('http://127.0.0.1:8099/eco?clave=prueba&accion=alimentos').read().decode())
clic('bot-open'); time.sleep(3); foto('25-voz'); print('   micrófono:', jsi("document.getElementById('bot-st').textContent")); jsi("(()=>{document.getElementById('bot-mic').classList.contains('on')&&document.getElementById('bot-mic').click()})()"); time.sleep(4)
jsi("(()=>{const e=document.getElementById('bot-in');e.disabled=false;e.value='fútbol fuerte una hora';e.dispatchEvent(new Event('input'));document.getElementById('bot-send').click()})()"); time.sleep(1); foto('26-deporte'); clic('bot-ok'); ok('DEPORTE por comando llega a la planilla', espera(lambda: any(x['tipo'] == 'deporte' and x['detalle'] == 'FÚTBOL · esfuerzo Fuerte · 60 min' for x in registros()), 15), registros()[-1:]); clic('colok-home')
clic('tab-dosis'); clic('row-humor'); time.sleep(1); sh('input keyevent 4'); ok('Atrás vuelve al inicio', espera(lambda: js(ve('view-home')), 6, 1)); sh('input keyevent 4'); time.sleep(2); ok('y en el inicio deja MIDOSIS atrás', 'midosis' not in resumida(), resumida()[:120])
midosis(); ok('y vuelve donde estaba', jsi(ve('view-home'))); cfg('--ez olvidar true'); poner(v=63, tr='baja45'); ok('baja con MIDOSIS a la vista: suena y muestra el cartel', espera(lambda: sonando() and js(ve('ov-glu')), 100, 1), bit().split('\n')[:2]); time.sleep(1); foto('27-baja-midosis'); sh('input keyevent 3'); time.sleep(1); cfg('--ez atender true'); midosis(); ok('si se apagó afuera, al volver no queda el cartel', espera(lambda: not js(ve('ov-glu')), 8, 1)); cfg('--ez olvidar true'); poner(v=63, tr='baja45'); ok('vuelve a sonar', espera(lambda: sonando() and js(ve('ov-glu')), 100, 1))
clic('go-hipo'); ok('Empezar HIPO la calla', espera(lambda: not sonando(), 8, 1)); ok('y abre la pantalla con la lectura', jsi("document.getElementById('h-gl').value") == '63', jsi("document.getElementById('h-gl').value")); clic('h-ok'); ok('la cuenta de 15 minutos queda en el teléfono', espera(lambda: bit().count('Cuenta hipo15 para las') >= 2, 8)); ok('y la HIPO en la planilla', espera(lambda: registros()[-1]['tipo'] == 'hipo', 10)); time.sleep(1); foto('28-cuenta')
print('--- un solo motor'); HUMOR = lambda n: "(()=>{document.getElementById('row-humor').click();document.querySelectorAll('#hu-caras .cara')[%d].click();document.getElementById('hu-ok').click()})()" % n; nreg = lambda t: len([x for x in registros() if x['tipo'] == t])
poner(v=131, tr='estable'); sh('input keyevent 3'); espera(lambda: '131' in notif(), 100); time.sleep(2); sh(f'am start -n {P}/.MainActivity'); e = espera(lambda: js("document.getElementById('glu-val').textContent") == '131', 10, .2); ok('al abrir ya está la lectura del widget', 0 < e < 4, f'{e} s')
ok('la página no habla con la planilla por su cuenta', jsi("performance.getEntriesByType('resource').filter(r=>/exec|eco/.test(r.name)).length") == 0)
jsi("document.querySelectorAll('.overlay,.timer-ov').forEach(e=>e.hidden=true)"); n = nreg('humor'); poner(modo='caida'); jsi(HUMOR(0)); ok('sin conexión, el registro espera en el teléfono', espera(lambda: 'Registros esperando' in bit(), 40, 1) and nreg('humor') == n, bit().split(chr(10))[:2]); time.sleep(2); foto('28-espera')
sh('input keyevent 3'); adb('root'); time.sleep(4); adb('wait-for-device'); adb('reverse', 'tcp:8099', 'tcp:8099'); pid = sh(f'pidof {P}').strip(); sh(f'kill -9 {pid}'); time.sleep(3); poner(modo='bien'); e = espera(lambda: nreg('humor') == n + 1, 150); ok('vuelve la conexión con MIDOSIS cerrada: se manda solo', e, f'{e} s, {bit().split(chr(10))[:3]}')
midosis(); ok('y al abrirla figura guardado', espera(lambda: js("JSON.parse(localStorage.getItem('midosis-historial-v1')).filter(r=>r.sync==='pend').length") == 0, 20) and nreg('humor') == n + 1); time.sleep(2)
jsi("localStorage.removeItem('midosis-hipo-v1');location.reload()"); time.sleep(8); ok('sin la cuenta en la página, se saca del teléfono', espera(lambda: 'Cuenta hipo15 cancelada' in bit(), 15))
poner(v=120, tr='estable'); jsi("document.getElementById('eat-fcam').click()"); time.sleep(5); foto('29-camara'); ok('abre la cámara', re.search('camera', resumida(), re.I), resumida()[:160]); sh('input keyevent 4'); time.sleep(2); midosis(); ok('y volver sin foto no rompe nada', jsi('!!window.__midosisNativo'))
sh('svc wifi disable; svc data disable'); sh(f'am force-stop {P}'); time.sleep(3); midosis(); ok('sin internet también abre', espera(lambda: js('!!window.__midosisNativo'), 60), bit().split('\n')[:3]); time.sleep(2); foto('30-sin-internet'); ok('y se acuerda de todo', jsi("JSON.parse(localStorage.getItem('midosis-sync-v1')).rol") == 'principal'); sh('svc wifi enable; svc data enable')
open(f'{S}/bitacora.txt', 'w').write(bit()); open(f'{S}/logcat.txt', 'w').write('\n'.join(l for l in adb('logcat', '-d').stdout.split('\n') if re.search(r'GUARDIAN|midosis|AndroidRuntime', l))[-60000:])
ok('sin caídas', 'FATAL EXCEPTION' not in open(f'{S}/logcat.txt').read())
m = [n for c, n in R if not c]; print(f'\nAPI {sdk}: {len(R) - len(m)} OK, {len(m)} MAL'); [print('  MAL:', x) for x in m]; sys.exit(1 if m else 0)
