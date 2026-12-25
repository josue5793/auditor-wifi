package mx.cev.auditorwifi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.cev.auditorwifi.core.DnsReport
import mx.cev.auditorwifi.core.DnsResult

/**
 * Pantalla Prueba DNS (#50), con el sistema visual del #32: barras
 * comparativas por resolvedor, mediana, mejor tiempo y éxitos/fallos,
 * recomendación y avisos sin alarmismo.
 */
@Composable
fun DnsScreen(
    running: Boolean,
    progressDone: Int,
    progressTotal: Int,
    report: DnsReport?,
    partialResults: List<DnsResult>,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    val results = report?.results ?: partialResults
    val maxMedian = results.mapNotNull { it.medianMs }.maxOrNull()?.coerceAtLeast(1) ?: 1
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                Icons.Filled.Dns,
                "Prueba DNS",
                "Qué resolvedor responde más rápido en esta red, medido ahora",
            )
            Spacer(Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(CardRadius),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Compara el DNS de tu red con Cloudflare, Google y Quad9 con consultas " +
                            "reales intercaladas. Se reporta la mediana, no el mejor caso.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                    if (running) {
                        LinearProgressIndicator(
                            progress = {
                                if (progressTotal > 0) progressDone.toFloat() / progressTotal else 0f
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Midiendo… $progressDone de $progressTotal consultas",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                        )
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                            shape = RoundedCornerShape(InnerRadius),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Cancelar", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = onStart,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                            shape = RoundedCornerShape(InnerRadius),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(
                                if (report == null) "Medir resolvedores" else "Medir de nuevo",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
        items(results) { result -> DnsResultCard(result, maxMedian) }
        if (report != null && !running) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    shape = RoundedCornerShape(CardRadius),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Recomendación", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(report.recommendation, fontSize = 14.sp)
                    }
                }
            }
            items(report.warnings) { warning ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    shape = RoundedCornerShape(CardRadius),
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Filled.WarningAmber, contentDescription = null)
                        Text(warning, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun DnsResultCard(result: DnsResult, maxMedianMs: Long) {
    val median = result.medianMs
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(InnerRadius),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 76.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(result.resolver.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        result.resolver.address,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                    )
                }
                Text(
                    median?.let { "$it ms" } ?: "sin respuesta",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                    color = if (median == null) Red else MaterialTheme.colorScheme.primary,
                )
            }
            // Barra comparativa: más corta = más rápido.
            Box(
                Modifier.fillMaxWidth().height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Box(
                    Modifier.fillMaxWidth(
                        if (median == null) 1f else (median.toFloat() / maxMedianMs).coerceIn(0.04f, 1f)
                    ).fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (median == null) Red else MaterialTheme.colorScheme.primary),
                )
            }
            Text(
                buildString {
                    append("mediana ${median?.let { "$it ms" } ?: "—"}")
                    append(" · mejor ${result.bestMs?.let { "$it ms" } ?: "—"}")
                    append(" · ${result.successes} éxitos / ${result.failures} fallos")
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
            )
        }
    }
}
