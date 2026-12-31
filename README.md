# Buds3 Pro Widget

App Android + widget para los Galaxy Buds3 Pro:

- Tres botones: **Aislamiento** (cancelación activa), **Apagado** y **Transparencia**.
- Batería del auricular izquierdo, el derecho y la caja por separado.
- Toca la cabecera del widget para actualizar los datos.

Usa el protocolo Bluetooth propio de Samsung, descifrado por el proyecto Galaxy Buds Client
(GPL-3.0, https://github.com/timschneeb/GalaxyBudsClient). No es oficial y Samsung puede cambiarlo.

## Compilar

Al subir el repositorio a GitHub, la pestaña **Actions** compila el APK solo.
Descárgalo en el artefacto `buds-widget-apk` de la última ejecución.

## Instalar

1. Instala el APK (permite "instalar apps desconocidas" para el navegador o gestor de archivos).
2. Abre la app, da el permiso de Bluetooth y pulsa "Probar: leer batería y modo".
3. Añade el widget: mantén pulsada la pantalla de inicio > Widgets > Buds3 Pro Widget.

Si algo falla, pulsa "Copiar diagnóstico" en la app y envía el texto.
