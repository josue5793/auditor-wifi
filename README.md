# Auditor WiFi

Auditoría profesional de redes wifi para técnicos e instaladores, en español
y open source (Apache License 2.0).

No solo mide tu red: te dice qué está mal y cómo arreglarlo. Está pensada
para trabajo de campo en escuelas y redes propias: llegar, auditar, encontrar
el problema y dejar un reporte que otra persona pueda entender.

Versión publicada actual: **0.8.0**. Requiere Android 8.0 (API 26) o superior.

## Qué hace la versión 0.8.0

- **Auditoría con puntuación y semáforo**: diagnóstico rápido de la red
  conectada con hallazgos y recomendaciones en español.
- **Escaneo wifi**: redes cercanas, señal, banda, canal, ancho y seguridad,
  con análisis de canales 2.4 y 5 GHz y recomendación de canal.
- **Conexión**: SSID/BSSID, IP, puerta de enlace, DNS, latencia, pérdida de
  paquetes, velocidad de bajada y subida, y tráfico total del teléfono en
  vivo.
- **Equipos**: descubrimiento de dispositivos de la red por IP, nombre, MAC,
  fabricante, servicios mDNS/SSDP y fuente de descubrimiento, con alias
  personalizados persistentes, ping por dispositivo y clasificación por tipo
  probable (teléfono, PC Windows, Mac, DVR/cámara, TV, impresora…) con
  confianza, señales visibles y corrección manual. La clasificación es una
  estimación con evidencia, no una certeza: «Desconocido» es una respuesta
  válida.
- **Seguridad**: WPS, cifrado débil, redes abiertas, SSID por defecto y redes
  con varios AP.
- **Recorrido de cobertura por zonas**: camina el sitio, marca zonas y obtén
  promedio/mínimo/máximo de señal, semáforo por zona, zonas a atender y
  cambios de AP. Funciona sin internet. Ver
  [docs/RECORRIDO-COBERTURA.md](docs/RECORRIDO-COBERTURA.md).
- **Herramientas** (nuevo en 0.7.0):
  - **Traceroute sin root** con el `ping` del sistema y TTL creciente:
    saltos en vivo, cancelable, saltos sin respuesta mostrados sin inventar
    datos y resumen en español de si la lentitud empieza dentro o fuera de
    tu red.
  - **Prueba DNS comparativa**: consultas UDP reales al DNS de la red,
    Cloudflare, Google y Quad9, con mediana y éxitos/fallos por resolvedor.
    Solo recomienda cambiar si la diferencia es real, y avisa si el DNS
    privado de Android puede alterar la medición. El resultado es de esa
    red y ese momento, no permanente.
  - **Wake-on-LAN**: paquete mágico a equipos frecuentes guardados en el
    teléfono, alta desde un equipo descubierto sin teclear la MAC, aviso de
    requisitos y vigilancia con ping que confirma si el equipo respondió o
    agota el tiempo sin fingir éxito.
- **Historial local** de auditorías y recorridos.
- **Reporte PDF** compartible con hallazgos, recomendaciones y equipos.
- **Interfaz renovada**: iconos por función, Inicio con tarjetas y estado
  rápido, temas claro y oscuro legibles.
- **Actualizaciones desde GitHub Releases**: la app detecta la versión nueva,
  la descarga y pide confirmación para instalar, como exige Android.

Lo que **no** promete esta versión: ver todos los clientes que ve el AP (un
equipo dormido o con firewall puede no responder al barrido), configurar el
router (exploración en el issue #61) ni comparaciones antes/después (issue
#15).

## Instalar y actualizar

La versión más reciente está en
[GitHub Releases](https://github.com/josue5793/auditor-wifi/releases/latest):
descarga el APK adjunto e instálalo. Android pedirá permitir la instalación
desde tu navegador o gestor de archivos la primera vez.

- Si tienes instalada la 0.1.0 o la 0.1.1, desinstálala una sola vez antes de
  instalar una versión actual: aquellas se firmaron con llaves temporales
  distintas.
- Desde la 0.1.2 todas las versiones se firman con la misma llave y se
  instalan como actualización encima, sin desinstalar.
- Dentro de la app, Ajustes puede buscar actualizaciones: consulta
  `GET https://api.github.com/repos/josue5793/auditor-wifi/releases/latest`,
  descarga el asset `.apk` si el tag es mayor que la versión instalada y
  ofrece instalarlo. Android no permite instalación silenciosa fuera de
  Google Play o dispositivos administrados, así que tú confirmas el último
  paso.

## Permisos y por qué se piden

- **Ubicación precisa y aproximada** (`ACCESS_FINE_LOCATION`,
  `ACCESS_COARSE_LOCATION`): Android la exige para leer el nombre (SSID) y
  BSSID de la red conectada y para escanear redes cercanas. Sin ella la app
  muestra «SSID no visible». La ubicación no se guarda ni se envía a ningún
  servidor.
- **Dispositivos wifi cercanos** (`NEARBY_WIFI_DEVICES`, declarado
  `neverForLocation`): escaneo wifi en Android 13+ sin usarlo para ubicarte.
- **Estado y cambio de wifi** (`ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`):
  leer la conexión actual y pedir escaneos.
- **Multicast** (`CHANGE_WIFI_MULTICAST_STATE`): recibir respuestas mDNS/SSDP
  para descubrir equipos y servicios.
- **Estado de red e internet** (`ACCESS_NETWORK_STATE`, `INTERNET`): medir
  latencia, velocidad, DNS y traceroute, y consultar actualizaciones.
- **Instalar paquetes** (`REQUEST_INSTALL_PACKAGES`): ofrecer la instalación
  de la actualización descargada, siempre con tu confirmación.

## Privacidad

El escaneo, el historial, los alias y los equipos frecuentes de Wake-on-LAN
se quedan en el teléfono. Internet solo se usa para medir latencia,
velocidad y DNS, para el traceroute y para consultar actualizaciones en
GitHub. El PDF solo sale del teléfono cuando tú lo compartes, y lleva los
datos de la auditoría (red, equipos, hallazgos): compártelo solo con quien
deba verlo.

Desde la 0.8.0 el respaldo automático de Android está apagado
(`allowBackup=false`), la app avisa antes de compartir un PDF y el
actualizador verifica el SHA-256 del APK antes de instalarlo; la
validación en campo sigue en los issues
[#10](https://github.com/josue5793/auditor-wifi/issues/10),
[#11](https://github.com/josue5793/auditor-wifi/issues/11) y
[#22](https://github.com/josue5793/auditor-wifi/issues/22).

## Historial de versiones

- **0.8.4**: alineación de versión. Las releases 0.8.1–0.8.3 corrigieron la
  firma y publicación del APK, pero el `versionName` interno quedó en 0.8.0,
  así que la app instalada se mostraba como 0.8.0. Esta versión sube
  `versionName` a 0.8.4 y `versionCode` a 17 para que la versión instalada
  coincida con la release; sin cambios funcionales respecto a 0.8.3.

- **0.8.0**: clasificación y descubrimiento reforzados (#45: ARP tras el
  barrido con equipos «sin respuesta», TTL real y tipos mDNS) y cierre de
  privacidad y CI (#22: respaldo apagado, aviso antes de compartir PDF,
  PDF fuera del hilo principal, actualizador con verificación SHA-256,
  permisos mínimos y actions por SHA). Validación en campo en curso.

- **0.7.0**: Herramientas (traceroute, prueba DNS comparativa y Wake-on-LAN),
  clasificación de dispositivos por tipo con confianza y señales, ping por
  dispositivo reforzado. Validación en campo de las herramientas en curso
  (issues #37–#55).
- **0.6.2**: bug #35 corregido: aviso de actualización discreto en español y
  estado de auditoría sin encimarse sobre otras pestañas.
- **0.6.1**: interfaz renovada (#32): iconos por función, Inicio con tarjetas
  y estado en pastilla, temas claro y oscuro con contraste correcto.
- **0.6.0**: arquitectura (#9): estado en ViewModel, auditoría y recorrido
  restaurables si Android mata el proceso.
- **0.5.2**: mediciones veraces (#21) y SSID visible en Android 12+ (#27).
- **0.5.1**: pantalla de inicio con tarjetas para todas las funciones (#24).
- **0.5.0**: descubrimiento LAN con mDNS/SSDP, tráfico en vivo, recorrido de
  cobertura por zonas (#16), ping por dispositivo (#18) y reporte PDF.

## Ruta a 1.0

La 1.0 llega cuando otro técnico pueda instalarla y usarla en una red que no
sea la del autor, sin ayuda. Trabajo abierto principal:

- Privacidad y CI: [#22](https://github.com/josue5793/auditor-wifi/issues/22)
  ([#10](https://github.com/josue5793/auditor-wifi/issues/10),
  [#11](https://github.com/josue5793/auditor-wifi/issues/11)).
- Clasificación de dispositivos, validación en campo:
  [#45](https://github.com/josue5793/auditor-wifi/issues/45).
- Herramientas, validación en campo casa y CEV:
  [#40](https://github.com/josue5793/auditor-wifi/issues/40).
- Antes/después: [#15](https://github.com/josue5793/auditor-wifi/issues/15);
  plan de canales:
  [#17](https://github.com/josue5793/auditor-wifi/issues/17); historial con
  detalle: [#12](https://github.com/josue5793/auditor-wifi/issues/12).
- Exploración del router (identificar y guiar primero; solo redes propias o
  autorizadas): [#61](https://github.com/josue5793/auditor-wifi/issues/61).

## Compilar

Con el Gradle Wrapper incluido no necesitas Gradle instalado; solo JDK 17 y
Android SDK 35:

```bash
./gradlew testDebugUnitTest lintDebug   # pruebas y lint
./gradlew assembleDebug                 # APK de depuración
```

CI corre pruebas unitarias y lint en cada push/PR y compila el APK; las
releases firmadas salen de los tags `v*`.

Alternativa sin Gradle: el APK también se compila directamente en Linux con
JDK 17, Android SDK 35, `aapt2`, `javac`, el compilador de Kotlin con plugin
de Compose, `d8`, `zipalign` y `apksigner`. El proceso completo, la firma y
la verificación del certificado están documentados en
[docs/COMPILACION-LINUX.md](docs/COMPILACION-LINUX.md).

## Contribuir

Lee [CONTRIBUTING.md](CONTRIBUTING.md) y [AGENTS.md](AGENTS.md): el proyecto
lo construyen varias IA coordinadas por Josue, con reglas de ramas, PR, CI y
cierre de issues con evidencia.

## Licencia

Apache License 2.0. Ver [LICENSE](LICENSE).

## Firma de actualizaciones

Los APK de las releases se firman siempre con el mismo keystore guardado
(alias `auditor-wifi`, certificado SHA-256
`5c58b4875a9c4c8ae50cd015a2c191233fb53be96d366cc20b2637ac2850bc7b`), para que
Android acepte cada actualización sin conflicto de paquete. El keystore y su
contraseña nunca se suben al repositorio; ver
[docs/COMPILACION-LINUX.md](docs/COMPILACION-LINUX.md).
