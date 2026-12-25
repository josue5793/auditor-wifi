package mx.cev.auditorwifi

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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

/** Sección Herramientas (#41): contenedor común sin saturar Inicio. */
@Composable
fun ToolsScreen(lastTool: String, onOpenTraceroute: () -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                Icons.Filled.Handyman, "Herramientas",
                if (lastTool.isNotBlank()) "Última usada: $lastTool"
                else "Traceroute, DNS y encendido remoto",
            )
        }
        item {
            ToolCard(
                icon = Icons.Filled.AltRoute,
                title = "Traceroute",
                description = "Saltos y latencia hasta un destino, en vivo",
                badge = "Disponible",
                enabled = true,
                onClick = onOpenTraceroute,
            )
        }
        item {
            ToolCard(
                icon = Icons.Filled.Dns,
                title = "Prueba DNS",
                description = "Compara resolutores y tiempos de respuesta",
                badge = "Próximamente",
                enabled = false,
                onClick = {},
            )
        }
        item {
            ToolCard(
                icon = Icons.Filled.PowerSettingsNew,
                title = "Wake-on-LAN",
                description = "Enciende equipos de la red a distancia",
                badge = "Próximamente",
                enabled = false,
                onClick = {},
            )
        }
    }
}

@Composable
fun ToolCard(
    icon: ImageVector,
    title: String,
    description: String,
    badge: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        shape = RoundedCornerShape(CardRadius),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 96.dp)
            .semantics { contentDescription = "$title. $description. $badge" }
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(icon, size = 52.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                StatusPill(badge)
            }
            if (enabled) {
                Icon(
                    Icons.Filled.ChevronRight, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(Modifier.size(24.dp))
            }
        }
    }
}
