# Recorrido de cobertura por zonas (#16)

Modo para caminar un sitio (casa, escuela, oficina) registrando la señal
WiFi por zona, localizar puntos muertos y decidir dónde ubicar o agregar
puntos de acceso.

## Cómo se usa

1. Conéctate a la red que vas a auditar.
2. En la pestaña **Recorrido**, pulsa **Iniciar recorrido**.
3. Camina a la primera zona, espera unos segundos para juntar mediciones,
   escribe su nombre (p. ej. «Sala», «Patio», «Aula 3») y pulsa
   **Guardar zona y seguir caminando**.
4. Repite en cada zona; marca al menos 3 para localizar puntos muertos.
5. Pulsa **Terminar y guardar**. El recorrido queda en **Historial**,
   donde puedes ver sus zonas y compartir su PDF. Si la red coincide,
   el recorrido más reciente también se incluye en el PDF de auditoría.

## Qué mide

- Cada 2 segundos, la **conexión activa**: RSSI, SSID/BSSID, banda,
  canal y velocidad de enlace. No hace escaneo completo, porque Android
  limita los escaneos seguidos y puede entregar resultados cacheados.
- Cada ~10 segundos, latencia corta a la puerta de enlace (solo red
  local, con tiempo límite; si no responde, la medición queda sin
  latencia en vez de bloquear el recorrido).
- **Cambios de AP (roaming):** si el BSSID cambia entre mediciones, se
  registra con la zona donde ocurrió.
- Todo es local: funciona sin conexión a internet y el historial se
  guarda en el teléfono.

## Semáforo por zona

Cada zona guarda promedio, mínimo y máximo de señal:

| Nivel | Promedio RSSI |
|---|---|
| Buena | −67 dBm o mejor |
| Regular | −75 a −68 dBm |
| Débil | −84 a −76 dBm |
| Sin cobertura | peor que −84 dBm, sin mediciones conectadas, o mayoría de mediciones sin conexión |

Las zonas **Débil** y **Sin cobertura** se listan como «Zonas a atender»
en pantalla, en el historial y en el PDF.

## Límites conocidos

- La medición es del teléfono en la mano del técnico: cuerpo, orientación
  y funda afectan el RSSI. Compara zonas con la misma postura.
- Sin permiso de ubicación/dispositivos cercanos, Android puede ocultar
  SSID/BSSID y el roaming no se detecta bien.
- El recorrido no dibuja un mapa del sitio; las zonas son nombres que
  escribe el técnico. La comparación antes/después entre recorridos es
  el issue #15.
