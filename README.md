# DJ Auto

Prueba mínima: comprobar si una app de Android puede pedirle una canción puntual a
YouTube Music mientras Maps está en pantalla.

La app usa el acceso a notificaciones solo porque Android lo exige para controlar
la reproducción de otra app. No lee notificaciones ni tiene permiso de internet.

GitHub Actions compila el APK en cada push a `main` (artefacto `dj-auto`).
