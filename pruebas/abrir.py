"""Abre muchas veces el APK firmado, recién instalado y ya instalado, y si se cierra muestra por qué."""
import subprocess, time, re, sys
P = 'uy.midosis.guardian'; APK = 'instalar/MIDOSIS-1.2-beta1.apk'; mal = {}
def adb(*a): return subprocess.run(['adb', *a], capture_output=True, text=True, errors='replace', timeout=180).stdout
def sh(c): return adb('shell', c)
def caso(nombre, antes):
    antes(); adb('logcat', '-b', 'all', '-c'); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(22)
    ok = P in ''.join(re.findall(r'ResumedActivity.*', sh('dumpsys activity activities'))); l = adb('logcat', '-b', 'all', '-d').split('\n'); mal.setdefault(nombre, [0, 0])[0 if ok else 1] += 1
    caida = [x for x in l if re.search(r'FATAL EXCEPTION|Fatal signal|am_crash|am_anr|render process.*(gone|crash)', x)]
    print(('OK  ' if ok else 'MAL ') + nombre, caida[:5], flush=True)
    if not ok or caida: print('\n'.join('   ' + x[:260] for x in l if re.search(r'am_(kill|crash|proc_died|proc_start)|Force stop|Killing|wm_(finish|destroy)_activity|FATAL|AndroidRuntime|DEBUG  ', x) and (P in x or 'AndroidRuntime' in x or 'DEBUG' in x))[:6000], flush=True)
def nuevo(espera):
    def f(): adb('uninstall', P); adb('install', APK); time.sleep(espera)
    return f
for i in range(6): caso('recién reinstalada, al instante', nuevo(0))
for i in range(6): caso('recién instalada, a los 10 s', nuevo(10))
for i in range(8): caso('ya instalada', lambda: sh(f'am force-stop {P}; sleep 2'))
print(mal); sys.exit(1 if any(v[1] for k, v in mal.items() if 'instante' not in k) else 0)
