# Privacidad y CI (#22, #10, #11)

- Respaldo Android desactivado (`allowBackup=false`): historial, alias,
  equipos frecuentes y preferencias no van al respaldo en la nube.
- Antes de generar/compartir un PDF (auditoría o recorrido) la app avisa
  que contiene SSID, BSSID, IP, MAC, fabricantes y hallazgos.
- El PDF se genera en `Dispatchers.IO`; solo compartir vuelve al hilo
  principal. Si hay más de 30 redes, el PDF dice cuántas se muestran.
  Las palabras más anchas que la línea se parten.
- CI con `permissions: contents: read` por defecto y en el job de build;
  solo el job de release con tag tiene `contents: write`. Actions fijadas
  por SHA. Ya no hay bootstrap que commitee/pushee como bot.
- La release publica el APK y su `.sha256`. El actualizador lee el digest
  SHA-256 del asset en la API de GitHub, sanitiza `apkName` y rechaza y
  borra cualquier APK cuyo hash no coincida; sin digest no descarga.
- Release con R8/minify y shrink de recursos activados.
- Nota de firma: si el secreto de firma existe en el entorno, el build
  debug local/CI también puede firmarse con la clave de producción
  (comportamiento previo en `app/build.gradle.kts`); tratar esos APK debug
  como línea de producción y no compartirlos fuera.

Pendiente de campo (Josue): aviso PDF en teléfono, compartir PDF grande
sin congelar, actualización real con hash correcto y rechazo si se altera.
