package mx.cev.auditorwifi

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.cev.auditorwifi.core.WakeOnLanLogic
import mx.cev.auditorwifi.core.WolDevice
import mx.cev.auditorwifi.core.WolWatchState

/**
 * Pantalla Wake-on-LAN (#54): frecuentes con encendido en un toque,
 * alta manual validada, aviso de requisitos antes del primer envío y
 * vigilancia con ping (#53) con estados honestos.
 */
@Composable
fun WakeOnLanScreen(
    devices: List<WolDevice>,
    requirementsSeen: Boolean,
    watchState: WolWatchState,
    watchMessage: String,
    watchingMac: String?,
    onSaveDevice: (WolDevice) -> Unit,
    onDeleteDevice: (WolDevice) -> Unit,
    onWake: (WolDevice) -> Unit,
    onCancelWatch: () -> Unit,
    onRequirementsSeen: () -> Unit,
) {
    var editing by remember { mutableStateOf<WolDevice?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<WolDevice?>(null) }
    var pendingWake by remember { mutableStateOf<WolDevice?>(null) }

    fun requestWake(device: WolDevice) {
        if (requirementsSeen) onWake(device) else pendingWake = device
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                Icons.Filled.PowerSettingsNew,
                "Wake-on-LAN",
                "Enciende una PC cableada de la misma red",
            )
            Spacer(Modifier.height(8.dp))
        }
        if (watchMessage.isNotBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = when (watchState) {
                            WolWatchState.AWAKE -> MaterialTheme.colorScheme.primaryContainer
                            WolWatchState.TIMEOUT, WolWatchState.ERROR ->
                                MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.surface
                        },
                        contentColor = when (watchState) {
                            WolWatchState.AWAKE -> MaterialTheme.colorScheme.onPrimaryContainer
                            WolWatchState.TIMEOUT, WolWatchState.ERROR ->
                                MaterialTheme.colorScheme.onErrorContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    ),
                    shape = RoundedCornerShape(CardRadius),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (watchState == WolWatchState.WAITING ||
                                watchState == WolWatchState.SENDING
                            ) {
                                CircularProgressIndicator(Modifier.size(20.dp))
                            }
                            Text(watchMessage, Modifier.weight(1f), fontSize = 15.sp)
                        }
                        if (watchState == WolWatchState.WAITING) {
                            OutlinedButton(
                                onClick = onCancelWatch,
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                                shape = RoundedCornerShape(InnerRadius),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text("Cancelar vigilancia", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        item { RequirementsCard(seen = requirementsSeen, onSeen = onRequirementsSeen) }
        item {
            Button(
                onClick = { adding = true },
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp)
                    .semantics { contentDescription = "Agregar equipo frecuente" },
                shape = RoundedCornerShape(InnerRadius),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Agregar equipo", fontWeight = FontWeight.Bold)
            }
            Text(
                "También puedes dar de alta un equipo desde Equipos, sin teclear su MAC.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (devices.isEmpty()) {
            item {
                Text(
                    "Todavía no hay equipos frecuentes. Agrega la PC que quieres encender " +
                        "con su MAC, o dala de alta desde Equipos tras una auditoría.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                )
            }
        }
        items(devices, key = { it.id }) { device ->
            WolDeviceCard(
                device = device,
                watching = watchingMac == device.id &&
                    (watchState == WolWatchState.WAITING || watchState == WolWatchState.SENDING),
                onWake = { requestWake(device) },
                onEdit = { editing = device },
                onDelete = { deleting = device },
            )
        }
    }

    if (adding) {
        WolDeviceDialog(
            initial = null,
            onDismiss = { adding = false },
            onSave = { device ->
                onSaveDevice(device)
                adding = false
            },
        )
    }
    editing?.let { device ->
        WolDeviceDialog(
            initial = device,
            onDismiss = { editing = null },
            onSave = { updated ->
                if (updated.id != device.id) onDeleteDevice(device)
                onSaveDevice(updated)
                editing = null
            },
        )
    }
    deleting?.let { device ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Borrar equipo frecuente") },
            text = { Text("¿Borrar «${device.name}» (${device.mac}) de los frecuentes?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteDevice(device)
                        deleting = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("Borrar") }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleting = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("Cancelar") }
            },
        )
    }
    pendingWake?.let { device ->
        AlertDialog(
            onDismissRequest = { pendingWake = null },
            title = { Text("Antes de encender «${device.name}»") },
            text = { RequirementsText() },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRequirementsSeen()
                        pendingWake = null
                        onWake(device)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("Entendido, encender") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingWake = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun RequirementsText() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Wake-on-LAN solo funciona si se cumple todo esto:", fontSize = 14.sp)
        listOf(
            "Activado en BIOS/UEFI y en la tarjeta de red del equipo.",
            "Prácticamente solo por cable Ethernet; por WiFi casi ningún equipo despierta.",
            "En Windows, el inicio rápido puede impedirlo.",
            "El teléfono y el equipo deben estar en la misma red local.",
            "Enviar el paquete no confirma nada: la vigilancia con ping es la evidencia.",
        ).forEach { line ->
            Text("•  $line", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RequirementsCard(seen: Boolean, onSeen: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(CardRadius),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text("Requisitos", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (seen) StatusPill("Vistos")
            }
            RequirementsText()
            if (!seen) {
                OutlinedButton(
                    onClick = onSeen,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(InnerRadius),
                ) { Text("Entendido") }
            }
        }
    }
}

@Composable
private fun WolDeviceCard(
    device: WolDevice,
    watching: Boolean,
    onWake: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(CardRadius),
        modifier = Modifier.fillMaxWidth()
            .semantics { contentDescription = "Equipo frecuente ${device.name}, MAC ${device.mac}" },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconBadge(Icons.Filled.PowerSettingsNew, size = 48.dp)
                Column(Modifier.weight(1f)) {
                    Text(device.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        device.mac,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                    val detail = buildList {
                        if (device.ip.isNotBlank()) add("IP ${device.ip}")
                        if (device.broadcast.isNotBlank()) add("Broadcast ${device.broadcast}")
                    }.joinToString(" · ")
                    if (detail.isNotBlank()) {
                        Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(48.dp)
                        .semantics { contentDescription = "Editar ${device.name}" },
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null)
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp)
                        .semantics { contentDescription = "Borrar ${device.name}" },
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null)
                }
            }
            Button(
                onClick = onWake,
                enabled = !watching,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp)
                    .semantics { contentDescription = "Encender ${device.name}" },
                shape = RoundedCornerShape(InnerRadius),
            ) {
                if (watching) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Esperando respuesta…", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Filled.PowerSettingsNew, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Encender", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun WolDeviceDialog(
    initial: WolDevice?,
    onDismiss: () -> Unit,
    onSave: (WolDevice) -> Unit,
) {
    var name by remember(initial?.id) { mutableStateOf(initial?.name ?: "") }
    var mac by remember(initial?.id) { mutableStateOf(initial?.mac ?: "") }
    var ip by remember(initial?.id) { mutableStateOf(initial?.ip ?: "") }
    var broadcast by remember(initial?.id) { mutableStateOf(initial?.broadcast ?: "") }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Agregar equipo" else "Editar equipo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre (p. ej. PC laboratorio)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = mac,
                    onValueChange = { mac = it },
                    label = { Text("MAC (AA:BB:CC:DD:EE:FF)") },
                    singleLine = true,
                    isError = mac.isNotBlank() && !WakeOnLanLogic.isValidMac(mac),
                    modifier = Modifier.fillMaxWidth(),
                )
                WakeOnLanLogic.normalizeMac(mac)?.let { normalized ->
                    Text(
                        "MAC válida: $normalized",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                    )
                }
                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("IP para vigilar (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = broadcast,
                    onValueChange = { broadcast = it },
                    label = { Text("Broadcast propio (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Sin IP no hay vigilancia con ping. Sin broadcast se usa el de la red actual.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                )
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val (device, validationError) =
                        WakeOnLanLogic.validateDevice(name, mac, ip, broadcast)
                    if (device != null) onSave(device) else error = validationError ?: "Revisa los datos."
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text("Cancelar") }
        },
    )
}
