# Rato

App Android de tiempo de uso y objetivos. Todo se queda en el móvil: no declara el permiso `INTERNET`.

- `app/src/.../Core.java`: cálculo de tiempos, historial, objetivos, rachas y avisos (sin dependencias de Android).
- `app/src/.../Usage.java`: lee los eventos de `UsageStatsManager`.
- `app/assets/`: interfaz (HTML, CSS y JS locales).
- `test/CoreTest.java`: pruebas del cálculo.
- `build.sh`: compila y firma. Necesita `lib/android-33.jar` y `lib/android-35.jar`, que son los `android.jar` de esas plataformas del SDK.

## Publicar una versión

Cada cambio en `main` ejecuta `.github/workflows/publicar.yml`: pasa las pruebas, compila, firma y crea una versión con `Rato.apk`. El número de versión sube solo.

La clave de firma no está en el repositorio. Vive en el secreto `FIRMA` (el archivo `firma.jks` en base64). Conserva una copia fuera de GitHub: sin ella no podrás actualizar la app sin desinstalarla y perder el historial.
