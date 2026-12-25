# Auditor WiFi 0.5.0

Integración de la rama `feat/lan-discovery-upload-traffic` con recorrido de
cobertura (#16), pruebas/lint (#4) y ping por dispositivo (#18).

## Novedades

- Descubrimiento LAN con mDNS y SSDP, base OUI ampliada y fuente de
  descubrimiento visible por equipo.
- Alias personalizados por dispositivo, persistentes por MAC con respaldo por IP,
  editables desde Inicio y Dispositivos.
- Velocidad de subida y tráfico local en vivo RX/TX del teléfono.
- Recorrido de cobertura por zonas con promedio/mínimo/máximo, semáforo,
  zonas problemáticas y roaming.
- Ping continuo por dispositivo con latencia, pérdida, semáforo, última
  respuesta y método ICMP/isReachable con respaldo TCP.
- PDF con subida, alias, nombre de fábrica, fuente de descubrimiento y recorrido.
- Rediseño limpio y temas hielo/cian y pizarra/esmeralda.

## Instalación

APK firmado con la misma llave estable de las releases anteriores; se instala
encima de 0.1.2 o posterior sin desinstalar. Android pedirá confirmación.

## Prueba en teléfono pendiente

En red real: auditar, localizar equipos, editar alias, ping a equipo encendido
y apagado, recorrido con 3 zonas, PDF y actualización desde la versión anterior.
