# MIDOSIS Guardián (Android) — versión de prueba

Muestra todo el tiempo la lectura del sensor (notificación fija y widget) y suena con el teléfono bloqueado.
Lee la planilla de MIDOSIS (`Sensor.gs` v23) una vez por minuto; no lee el sensor directo ni calcula dosis.
**No reemplaza las alarmas de la app del sensor**, que quedan siempre prendidas.

## Instalar en el celular
**[Bajar MIDOSIS Guardián 0.2-beta1](https://github.com/sebadoj/MIDOSIS-APP/raw/main/instalar/MIDOSIS-Guardian-0.2-beta1.apk)** y abrir el archivo bajado. Se instala encima de la anterior.

0.2: sonido y volumen de día y de noche. La anterior: [0.1-beta1](https://github.com/sebadoj/MIDOSIS-APP/raw/main/instalar/MIDOSIS-Guardian-0.1-beta1.apk).
Usar solo el de la carpeta `instalar/`: los de la rama `compilado` son de las pruebas automáticas.

## Para desarrollar
- `app/` código (Kotlin, sin bibliotecas externas) · `pruebas/` planilla simulada y prueba en emulador
- Cada cambio en `main` compila y prueba solo; el resultado queda en la rama `compilado`.
- En este repositorio no van claves, direcciones de la planilla, nombres ni la firma.
