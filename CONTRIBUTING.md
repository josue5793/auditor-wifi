# Contribuir a Auditor WiFi

Gracias por ayudar a mejorar la herramienta.

## Antes de empezar

- Busca si ya existe un issue parecido.
- Para cambios grandes, abre primero un issue explicando la propuesta.
- Mantén los textos de la interfaz en español claro, pensado para técnicos en campo.

## Módulos

- `core/NetworkEngine.kt`: escaneo wifi, latencia, velocidad y dispositivos.
- `core/Diagnosis.kt`: reglas que convierten mediciones en hallazgos y recomendaciones.
- `core/Storage.kt`: historial local.
- `core/Coverage.kt` y `core/CoverageStorage.kt`: recorrido de cobertura por zonas e historial de recorridos.
- `core/ReportPdf.kt`: reporte PDF.
- `update/UpdateManager.kt`: protocolo de actualización desde GitHub Releases.
- `MainActivity.kt`: interfaz Jetpack Compose.

## Pull requests

1. Crea una rama desde `main`.
2. Haz cambios pequeños y enfocados.
3. Verifica con el wrapper (no necesitas Gradle instalado):

   ```bash
   ./gradlew testDebugUnitTest lintDebug assembleDebug
   ```

4. Si tocas lógica pura (diagnóstico, canales, versiones, cobertura),
   agrega o ajusta pruebas en `app/src/test/`.
5. Describe qué probaste y en qué red o dispositivo.

## Licencia

Al contribuir aceptas que tu aporte se publique bajo Apache License 2.0.
