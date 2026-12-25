# Auditor WiFi

Auditoría profesional de redes wifi para técnicos e instaladores, en español y open source.

No solo mide tu red: te dice qué está mal y cómo arreglarlo.

## Qué hace la versión 0.6.2

- **Bug #35 corregido:** un timeout al buscar actualización ya no muestra banner rojo con el error crudo; es un aviso discreto en español, con reintento y sin competir por red con la auditoría. El estado de auditoría en curso ya no se encima sobre otras pestañas: detalle en Inicio e indicador compacto en el resto.
## En preparación (rama feature, sin release)

- **Herramientas y traceroute (#41–#46):** tarjeta «Herramientas» en Inicio, pantalla con Traceroute disponible y DNS/Wake-on-LAN «próximamente»; traceroute sin root con `ping` del sistema y TTL creciente, saltos en vivo, cancelable, resumen en español y limitaciones declaradas.
- **Clasificación de dispositivos (#45):** tipo probable con confianza y señales visibles (teléfono, PC Windows, Mac, DVR/cámara, TV, impresora…), icono por tipo, corrección manual por MAC/IP y clasificación en el PDF.
- Rama `feature/issues-41-46-herramientas-traceroute-clasificacion`, PR #58 abierto sin merge, CI verde (pruebas, lint y APK debug). Pendiente validación en campo en casa y CEV antes de cerrar y publicar 0.7.0. Detalle, limitaciones y checklist en [docs/HERRAMIENTAS-TRACEROUTE-CLASIFICACION.md](docs/HERRAMIENTAS-TRACEROUTE-CLASIFICACION.md).

## Qué hace la versión 0.6.1

- **Interfaz renovada (#32):** iconos por función en insignias tonales, Inicio con héroe de la red y tarjetas organizadas con estado en pastilla, encabezados con icono en todas las pantallas y navegación con etiquetas siempre visibles; fresca, organizada y elegante, con contraste correcto en temas claro y oscuro.

## Qué hace la versión 0.6.0

- **Arquitectura (#9):** estado en ViewModel que sobrevive rotación; auditoría y recorrido restaurables si Android mata el proceso (el recorrido guarda muestras y zonas cada 2 s y continúa al reabrir); pantallas partidas por archivo y tema sin colores globales mutables, legible en claro y oscuro.

## Qué hace la versión 0.5.2

- **Mediciones veraces (#21):** avisos de auditoría acumulados y en el PDF, latencia del barrido sin hostname ni puertos, mDNS/SSDP con MulticastLock, ping con texto y timeout honestos, subida medida hasta la respuesta del servidor, botón Cancelar, tráfico etiquetado como total del teléfono y conexión fijada a la red wifi.
- **SSID visible (#27):** en Android 12+ el nombre y BSSID de la red conectada se leen con NetworkCallback con información de ubicación, con respaldo desde el escaneo; ya no se pide un permiso ya concedido.

## Qué hace la versión 0.5.1

- Pantalla de inicio con tarjetas para todas las funciones (#24): auditoría y recorrido grandes, rejilla de 2 columnas para redes/canales, conexión/tráfico, dispositivos/ping, seguridad, historial/PDF y ajustes/actualización, con estado rápido, accesibilidad y barra inferior reducida a Inicio, Equipos, Recorrido y Ajustes.

## Qué hace la versión 0.5.0

- **Diagnóstico rápido** con puntuación y semáforo de estado.
- **Escaneo wifi**: redes cercanas, señal, banda, canal, ancho y seguridad.
- **Análisis de canales** 2.4 y 5 GHz con recomendación de canal óptimo.
- **Conexión**: IP, puerta de enlace, DNS, latencia, pérdida de paquetes, velocidad de bajada y subida, y tráfico total del teléfono en vivo (RX/TX, wifi + datos móviles).
- **Localizador de dispositivos en la ventana principal**: encuentra e identifica todo lo conectado al wifi por IP, nombre, MAC, fabricante, tipo de equipo y servicios, con descubrimiento mDNS/SSDP, base OUI ampliada, fuente de descubrimiento, alias personalizados persistentes y modo de localización por respuesta continua.
- **Temas de color** elegibles en Ajustes.
- **Seguridad**: WPS, cifrado débil, redes abiertas, SSID por defecto y redes con varios AP.
- **Historial local** de auditorías y recorridos.
- **Ping por dispositivo** en el localizador y en Equipos: continuo opcional (cada 1 s si el equipo responde; sin respuesta cada intento tarda unos segundos), latencia, respuestas, fallos, % de pérdida, semáforo conectado/intermitente/sin respuesta, última respuesta y método usado (ICMP/isReachable con respaldo TCP a puertos comunes). Ver [docs/PING-DISPOSITIVOS.md](docs/PING-DISPOSITIVOS.md).
- **Recorrido de cobertura por zonas**: camina el sitio, marca zonas (Sala, Patio, Aula 3) y obtén promedio/mínimo/máximo de señal, semáforo por zona, zonas a atender y cambios de AP (roaming). Funciona sin internet; ver [docs/RECORRIDO-COBERTURA.md](docs/RECORRIDO-COBERTURA.md).
- **Reporte PDF** compartible con hallazgos, recomendaciones, subida, alias, nombre de fábrica y fuente de descubrimiento.
- **Actualizaciones desde GitHub Releases**: la app detecta la versión nueva, la descarga sola y pide confirmación para instalar, como exige Android.

## Privacidad

El escaneo y el historial se quedan en el teléfono. Internet solo se usa para medir latencia y velocidad y para consultar actualizaciones en GitHub.

## Descargar

La versión más reciente está en
[GitHub Releases](https://github.com/josue5793/auditor-wifi/releases/latest).
Si tienes instalada la 0.1.0 o la 0.1.1, desinstálala una sola vez antes de
instalar la 0.2.0: aquellas se firmaron con llaves temporales distintas.
Desde la 0.1.2 todas las versiones se firman con la misma llave y se
instalan como actualización encima, sin desinstalar.

## Compilar

Con el Gradle Wrapper incluido no necesitas Gradle instalado; solo JDK 17
y Android SDK 35:

```bash
./gradlew testDebugUnitTest lintDebug   # pruebas y lint
./gradlew assembleDebug                 # APK de depuración
```

CI corre pruebas unitarias y lint en cada push/PR y compila el APK;
las releases firmadas salen de los tags `v*`.

Alternativa sin Gradle: el APK también se compila directamente en Linux
con JDK 17, Android SDK 35, `aapt2`, `javac`, el compilador de Kotlin con
plugin de Compose, `d8`, `zipalign` y `apksigner`.

```bash
python3 manual-build/resolve_deps.py   # descarga dependencias
python3 manual-build/build_apk.py      # compila, alinea, firma y verifica
```

El proceso completo, la firma y la verificación del certificado están
documentados en [docs/COMPILACION-LINUX.md](docs/COMPILACION-LINUX.md).

## Actualizaciones

Todas las actualizaciones se publican como GitHub Releases con el APK adjunto. La app consulta:

```text
GET https://api.github.com/repos/josue5793/auditor-wifi/releases/latest
```

Si el tag es mayor que la versión instalada, descarga el asset `.apk`, verifica su tamaño y ofrece instalarlo. Android no permite instalación silenciosa fuera de Google Play o dispositivos administrados, así que el usuario confirma el último paso.

## Roadmap

- **0.2:** clientes y sitios, notas, comparación antes/después.
- **0.3:** reporte con marca del técnico y exportación adicional.
- **1.0:** pruebas con técnicos reales y publicación formal.

## Contribuir

Lee [CONTRIBUTING.md](CONTRIBUTING.md). Los módulos están pensados para que puedas mejorar una parte sin tocar todo el proyecto.

## Licencia

Apache License 2.0. Ver [LICENSE](LICENSE).

## Firma de actualizaciones

Los APK de las releases se firman siempre con el mismo keystore guardado
(alias `auditor-wifi`, certificado SHA-256
`5c58b4875a9c4c8ae50cd015a2c191233fb53be96d366cc20b2637ac2850bc7b`), para que
Android acepte cada actualización sin conflicto de paquete. El keystore y su
contraseña nunca se suben al repositorio; ver
[docs/COMPILACION-LINUX.md](docs/COMPILACION-LINUX.md).
