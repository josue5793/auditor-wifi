# Contribuir a Auditor WiFi

Gracias por ayudar a mejorar la herramienta.

## Organización multi-IA (lectura obligatoria)

Este proyecto lo construyen varias IA y una persona, Josue, que reparte el
trabajo por número de issue. Para que no nos pisemos, estas reglas son
obligatorias para cualquier IA o persona que toque el repositorio.

### Roles

- **IA constructoras:** cada una toma una cadena de issues a la vez y la
  construye en su rama, con tests y pull request.
- **Sofia, integradora:** revisa los PR, resuelve conflictos, mergea en
  orden de dependencia, sube la versión, publica la release y entrega el APK
  descargable. Nadie más mergea a `main` ni crea tags o releases.
- **Josue:** decide prioridades y reparte el trabajo por número de issue;
  su evidencia en el teléfono manda sobre cualquier hipótesis.

### Reglas de oro

1. **Nadie escribe directo en `main`.** Todo entra por rama y pull request,
   aunque sea un cambio chico.
2. **Un issue, una IA, una rama.** El nombre de la rama lleva el número:
   `feat/issue-45-clasificacion`, `fix/issue-35-actualizacion-timeout`,
   `docs/reglas-multi-ia`. Si un issue ya tiene rama o PR de otra IA, no se
   toca: se avisa a la integradora.
3. **PR apilados solo con dependencia real.** Si un PR depende de otro, la
   descripción declara el orden de la pila (p. ej. #57 → #59 → #62) y la
   base se reapunta a `main` cuando el anterior se mergea. Sin dependencia,
   la rama sale de `main`.
4. **CI verde obligatorio para pedir merge.** Sin CI verde, el PR no está
   listo. Un build verde es evidencia de compilación, no el producto
   terminado.
5. **Cada PR documenta** qué issues cubre, cómo se verificó (tests, CI,
   evidencia) y qué queda pendiente de validación en campo. Sin eso, el PR
   regresa.
6. **README y versión solo los toca la integradora** en el bump de versión:
   sección de la versión en el README, `versionName`/`versionCode` y tag en
   un solo movimiento. Las constructoras no suben versión ni publican.
7. **Un issue se cierra solo con su criterio cumplido y evidencia.** Que el
   código esté mergeado no cierra el issue si falta la prueba en el teléfono
   o en campo que el propio issue pide.
8. **Documentar mientras se construye:** avance, evidencia y decisiones en
   cada issue conforme pasan, no al final de memoria.
9. **La evidencia de campo decide.** Una captura o reporte de Josue en su
   teléfono vale más que la hipótesis de cualquier IA; un fallo de campo se
   registra como issue de bug con la evidencia, sin mandar a Josue a revisar
   ajustes que su captura ya muestra correctos.

### Flujo de trabajo

1. Josue asigna la cadena por número de issue.
2. La constructora crea su rama desde `main` (o desde la rama de la que
   depende, declarándolo), construye, agrega tests y abre el PR con CI
   verde.
3. Sofia revisa, mergea en orden de dependencia, sube versión una sola vez
   por release, publica y entrega el enlace de descarga del APK.
4. Josue valida en su teléfono o en campo; con su evidencia se cierran los
   issues cuyo criterio se cumplió.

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

1. Crea una rama desde `main` con el número de issue en el nombre.
2. Haz cambios pequeños y enfocados.
3. Verifica con el wrapper (no necesitas Gradle instalado):

   ```bash
   ./gradlew testDebugUnitTest lintDebug assembleDebug
   ```

4. Si tocas lógica pura (diagnóstico, canales, versiones, cobertura),
   agrega o ajusta pruebas en `app/src/test/`.
5. Describe qué probaste y en qué red o dispositivo, y qué queda pendiente
   de campo.

## Licencia

Al contribuir aceptas que tu aporte se publique bajo Apache License 2.0.
