package mx.cev.auditorwifi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.cev.auditorwifi.core.HopStatus
import mx.cev.auditorwifi.core.TracerouteHop

/** Pantalla Traceroute (#46): destino, saltos en vivo, resumen y limitaciones. */
@Composable
fun TracerouteScreen(
    destination: String,
    gateway: String,
    hops: List<TracerouteHop>,
    running: Boolean,
    status: String,
    onDestinationChange: (String) -> Unit,
    onStart: (String) -> Unit,
    onCancel: () -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                Icons.Filled.AltRoute, "Traceroute",
                "Saltos y latencia hasta el destino, sin root",
            )
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(CardRadius),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = destination,
                        onValueChange = onDestinationChange,
                        label = { Text("Destino (IP o nombre de host)") },
                        singleLine = true,
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (gateway.isNotBlank() && gateway != "-") {
                            OutlinedButton(
                                onClick = { onDestinationChange(gateway) },
                                enabled = !running,
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                            ) { Text("Puerta de enlace") }
                        }
                        OutlinedButton(
                            onClick = { onDestinationChange("8.8.8.8") },
                            enabled = !running,
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                        ) { Text("8.8.8.8") }
                    }
                    if (running) {
                        Button(
                            onClick = onCancel,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                            shape = RoundedCornerShape(InnerRadius),
                        ) {
                            CircularProgressIndicator(
                                Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.size(8.dp))
                            Icon(Icons.Filled.Close, contentDescription = null)
                            Spacer(Modifier.size(4.dp))
                            Text("Cancelar", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = { onStart(destination) },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                            shape = RoundedCornerShape(InnerRadius),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Iniciar traceroute", fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                }
            }
        }
        items(hops) { hop -> HopCard(hop) }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(InnerRadius),
            ) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        Icons.Filled.Info, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "Limitaciones: algunos routers filtran ICMP y aparecen como «sin respuesta» " +
                            "sin que haya falla; tras CGNAT los saltos del proveedor pueden no verse; " +
                            "la latencia es orientativa y puede variar entre sondas. Máximo 30 saltos, " +
                            "2 sondas por salto.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun HopCard(hop: TracerouteHop) {
    val color = when (hop.status) {
        HopStatus.DESTINO -> Green
        HopStatus.RESPONDE -> MaterialTheme.colorScheme.primary
        HopStatus.SIN_RESPUESTA -> Yellow
        HopStatus.ERROR -> Red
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
            IconBadge(Icons.Filled.AltRoute, size = 42.dp, container = color.copy(alpha = 0.14f), tint = color)
            Column(Modifier.weight(1f)) {
                Text(
                    "Salto ${hop.number} · ${hop.ip ?: "sin respuesta"}",
                    fontWeight = FontWeight.Bold, fontSize = 15.sp,
                )
                hop.hostname?.let {
                    Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                Text(hop.status.label, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(hop.latencyLabel, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}
