# wdmsg (Android)

Mensajería en tiempo real con WebDAV y MQTT, reproducción de vídeos a pantalla
completa, notas de voz y notificaciones con respuesta directa. Interfaz en español.

## Cómo funciona

- Aplicación Kotlin con Jetpack Compose (un solo módulo `app`), Room para la
  copia local de chats y búsqueda, Coil para imágenes/GIF/vídeo, OkHttp para
  WebDAV y Eclipse Paho para MQTT.
- Se conecta solo a los servidores que configures en Ajustes: tu WebDAV, tu
  broker MQTT (local y, si lo activas, remoto) y tu servidor ntfy. Los enlaces
  que compartes o abres en un chat pueden generar su vista previa.
- Sin telemetría, sin analítica, sin informes de fallos, sin comprobación de
  actualizaciones y sin servidor del desarrollador. La copia de seguridad de
  Android está desactivada (`allowBackup=false`).

## Compilación y publicación

- Versión actual: **1.1** (versionCode 2).
- GitHub Actions (`.github/workflows/android-apk.yml`) compila la APK de
  publicación con Gradle 9.3.1 y JDK 17 en cada push a `main`, con el botón
  manual **Run workflow** y con etiquetas `v*`. La APK queda como artefacto y
  se publica en la Release de GitHub con la etiqueta `v<versión>`.
- La compilación de publicación usa minificación, reducción de recursos y
  compresión de PNG. Si no hay clave de firma propia (variables
  `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), la APK se
  firma con la clave de depuración: puede pedir desinstalar la versión
  anterior si esta estaba firmada con otra clave, lo que borra los datos
  locales de la aplicación.

Autor: Ángel
