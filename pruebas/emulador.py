"""Prueba el guardián en un emulador: lo que tiene que pasar con el teléfono bloqueado, dormido y recién prendido."""
import subprocess, time, os, re, sys, urllib.request, html, json
P = 'uy.midosis.guardian'; S = sys.argv[1]; os.makedirs(S, exist_ok=True); R = []; CORTA = len(sys.argv) > 4 and sys.argv[4] == 'corta'
def sh(*a, t=60):
    try: return subprocess.run(['adb', 'shell', *a], capture_output=True, text=True, timeout=t).stdout
    except subprocess.TimeoutExpired: return ''
def adb(*a, t=180): return subprocess.run(['adb', *a], capture_output=True, text=True, timeout=t)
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
    sh('uiautomator dump /sdcard/u.xml'); x = sh('cat /sdcard/u.xml'); m = re.search(r'text="' + re.escape(t) + r'[^"]*"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
    if not m: return False
    a, b, c, d = map(int, m.groups()); sh(f'input tap {(a + c) // 2} {(b + d) // 2}'); return True
def abrir(): sh(f'am start -W -n {P}/.MainActivity'); time.sleep(3)
def arranco(): return espera(lambda: sh('getprop sys.boot_completed').strip() == '1', 240, 3)

sdk = sh('getprop ro.build.version.sdk').strip(); print('Android API', sdk)
sh('settings put global window_animation_scale 0; settings put system screen_off_timeout 600000'); sh('cmd notification set_dnd off')
# Primero el APK final, el que se instala de verdad: que abra
print(adb('install', sys.argv[3]).stdout); abrir(); foto('00-final'); ok('el APK final abre', 'uy.midosis' in sh('dumpsys activity activities | grep -i ResumedActivity') and 'FATAL' not in adb('logcat', '-d', '-s', 'AndroidRuntime').stdout)
ok('el APK final no trae las piezas de prueba', '.Prueba' not in sh(f'dumpsys package {P}')); adb('uninstall', P)
print(adb('install', '-r', '-g', sys.argv[2]).stdout); sh('input keyevent 82')
abrir(); foto('01-conectar'); ok('abre sin conectar', 'uy.midosis' in sh('dumpsys activity activities | grep -i ResumedActivity'))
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

    print('--- reinicio, sin desbloquear'); espera(lambda: '118' in notif(), 100); adb('reboot'); time.sleep(15); adb('wait-for-device'); arranco(); adb('root'); time.sleep(4); adb('wait-for-device')
    e = espera(lambda: '118' in notif(), 200); ok('arranca antes de poner el PIN', e, f'{e} s'); ok('lo hizo sin desbloquear', 'sin desbloquear' in bit())
    cfg('--ez olvidar true'); apagar(); poner(v=60, tr='baja'); e = espera(lambda: 'ALARMA baja 60' in bit(), 120); ok('la baja suena sin desbloquear', e, f'{e} s'); time.sleep(4); ok('suena y se ve', sonando() and arriba()); foto('12-reinicio'); cfg('--ez atender true')
    sh('input keyevent 82'); time.sleep(1); sh('input text 1234; input keyevent 66'); ok('desbloqueado sigue', espera(lambda: re.search('prendido$', bit(), re.M), 90)); ok('sin errores en los ciclos', 'Error en el ciclo' not in bit()); sh('locksettings clear --old 1234')
    poner(v=130, tr='estable'); cfg('--ez olvidar true'); apagar(); espera(lambda: '130' in notif(), 100); poner(v=265, tr='sube'); ok('la alta suena', espera(lambda: 'ALARMA alta 265' in bit(), 100)); time.sleep(3); foto('13-alta'); ok('toca Entendido', tocar('Entendido')); ok('se calla', espera(lambda: not sonando(), 8, 1))
print('--- sonido de día y de noche'); sh('input keyevent 224; locksettings clear --old 1234'); sh('input keyevent 224; wm dismiss-keyguard'); cfg('--ez olvidar true')
mx = int(re.search(r'STREAM_ALARM:.*?Max: (\d+)', sh('dumpsys audio'), re.S).group(1)); esp = lambda p: str(max(1, int(mx * p / 100 + .5)))
ah = int(sh("date +%H").strip()) * 60
for nom, de, ha, pc in (('día', (ah + 180) % 1440, (ah + 240) % 1440, 50), ('noche', (ah - 60) % 1440, (ah + 120) % 1440, 80)):
    cfg(f'--ei desde {de} --ei hasta {ha} --ez olvidar true'); apagar(); poner(v=61, tr='baja45'); espera(lambda: bit().split('\n')[0].startswith('2') and 'ALARMA baja 61' in bit().split('\n')[0], 100); time.sleep(2)
    ok(f'de {nom}: usa su sonido, al {pc} %', f'sonido de {nom}' in bit().split('\n')[0] and volumen() == esp(pc) and sonando(), f'{volumen()} de {mx}, {bit().split(chr(10))[0]}'); cfg('--ez atender true'); ok('y después vuelve el volumen', espera(lambda: volumen() == v0, 6, 1), volumen())
cfg('--es tonoDia content://no/existe --ez olvidar true --ei desde 0 --ei hasta 0'); apagar(); espera(lambda: 'No se pudo abrir el tono' in bit(), 130); time.sleep(2); ok('si el tono elegido no está, suena el del teléfono', sonando() and 'No se pudo abrir el tono' in bit().split('\n')[0] and 'ALARMA baja 61' in bit().split('\n')[1], bit().split('\n')[:2]); cfg('--ez atender true')
cfg("--es tonoDia '' --ez olvidar true"); poner(v=120, tr='estable'); sh('input keyevent 224; wm dismiss-keyguard'); abrir()
for i in range(4): sh('input swipe 500 1900 500 600 400'); time.sleep(1); foto(f'18-sonido-{i}')
ok('abre para elegir el tono', tocar('♪')); time.sleep(3); foto('19-elegir-tono'); sh('input keyevent 4'); time.sleep(1); ok('prueba el de noche desde la pantalla', tocar('Probar el de noche') or (sh('input swipe 500 1500 500 900 300') or tocar('Probar el de noche'))); time.sleep(3); ok('suena', sonando() and 'sonido de noche' in bit().split('\n')[0], bit().split('\n')[0]); cfg('--ez atender true'); sh('input keyevent 3')
print('--- con el teléfono en uso'); sh('input keyevent 224; wm dismiss-keyguard'); abrir(); sh('input keyevent 3'); poner(v=63, tr='baja45'); ok('la baja suena en uso', espera(lambda: 'ALARMA baja 63' in bit(), 100, 1)); time.sleep(1); foto('14-en-uso'); ok('se oye', sonando())
# El contador de la notificación no deja usar uiautomator acá: se toca por posición (pantalla de 1080 x 2400)
sh('cmd statusbar expand-notifications'); time.sleep(2); foto('15-en-uso-panel'); sh('input tap 350 833'); ok('el botón del aviso la calla', espera(lambda: not sonando(), 8, 1)); ok('queda anotada como atendida', 'atendida' in bit().split('\n')[0], bit().split('\n')[0]); sh('cmd statusbar collapse')
sh('locksettings set-pin 1234'); cfg('--ez olvidar true'); apagar(); poner(v=59, tr='baja'); espera(lambda: 'ALARMA baja 59' in bit(), 100); time.sleep(3); ok('toca Abrir MIDOSIS bloqueado', tocar('Abrir MIDOSIS')); ok('se calla enseguida', espera(lambda: not sonando(), 5, 1)); time.sleep(2); foto('16-pide-pin')
sh('input text 1234; input keyevent 66'); time.sleep(12); foto('17-midosis'); ok('abre el navegador', re.search('chrome|browser', ''.join(re.findall(r'ResumedActivity.*', sh('dumpsys activity activities'))), re.I)); sh('locksettings clear --old 1234')
open(f'{S}/bitacora.txt', 'w').write(bit()); open(f'{S}/logcat.txt', 'w').write('\n'.join(l for l in adb('logcat', '-d').stdout.split('\n') if re.search(r'GUARDIAN|midosis|AndroidRuntime', l))[-60000:])
ok('sin caídas', 'FATAL EXCEPTION' not in open(f'{S}/logcat.txt').read())
m = [n for c, n in R if not c]; print(f'\nAPI {sdk}: {len(R) - len(m)} OK, {len(m)} MAL'); [print('  MAL:', x) for x in m]; sys.exit(1 if m else 0)
