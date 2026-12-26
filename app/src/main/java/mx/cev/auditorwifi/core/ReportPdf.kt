package mx.cev.auditorwifi.core

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ReportPdf {
    /**
     * Genera y comparte el reporte PDF de auditoría incluyendo métricas de conectividad
     * (bajada, subida, jitter y resolución DNS) y el inventario detallado de dispositivos
     * con alias, nombre de fábrica, fuente de descubrimiento, latencia y servicios.
     */
    suspend fun createAndShare(
        context: Context,
        info: ConnectionInfo,
        score: Int,
        findings: List<Finding>,
        networks: List<WifiNetwork>,
        devices: List<LanDevice>,
        probe: ProbeResult?,
        coverageWalk: CoverageWalk? = null,
        warnings: List<String> = emptyList(),
    ) {
        val file = withContext(Dispatchers.IO) {
            createReportFile(context, info, score, findings, networks, devices, probe, coverageWalk, warnings)
        }
        withContext(Dispatchers.Main) { shareReport(context, file, info.ssid) }
    }

    private fun createReportFile(
        context: Context,
        info: ConnectionInfo,
        score: Int,
        findings: List<Finding>,
        networks: List<WifiNetwork>,
        devices: List<LanDevice>,
        probe: ProbeResult?,
        coverageWalk: CoverageWalk?,
        warnings: List<String>,
    ): File {
        val dir = File(context.filesDir, "reports").apply { mkdirs() }
        val file = File(dir, "auditoria-wifi-${System.currentTimeMillis()}.pdf")
        val document = PdfDocument()
        val titlePaint = Paint().apply { textSize = 22f; typeface = Typeface.DEFAULT_BOLD }
        val headPaint = Paint().apply { textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
        val bodyPaint = Paint().apply { textSize = 11.5f }
        val smallPaint = Paint().apply { textSize = 10f }
        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        var canvas = page.canvas
        var y = 48f

        fun newPage() {
            document.finishPage(page)
            pageNumber++
            page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
            canvas = page.canvas
            y = 48f
        }
        fun line(text: String, paint: Paint = bodyPaint, gap: Float = 17f) {
            wrap(text, paint, 500f).forEach { part ->
                if (y > 790f) newPage()
                canvas.drawText(part, 48f, y, paint)
                y += gap
            }
        }

        val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "MX")).format(Date())
        line("Auditor WiFi — Reporte de auditoría", titlePaint, 30f)
        line("Fecha: $date", smallPaint)
        line("Red auditada: ${info.ssid} (${info.bssid})", smallPaint)
        line("Puntuación general: $score/100", headPaint, 24f)
        // #21: los avisos de medición también van en el PDF.
        warnings.forEach { line("Aviso de medición: $it", smallPaint, 15f) }
        y += 6f
        line("Conexión", headPaint, 22f)
        line("IP: ${info.ip}   Puerta de enlace: ${info.gateway}   DNS: ${info.dns}")
        line("Señal: ${info.rssi} dBm   Enlace: ${info.linkSpeedMbps} Mbps   Frecuencia: ${info.frequency} MHz")
        probe?.let {
            line("Latencia puerta de enlace: ${it.gatewayLatencyMs?.let { v -> "$v ms" } ?: "sin respuesta"}")
            line("Latencia internet: ${it.internetLatencyMs?.let { v -> "$v ms" } ?: "sin respuesta"}   Pérdida: ${it.packetLossPercent ?: "-"} %")
            line("Jitter: ${it.jitterMs?.let { v -> "$v ms" } ?: "no medido"}   Resolución DNS: ${it.dnsLatencyMs?.let { v -> "$v ms" } ?: "no medida"}")
            line("Velocidad de bajada: ${it.downloadMbps?.let { v -> "%.1f Mbps".format(v) } ?: "no medida"}")
            line("Velocidad de subida: ${it.uploadMbps?.let { v -> "%.1f Mbps".format(v) } ?: "no medida"}")
        }
        y += 8f
        line("Hallazgos y recomendaciones", headPaint, 22f)
        findings.forEach { finding ->
            val tag = when (finding.severity) {
                Severity.OK -> "[OK]"
                Severity.WARN -> "[AVISO]"
                Severity.BAD -> "[PROBLEMA]"
                Severity.INFO -> "[INFO]"
            }
            line("$tag ${finding.title}", bodyPaint, 16f)
            line("    ${finding.detail}", smallPaint, 15f)
            if (finding.recommendation.isNotBlank()) line("    Recomendación: ${finding.recommendation}", smallPaint, 15f)
            y += 4f
        }
        coverageWalk?.let { walk ->
            y += 8f
            line("Recorrido de cobertura por zonas", headPaint, 22f)
            line("Red: ${walk.ssid} · ${walk.zones.size} zonas · ${walk.sampleCount} mediciones · Puntuación del recorrido: ${walk.score}/100", smallPaint, 15f)
            walk.zones.forEach { zone ->
                val stats = zone.averageRssi?.let {
                    "promedio $it dBm, mínimo ${zone.minRssi} dBm, máximo ${zone.maxRssi} dBm"
                } ?: "sin mediciones conectadas"
                val latency = zone.averageLatencyMs?.let { ", latencia media a la puerta de enlace $it ms" } ?: ""
                line("${zone.name}: ${zone.level.label} — $stats$latency (${zone.samples.size} mediciones, ${zone.disconnectedCount} sin conexión)", smallPaint, 15f)
            }
            if (walk.problemZones.isNotEmpty()) {
                line("Zonas a atender: ${walk.problemZones.joinToString(", ") { it.name }}", smallPaint, 15f)
            }
            walk.roamingEvents.forEach { event ->
                line("Cambio de AP en ${event.zoneName}: ${event.fromBssid} -> ${event.toBssid}", smallPaint, 15f)
            }
        }
        y += 8f
        line("Redes detectadas (${networks.size})", headPaint, 22f)
        networks.take(30).forEach { net ->
            line("${net.ssid} — ${net.band}, canal ${net.channel}, ${net.rssi} dBm, ${net.security}", smallPaint, 15f)
        }
        if (networks.size > 30) {
            line("Lista recortada: se muestran 30 de ${networks.size} redes detectadas.", smallPaint, 15f)
        }
        y += 8f
        line("Dispositivos en la red (${devices.size})", headPaint, 22f)
        devices.forEach { device ->
            val nameParts = listOfNotNull(
                device.customAlias.takeIf { it.isNotBlank() }?.let { "Alias: $it" },
                device.factoryName.takeIf { it.isNotBlank() }?.let { "Fábrica: $it" },
            )
            val details = buildList {
                add(device.ip)
                if (device.deviceType.isNotBlank()) add(device.deviceType)
                if (device.mac.isNotBlank()) add("MAC ${device.mac}")
                if (device.vendor.isNotBlank()) add(device.vendor)
                if (device.discoverySource.isNotBlank()) add("Fuente: ${device.discoverySource}")
                device.latencyMs?.let { add("respuesta al barrido ${it} ms") }
                if (device.services.isNotEmpty()) add("Servicios: ${device.services.joinToString(", ")}")
                add("Clasificación: ${device.classificationLabel}")
                if (device.classification.signals.isNotEmpty()) {
                    add("Señales: ${device.classification.signals.joinToString("; ")}")
                }
                if (device.openPorts.isNotEmpty()) add("Puertos abiertos: ${device.openPorts.joinToString(", ")}")
            }
            val header = if (nameParts.isNotEmpty()) "${nameParts.joinToString(" · ")} — " else ""
            line("$header${details.joinToString(" · ")}", smallPaint, 15f)
        }
        y += 14f
        line("Generado con Auditor WiFi, proyecto open source Apache 2.0.", smallPaint)

        document.finishPage(page)
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }

    private fun shareReport(context: Context, file: File, ssid: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Reporte de auditoría wifi — $ssid")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartir reporte"))
    }

    /** PDF de un recorrido guardado, abierto desde el historial (#16). */
    suspend fun createAndShareCoverage(context: Context, walk: CoverageWalk) {
        createAndShare(
            context = context,
            info = ConnectionInfo(ssid = walk.ssid),
            score = walk.score,
            findings = CoverageLogic.findings(walk),
            networks = emptyList(),
            devices = emptyList(),
            probe = null,
            coverageWalk = walk,
        )
    }

    /**
     * PDF de la comparación antes/después (#15): tabla con deltas y la nota
     * del cambio realizado, como evidencia del trabajo para el cliente.
     */
    suspend fun createAndShareComparison(
        context: Context,
        before: AuditSnapshot,
        after: AuditSnapshot,
        note: String,
    ) {
        val comparison = AuditComparisonLogic.compare(before, after, note)
        // Generación fuera del hilo principal, como el resto de reportes (#10).
        val file = withContext(Dispatchers.IO) { createComparisonFile(context, comparison, before, after) }
        withContext(Dispatchers.Main) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Comparación antes/después — ${after.ssid}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Compartir comparación"))
        }
    }

    private fun createComparisonFile(
        context: Context,
        comparison: AuditComparison,
        before: AuditSnapshot,
        after: AuditSnapshot,
    ): File {
        val dir = File(context.filesDir, "reports").apply { mkdirs() }
        val file = File(dir, "comparacion-antes-despues-${System.currentTimeMillis()}.pdf")
        val document = PdfDocument()
        val titlePaint = Paint().apply { textSize = 22f; typeface = Typeface.DEFAULT_BOLD }
        val headPaint = Paint().apply { textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
        val bodyPaint = Paint().apply { textSize = 11.5f }
        val smallPaint = Paint().apply { textSize = 10f }
        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        var canvas = page.canvas
        var y = 48f

        fun newPage() {
            document.finishPage(page)
            pageNumber++
            page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
            canvas = page.canvas
            y = 48f
        }
        fun line(text: String, paint: Paint = bodyPaint, gap: Float = 17f) {
            wrap(text, paint, 500f).forEach { part ->
                if (y > 790f) newPage()
                canvas.drawText(part, 48f, y, paint)
                y += gap
            }
        }

        val format = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "MX"))
        line("Auditor WiFi — Comparación antes/después", titlePaint, 30f)
        line("Antes: ${before.ssid} · ${format.format(Date(before.timestamp))} · ${before.score}/100", smallPaint)
        line("Después: ${after.ssid} · ${format.format(Date(after.timestamp))} · ${after.score}/100", smallPaint)
        if (!comparison.sameSsid) {
            line("Aviso: las auditorías son de redes distintas (${before.ssid} y ${after.ssid}); la comparación es solo referencial.", smallPaint, 15f)
        }
        y += 6f
        line("Cambio realizado", headPaint, 22f)
        line(comparison.note.ifBlank { "Sin nota registrada." })
        y += 8f
        line("Resultado", headPaint, 22f)
        line(comparison.verdict)
        y += 8f
        line("Tabla antes/después", headPaint, 22f)
        comparison.rows.forEach { row ->
            val tag = when (row.direction) {
                ChangeDirection.IMPROVED -> "[MEJORÓ]"
                ChangeDirection.WORSENED -> "[EMPEORÓ]"
                ChangeDirection.SAME -> "[IGUAL]"
                ChangeDirection.UNKNOWN -> "[SIN DATO]"
            }
            line("$tag ${row.label}: ${row.beforeText} -> ${row.afterText} (${row.deltaText})", bodyPaint, 16f)
        }
        y += 8f
        line("Hallazgos de la auditoría posterior", headPaint, 22f)
        if (after.findings.isEmpty()) line("Sin hallazgos registrados.", smallPaint, 15f)
        after.findings.forEach { finding ->
            val tag = when (finding.severity) {
                Severity.OK -> "[OK]"
                Severity.WARN -> "[AVISO]"
                Severity.BAD -> "[PROBLEMA]"
                Severity.INFO -> "[INFO]"
            }
            line("$tag ${finding.title}", bodyPaint, 16f)
            line("    ${finding.detail}", smallPaint, 15f)
            if (finding.recommendation.isNotBlank()) line("    Recomendación: ${finding.recommendation}", smallPaint, 15f)
            y += 4f
        }
        y += 14f
        line("Generado con Auditor WiFi, proyecto open source Apache 2.0.", smallPaint)

        document.finishPage(page)
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> =
        wrapText(text, maxWidth) { paint.measureText(it) }

    /** Parte también palabras más anchas que la línea (#10). */
    internal fun wrapText(text: String, maxWidth: Float, measure: (String) -> Float): List<String> {
        if (measure(text) <= maxWidth) return listOf(text)
        val lines = mutableListOf<String>()
        var current = ""
        fun flush() { if (current.isNotEmpty()) { lines += current; current = "" } }
        for (rawWord in text.split(" ")) {
            var word = rawWord
            while (word.isNotEmpty() && measure(word) > maxWidth) {
                flush()
                var cut = word.length
                while (cut > 1 && measure(word.substring(0, cut)) > maxWidth) cut--
                lines += word.substring(0, cut)
                word = word.substring(cut)
            }
            if (word.isEmpty()) continue
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (measure(candidate) > maxWidth && current.isNotEmpty()) {
                flush(); current = word
            } else current = candidate
        }
        flush()
        return lines.ifEmpty { listOf("") }
    }
}
