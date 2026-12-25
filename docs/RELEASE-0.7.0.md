# Auditor WiFi 0.7.0 — Herramientas completas

Integración de todas las ramas trabajadas la noche del 24–25 dic 2026 sobre `main` 0.6.2, a pedido de Josué: compilar todo y generar el APK de actualización.

## Incluye
- Herramientas (#41): Traceroute, Prueba DNS y Wake-on-LAN desde Inicio.
- Traceroute (#42–#46): ping del sistema con TTL creciente, saltos en vivo, cancelable, resumen y limitaciones.
- DNS comparativa (#47–#50): UDP/53 a red/Cloudflare/Google/Quad9, intercalada, cancelable, recomendación con umbral.
- Wake-on-LAN (#51–#54): paquete mágico, frecuentes, alta desde descubierto, vigilancia con ping.
- Clasificación de dispositivos (#45): confianza, señales, icono, corrección manual MAC/IP, PDF.
- Todo lo de 0.6.2 (#35), 0.6.1 interfaz (#32), 0.6.0 arquitectura (#9), 0.5.x LAN/tráfico/recorrido/ping/inicio tarjetas.

## Ramas integradas
PR #57 Herramientas+traceroute, PR #58 +clasificación, PR #59 DNS, PR #62 Wake-on-LAN. El resto de ramas ya estaba en main.

## Pendiente campo (no cerrar hasta evidencia)
#23 validación 0.5.0, #42 spike ping TTL, #45 clasificación casa/CEV, #46 traceroute casa/CEV, #50 DNS campo, #55 WoL campo.
