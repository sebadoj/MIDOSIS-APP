# MIDOSIS (Android) — versión de prueba

MIDOSIS completa en el celular: registros, dosis, voz, fotos y la glucosa del sensor, con **alarmas aunque el teléfono esté bloqueado**.
La pantalla es la misma web de siempre (repo DOSIS), que se actualiza sola; si no hay internet usa la copia que trae la app.
Las reglas y las dosis están en la web: la app solo pone las alarmas, las cuentas regresivas, los avisos, el micrófono y la cámara.
**No reemplaza las alarmas de la app del sensor**, que quedan siempre prendidas.

## Instalar en el celular
**[Bajar MIDOSIS 1.2-beta1](https://github.com/sebadoj/MIDOSIS-APP/raw/main/instalar/MIDOSIS-1.2-beta1.apk)** y abrir el archivo bajado. Se instala encima de la anterior (o del Guardián), sin desinstalarla.

1.2: un solo motor (la glucosa está al abrir y los registros salen aunque se cierre la app), un sonido para las alarmas y otro para los avisos, aviso de las 23:45 si falta la NPH o la colación, y el día va del primer registro al último.

1.1: elegir los sonidos del teléfono, de un archivo o los 10 que trae la app; registrar la dosis que se aplica aunque no sea la recomendada; cargar registros que faltaron, con su día y su hora.

Antes, en la planilla, va el script de la versión 27 (sirve también con el 25 o el 26). Las anteriores: [1.1](https://github.com/sebadoj/MIDOSIS-APP/raw/main/instalar/MIDOSIS-1.1-beta1.apk) · [1.0](https://github.com/sebadoj/MIDOSIS-APP/raw/main/instalar/MIDOSIS-1.0-beta1.apk) · [Guardián 0.2](https://github.com/sebadoj/MIDOSIS-APP/raw/main/instalar/MIDOSIS-Guardian-0.2-beta1.apk) · [0.1](https://github.com/sebadoj/MIDOSIS-APP/raw/main/instalar/MIDOSIS-Guardian-0.1-beta1.apk).
Usar solo los de la carpeta `instalar/`: los de la rama `compilado` son de las pruebas automáticas.

## Para desarrollar
- `app/` código (Kotlin, sin bibliotecas externas) · `app/src/main/assets/web` copia de la web · `pruebas/` planilla simulada y prueba en emulador
- Cada cambio en `main` compila y prueba solo; el resultado queda en la rama `compilado`.
- En este repositorio no van claves, direcciones de la planilla, nombres ni la firma.
