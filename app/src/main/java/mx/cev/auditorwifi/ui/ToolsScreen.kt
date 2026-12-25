package mx.cev.auditorwifi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.cev.auditorwifi.core.HopState
import mx.cev.auditorwifi.core.TracerouteHop

/**
 * Sección Herramientas (#41): contenedor común de traceroute, prueba DNS y
 * Wake-on-LAN, con el sistema visual del #32.
 */
@Composable
fun ToolsScreen(lastTool: String? = null, onOpenTraceroute: () -> Unit, onOpenDns: () -> Unit, onOpenWakeOnLan: () -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                Icons.Filled.Handyman,
                "Herramientas",
                lastTool?.takeIf { it.isNotBlank() }?.let { "Última usada: $it" }
                    ?: "Diagnóstico fino para cuando la auditoría no basta",
            )
            Spacer(Modifier.height(8.dp))
        }
        item {
            ToolCard(
                icon = Icons.Filled.AltRoute,
                title = "Traceroute",
                description = "Ve salto a salto dónde se cae o se alenta la conexión",
                status = "Disponible",
                enabled = true,
                onClick = onOpenTraceroute,
            )
        }
        item {
            ToolCard(
                icon = Icons.Filled.Dns,
                title = "Prueba DNS",
                description = "Compara qué resolvedor responde más rápido en esta red",
                status = "Disponible",
                enabled = true,
                onClick = onOpenDns,
            )
        }
        item {
            ToolCard(
                icon = Icons.Filled.PowerSettingsNew,
                title = "Wake-on-LAN",
                description = "Enciende una PC cableada de la misma red desde el teléfono",
                status = "Disponible",
                enabled = true,
                onClick = onOpenWakeOnLan,
            )
        }
        item {
            Text(
                "Las herramientas miden sin cambiar el puntaje de la auditoría. " +
                    "Úsalas solo en redes propias o con permiso.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
fun ToolCard(
    icon: ImageVector,
    title: String,
    description: String,
    status: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        shape = RoundedCornerShape(CardRadius),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 104.dp)
            .semantics { contentDescription = "$title. $description. $status" }
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconBadge(icon, size = 52.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                StatusPill(status)
            }
            if (enabled) {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Pantalla mínima de traceroute para validar el motor (#44) en campo.
 * El pulido visual y la validación formal van en el issue #46.
 */
@Composable
fun TracerouteScreen(
    destination: String,
    onDestinationChange: (String) -> Unit,
    gateway: String,
    running: Boolean,
    hops: List<TracerouteHop>,
    summary: String,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                Icons.Filled.AltRoute,
                "Traceroute",
                "Saltos hasta el destino, medidos en vivo",
            )
            Spacer(Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(CardRadius),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = destination,
                        onValueChange = onDestinationChange,
                        label = { Text("Destino (IP o nombre)") },
                        singleLine = true,
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (gateway.isNotBlank() && gateway != "-") {
                            OutlinedButton(
                                onClick = { onDestinationChange(gateway) },
                                enabled = !running,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) { Text("Puerta de enlace") }
                        }
                        OutlinedButton(
                            onClick = { onDestinationChange("8.8.8.8") },
                            enabled = !running,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text("8.8.8.8") }
                    }
                    if (running) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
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
                            Text("Medir ruta", fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(
                        "Saltos con «* sin respuesta» son normales: muchos equipos filtran ICMP " +
                            "sin que haya falla; tras CGNAT los saltos del proveedor pueden no verse. " +
                            "La latencia por salto es orientativa y puede variar entre sondas. " +
                            "Máximo 30 saltos, 2 sondas por salto.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        if (summary.isNotBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    shape = RoundedCornerShape(CardRadius),
                ) {
                    Text(summary, Modifier.padding(16.dp), fontSize = 15.sp)
                }
            }
        }
        items(hops) { hop -> HopCard(hop) }
        if (running && hops.isEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.size(10.dp))
                    Text("Midiendo el primer salto…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun HopCard(hop: TracerouteHop) {
    val color = when (hop.state) {
        HopState.DESTINO -> Green
        HopState.RESPONDE -> MaterialTheme.colorScheme.primary
        HopState.INALCANZABLE -> Red
        HopState.SIN_RESPUESTA -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(InnerRadius),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                hop.number.toString(),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                color = color,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    if (hop.answered) hop.displayName else "* sin respuesta",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
                val detail = buildList {
                    if (hop.hostname != null && hop.ip != null) add(hop.ip)
                    add(hop.state.label)
                    if (hop.lossPercent > 0 && hop.answered) add("pérdida ${hop.lossPercent} %")
                }.joinToString(" · ")
                Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
            Text(
                hop.latenciesMs.joinToString("  ") { it?.let { ms -> "$ms ms" } ?: "*" },
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = color,
            )
        }
    }
}
