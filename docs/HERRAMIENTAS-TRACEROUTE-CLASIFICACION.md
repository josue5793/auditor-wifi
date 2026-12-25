# Herramientas, traceroute y clasificación de dispositivos (#41–#46, #45)

Estado: **en rama feature, sin merge ni release**. Versión destino: 0.7.0.
La validación en campo (casa y CEV, capturas de Josué) sigue pendiente y es
requisito para cerrar #42, #45 y #46.

## Qué incluye

- **#41 Herramientas:** tarjeta «Herramientas» en Inicio con última
  herramienta usada; pantalla con Traceroute (disponible), Prueba DNS y
  Wake-on-LAN marcados «próximamente». Navegación en el ViewModel, sin
  perder estado al rotar. Iconos `Handyman`, `AltRoute`, `Dns`,
  `PowerSettingsNew` según el sistema visual #32, objetivos ≥48dp y
  descripción de contenido en tarjetas.
- **#43 Parser y resumen:** `core/Traceroute.kt`, lógica pura sin Android.
  Parsea por IP y patrones numéricos (tolera salida localizada): TTL
  excedido, destino alcanzado, timeout, host desconocido. Resumen en
  español que indica si la latencia alta empieza dentro o fuera de la red
  y no inventa datos en saltos sin respuesta.
- **#44 Motor:** `core/TracerouteEngine.kt`. TTL creciente con el `ping`
  del sistema, 2 sondas por salto, timeout 1 s, máximo 30 saltos, parada
  al llegar al destino, cancelación que destruye el proceso en curso,
  estado en vivo en el ViewModel y resolución inversa asíncrona opcional.
  Destinos rápidos: puerta de enlace y 8.8.8.8; host/IP manual validado
  (sin espacios ni caracteres de shell).
- **#46 Pantalla Traceroute:** `ui/TracerouteScreen.kt` con ScreenHeader e
  icono `AltRoute`, selector de destino, botón principal y Cancelar,
  lista de saltos en vivo (número, IP, nombre si resuelve, latencias y
  estado), resumen final y limitaciones visibles (ICMP filtrado, CGNAT,
  latencia orientativa).
- **#45 Clasificación de dispositivos:** `core/DeviceClassifier.kt`, motor
  por puntaje con confianza y señales visibles. Combina fabricante OUI
  (con degradación honesta ante MAC aleatoria), servicios mDNS/SSDP,
  puertos abiertos (554/8000/37777 DVR, 445/3389 PC Windows, 548 Mac,
  9100/631 impresora, 62078 iPhone, 8008 Chromecast), nombre de host y TTL
  cuando está disponible. Tipos: teléfono, PC Windows, Mac, DVR/cámara,
  TV/reproductor, impresora, router, servidor/Linux y desconocido (válido
  si no hay señales). Icono por tipo en Inicio y Equipos, clasificación y
  señales en el detalle y en el PDF, y corrección manual de tipo guardada
  por MAC con respaldo por IP, que prevalece sobre la automática.

## Pendiente de campo (no cerrar sin esto)

- **#42 Spike:** capturar en el teléfono de Josué las salidas reales de
  `ping -c 1 -W 1 -t <ttl> 8.8.8.8` con ttl 1..5 y agregarlas como
  fixtures. Hoy los tests usan salidas sintéticas etiquetadas como tales.
- **#45:** en casa y CEV, equipos conocidos clasificados correctamente con
  confianza y señales; capturas de Josué.
- **#46:** puerta de enlace y 8.8.8.8 en casa; 8.8.8.8 y servidor local en
  el CEV; host inexistente y saltos sin respuesta; release 0.7.0.

## Pruebas

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Tests nuevos: `DeviceClassifierTest` (Android/iPhone, PC Windows, Mac,
DVR Hikvision/Dahua, TV, impresora, desconocido, MAC aleatoria, corrección
manual) y `TracerouteTest` (parser, validación, resumen, parada en
destino, máximo 30 saltos, cancelación).
