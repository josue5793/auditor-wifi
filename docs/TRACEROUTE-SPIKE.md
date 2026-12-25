# Spike traceroute (#42): ping del sistema con TTL

**Fecha:** 25 de diciembre de 2026
**Pregunta:** ¿el `ping` del sistema en Android acepta TTL creciente sin root y su
salida permite identificar cada salto?

## Evidencia

- Android incluye el `ping` de **iputils** de AOSP (`platform/external/iputils`,
  instalado como `/system/bin/ping`). Su documentación oficial define
  `-t ttl` («Set the IP Time to Live», solo ping IPv4), además de `-c count`,
  `-W timeout` y `-n` (sin resolución de nombres).
  Fuente: https://android.googlesource.com/platform/external/iputils/+/refs/heads/security-oc-release/doc/ping.sgml
- Con TTL creciente, cada router intermedio responde ICMP Time Exceeded y
  iputils lo imprime como `From <ip> icmp_seq=1 Time to live exceeded`; al
  llegar, la respuesta normal es `64 bytes from <ip>: icmp_seq=1 ttl=<n> time=<ms> ms`.
  Es la técnica habitual de traceroute sin root en Android.
- La app ya usa ICMP sin root vía `InetAddress.isReachable` para el ping por
  dispositivo (#18), verificado en campo el 24 dic 2026 (14/14 respuestas),
  lo que confirma que el teléfono de Josue no bloquea ICMP saliente.

## Decisión de ruta

**Principal:** `ping -n -c 1 -W 1 -t <ttl> <destino>` ejecutado con
`ProcessBuilder`, primero `/system/bin/ping` y luego `ping` del PATH.
2 sondas por salto, timeout de 1 s por sonda y límite duro de 2.5 s por
proceso; cancelar destruye el proceso.

**Respaldo descartado por ahora:** UDP con `DatagramSocket.setTimeToLive()`.
Android no entrega de forma fiable la IP del router que genera el error ICMP,
así que el resultado sería parcial (saltos sin identificar). Solo se
consideraría si en algún teléfono el binario `ping` no existiera o no
aceptara `-t`; en ese caso la app ya avisa con error claro en pantalla en
vez de inventar saltos.

## Formatos de salida (fixtures de los tests, #43)

```text
PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.
From 192.168.1.254 icmp_seq=1 Time to live exceeded
```
```text
64 bytes from 8.8.8.8: icmp_seq=1 ttl=57 time=9.84 ms
```
```text
From 192.168.1.254 icmp_seq=1 Destination Host Unreachable
```
```text
ping: noexiste.invalid: Name or service not known
```
Timeout: sin líneas de respuesta, solo el bloque de estadísticas con
`100% packet loss`. La línea de error (TTL excedido) no trae `time=`, así
que la latencia de ese salto se mide con el tiempo del proceso.

El parser se apoya en IPs y patrones numéricos (`icmp_seq`, `time=`), no en
texto fijo, para tolerar salida localizada según el idioma del teléfono.

## Limitaciones honestas

- Muchos routers e ISP filtran ICMP: saltos `* sin respuesta` son normales.
- Con CGNAT del proveedor los primeros saltos pueden no verse.
- La latencia por salto es orientativa: responder ICMP no es prioridad del router.
- Solo IPv4 en esta versión; un destino IPv6 se rechaza con aviso.

## Pendiente de campo

Falta la captura cruda en el teléfono de Josue (criterio del #42): correr el
traceroute de la app a 8.8.8.8 y a la puerta de enlace en casa y en el CEV y
registrar capturas en el issue. Si su binario variara el formato, el parser
se ajusta con esa salida real como fixture nuevo.
