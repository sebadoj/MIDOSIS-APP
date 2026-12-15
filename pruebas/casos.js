// Genera app/src/test/resources/casos.json ejecutando la función real de la planilla:  node casos.js ruta/a/Sensor.gs
const fs = require('fs'); const src = fs.readFileSync(process.argv[2], 'utf8');
const f = new Function(src + '\nreturn glucosaEvaluar_;')();
let s = 23; const r = () => (s = (s * 1103515245 + 12345) % 2147483648) / 2147483648, de = a => a[Math.floor(r() * a.length)];
const A = 1800000000000, out = [];
for (let i = 0; i < 4000; i++) {
  const p = {baja: de([70, 80, 100]), alta: de([0, 180, 250]), bajando: de([0, 1]), subiendo: de([0, 1]), sinDatos: de([0, 15, 20, 30])};
  const l = {t: A - de([0, 3, 14, 15, 16, 19, 25, 31, 200, 719, 800]) * 60000, v: de([40, 54, 55, 69, 70, 74, 75, 84, 85, 120, 169, 171, 181, 239, 241, 251, 400]), tr: de(['', 'sube', 'sube45', 'estable', 'baja45', 'baja']), nota: de(['', '', '', 'LO', 'HI'])};
  const e = {}; for (const k of ['baja', 'alta', 'bajando', 'subiendo', 'sinDatos']) if (r() < .6) e[k] = A - Math.floor(r() * 131) * 60000;
  const e0 = Object.assign({}, e), hipo = r() < .3, o = f(p, l, e, A, hipo); out.push({p, l, e0, e1: e, ahora: A, hipo, o});
}
fs.writeFileSync(__dirname + '/../app/src/test/resources/casos.json', JSON.stringify(out)); console.log(out.length, 'casos');
