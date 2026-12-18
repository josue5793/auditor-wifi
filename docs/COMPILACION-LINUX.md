# Compilación en Linux sin Gradle ni GitHub Actions

Desde la versión 0.1.2, el APK de Auditor WiFi se compila directamente en
Linux con las herramientas oficiales del Android SDK, sin depender de Gradle
ni de GitHub Actions. Esto da control total sobre la firma: todas las
versiones se firman siempre con el mismo keystore guardado, para que Android
acepte cada actualización sin conflicto de paquete.

## Herramientas

- JDK 17 (`javac`, `java`, `jar`)
- Android SDK, plataforma 35 (`android.jar`)
- Build-tools 35: `aapt2`, `d8`, `zipalign`, `apksigner`
- Compilador de Kotlin 2.0.21 (embeddable) con el plugin de Compose
  `kotlin-compose-compiler-plugin-embeddable` 2.0.21
- Python 3 para los scripts de `manual-build/`

## Proceso

1. **Dependencias**: `manual-build/resolve_deps.py` resuelve y descarga los
   AAR/JAR de AndroidX, Compose y coroutines desde Google Maven y Maven
   Central a `manual-build/deps/`.
2. **Recursos y manifiesto**: `aapt2 compile` compila los recursos de la app
   y de cada AAR; los manifiestos de las librerías se fusionan en el de la
   app y `aapt2 link` genera el APK de recursos y las clases `R`.
3. **Código**: `javac` compila las clases `R` y `BuildConfig`; el compilador
   de Kotlin con el plugin de Compose compila el código fuente de la app.
4. **DEX**: `d8 --release --min-api 26` convierte las clases propias y las
   dependencias en `classes.dex` / `classes2.dex`.
5. **Empaquetado**: se añaden los DEX, assets, librerías nativas y
   `META-INF/services` al APK de recursos.
6. **Alineación**: `zipalign -p -f 4`.
7. **Firma**: `apksigner sign` con el keystore único de release.
8. **Verificación**: `apksigner verify --verbose --print-certs` y
   `aapt2 dump badging` confirman firma, paquete y versión antes de publicar.
9. **Publicación**: el APK ya firmado se sube como binario adjunto a la
   release correspondiente en GitHub Releases.

Todo el proceso está automatizado en `manual-build/build_apk.py`.

## Firma

- Alias de la llave: `auditor-wifi`
- Certificado SHA-256:
  `5c58b4875a9c4c8ae50cd015a2c191233fb53be96d366cc20b2637ac2850bc7b`
- El keystore y su contraseña **nunca** se suben al repositorio. El script
  los lee de variables de entorno:

```bash
export ANDROID_KEYSTORE_PATH=/ruta/segura/auditor-wifi-release.keystore
export ANDROID_KEYSTORE_PASS_FILE=/ruta/segura/keystore-pass.txt
export ANDROID_KEY_ALIAS=auditor-wifi
python3 manual-build/build_apk.py
```

> Nota histórica: las versiones 0.1.0 y 0.1.1 se compilaron en GitHub
> Actions con llaves debug temporales distintas, por lo que no pueden
> actualizarse encima. Quien las tenga debe desinstalar una sola vez e
> instalar la 0.1.2; desde ahí todas las actualizaciones usan la misma llave.

## Actualizaciones en la app

La app consulta `GET /repos/josue5793/auditor-wifi/releases/latest`, compara
el tag con la versión instalada, descarga el asset `.apk`, verifica su
tamaño y pide confirmación para instalar, como exige Android fuera de
Google Play.
