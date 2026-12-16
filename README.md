# DJ Auto

Control remoto de YouTube Music para el auto. Un teléfono Android queda con el mapa y
el Bluetooth; otro, conectado a su hotspot, elige canciones desde el navegador.

1. En DJ Auto, dar el permiso de acceso a notificaciones. Android lo exige para controlar
   la reproducción de otra app; las notificaciones no se leen. Permitir también que se muestre
   sobre otras apps: sin la burbuja visible, Android 17 deja muda la música tras una pausa.
2. Agregar listas públicas o no listadas: pegar el link, o Compartir > DJ Auto.
3. Encender el control remoto y el hotspot.
4. Escanear el QR con el otro teléfono.
5. Opcional: elegir el Bluetooth del auto para que el control se encienda y apague solo.

Antes de pasar al mapa, hay que poner una canción con YouTube Music en pantalla: desde
Android 17, la música que arranca en segundo plano puede quedar muda. El servidor solo acepta
direcciones locales y pide un código de 6 dígitos.

GitHub Actions compila el APK en cada push a `main` (artefacto `dj-auto`) y lo firma con los
secretos `KEYSTORE_B64` y `KEYSTORE_PASSWORD`, así las versiones nuevas se instalan encima.
