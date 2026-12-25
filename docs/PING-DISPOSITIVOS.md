# Ping a dispositivos (#18) — v0.4.0

Botón **Ping** por dispositivo en el localizador de la ventana principal y en
la pestaña **Equipos**.

- Ping continuo cada 1 segundo cuando el equipo responde (sin respuesta, cada intento puede tardar unos segundos), con interruptor para pausarlo/reanudarlo.
- Latencia actual, promedio, mínima y máxima.
- Enviados, respuestas, fallos y porcentaje de pérdida.
- Semáforo de estado: conectado (verde), intermitente (amarillo, hubo
  fallos) y sin respuesta (rojo, 3 fallos seguidos).
- Última respuesta y tiempo transcurrido desde que dejó de responder.
- Método indicado en pantalla: primero ICMP con `InetAddress.isReachable`
  (en Android sin root puede estar limitado) y, si no responde, respaldo
  TCP a puertos comunes (80, 443, 53, 22, 8080, 8443, 3389, 445, 554,
  9100) indicando el puerto que respondió.

La lógica de estadísticas vive en `core/Ping.kt` (`PingStats`) con pruebas
unitarias en `PingTest`; el sondeo de red está en
`NetworkEngine.pingDetailed`.
