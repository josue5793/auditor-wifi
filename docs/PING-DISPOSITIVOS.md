# Ping a dispositivos (#18) — vigente en 0.7.0

Botón **Ping** por dispositivo en Inicio/localizador y en **Dispositivos**.
El modo **Localizar** usa el mismo sondeo y muestra el mismo estado.

- Ping continuo opcional: una sonda cada 1 segundo tras la respuesta anterior
  cuando el equipo responde; sin respuesta, cada intento puede tardar unos
  segundos (ICMP hasta 1.2 s y respaldo TCP a puertos comunes), así que el
  ciclo real es más largo y la pantalla lo declara.
- Latencia actual, promedio, mínima y máxima.
- Enviados, respuestas, fallos y porcentaje de pérdida de la sesión.
- Semáforo de estado: **Conectado** (verde), **Intermitente** (amarillo:
  fallos recientes o recuperación aún no confirmada) y **Sin respuesta**
  (rojo: 3 fallos seguidos). Tras 3 respuestas seguidas el semáforo vuelve a
  Conectado sin borrar la pérdida histórica de la sesión.
- Última respuesta y tiempo transcurrido desde que dejó de responder,
  actualizado cada segundo aunque una sonda siga en curso o el continuo esté
  pausado.
- Método indicado en pantalla: primero ICMP con `InetAddress.isReachable`
  (en Android sin root puede estar limitado) y, si no responde, respaldo
  TCP a puertos comunes (80, 443, 53, 22, 8080, 8443, 3389, 445, 554,
  9100) indicando el puerto que respondió. Que un equipo no responda no
  prueba que esté apagado: puede filtrar ICMP y no tener puertos abiertos.

La lógica de estadísticas vive en `core/Ping.kt` (`PingStats`) con pruebas
unitarias en `PingTest`; el sondeo de red está en
`NetworkEngine.pingDetailed` y las pantallas en `ui/HomeScreen.kt`
(`PingDeviceDialog`, `LocateDeviceDialog`) y `ui/DevicesScreen.kt`.

## Estado del issue

La función se publicó en la 0.4.0, entró a `main` en la 0.5.0 y sigue en la
0.7.0. La validación en campo (red real, equipo que se apaga y red del CEV
192.168.9.0/24 incluyendo el .4) queda agrupada en el issue #23; no se
afirma como verificada en campo hasta tener esas capturas.
