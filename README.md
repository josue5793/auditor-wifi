# Auditor WiFi

Auditoría profesional de redes wifi para técnicos e instaladores, en español y open source.

No solo mide tu red: te dice qué está mal y cómo arreglarlo.

## Qué hace la versión 0.1.2

- **Diagnóstico rápido** con puntuación y semáforo de estado.
- **Escaneo wifi**: redes cercanas, señal, banda, canal, ancho y seguridad.
- **Análisis de canales** 2.4 y 5 GHz con recomendación de canal óptimo.
- **Conexión**: IP, puerta de enlace, DNS, latencia, pérdida de paquetes y velocidad de bajada.
- **Localizador de dispositivos en la ventana principal**: encuentra e identifica todo lo conectado al wifi por IP, nombre, MAC, fabricante, tipo de equipo y servicios, con modo de localización por respuesta continua.
- **Temas de color** elegibles en Ajustes.
- **Seguridad**: WPS, cifrado débil, redes abiertas, SSID por defecto y redes con varios AP.
- **Historial local** de auditorías.
- **Reporte PDF** compartible con hallazgos y recomendaciones.
- **Actualizaciones desde GitHub Releases**: la app detecta la versión nueva, la descarga sola y pide confirmación para instalar, como exige Android.

## Privacidad

El escaneo y el historial se quedan en el teléfono. Internet solo se usa para medir latencia y velocidad y para consultar actualizaciones en GitHub.

## Compilar

Requisitos: JDK 17 y Android SDK 35.

```bash
gradle assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/`.

También hay un workflow de GitHub Actions que compila el APK en cada push y publica una release cuando se crea una etiqueta `vX.Y.Z`.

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

Los APK de las releases se firman siempre con la misma clave guardada en los secretos de GitHub Actions (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` y `ANDROID_KEY_PASSWORD`), para que Android acepte cada actualización sin conflicto de paquete.
