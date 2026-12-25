package mx.cev.auditorwifi

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import mx.cev.auditorwifi.core.DeviceAliasStorage
import mx.cev.auditorwifi.core.TrafficSample
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import mx.cev.auditorwifi.core.AuditSnapshot
import mx.cev.auditorwifi.core.AuditStorage
import mx.cev.auditorwifi.core.ConnectionInfo
import mx.cev.auditorwifi.core.CoverageLevel
import mx.cev.auditorwifi.core.CoverageLogic
import mx.cev.auditorwifi.core.CoverageSample
import mx.cev.auditorwifi.core.CoverageStorage
import mx.cev.auditorwifi.core.CoverageWalk
import mx.cev.auditorwifi.core.CoverageZone
import mx.cev.auditorwifi.core.RoamingEvent
import mx.cev.auditorwifi.core.Diagnosis
import mx.cev.auditorwifi.core.Finding
import mx.cev.auditorwifi.core.LanDevice
import mx.cev.auditorwifi.core.MeasurementNotes
import mx.cev.auditorwifi.core.NetworkEngine
import mx.cev.auditorwifi.core.PingState
import mx.cev.auditorwifi.core.PingStats
import mx.cev.auditorwifi.core.ProbeResult
import mx.cev.auditorwifi.core.ReportPdf
import mx.cev.auditorwifi.core.Severity
import mx.cev.auditorwifi.core.AppThemes
import mx.cev.auditorwifi.core.ThemePrefs
import mx.cev.auditorwifi.core.WifiNetwork
import mx.cev.auditorwifi.core.channelScores
import mx.cev.auditorwifi.update.UpdateManager
import mx.cev.auditorwifi.update.UpdateState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale



@Composable
fun UpdateBanner(
    state: UpdateState,
    onDownload: (mx.cev.auditorwifi.update.UpdateInfo) -> Unit,
    onInstall: (java.io.File) -> Unit,
    onDismiss: () -> Unit,
) {
    when (state) {
        is UpdateState.Available -> Card(
            Modifier.fillMaxWidth().padding(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(8.dp))
                    Text("Actualización disponible: v${state.info.version}", fontWeight = FontWeight.Bold)
                }
                if (state.info.notes.isNotBlank()) Text(state.info.notes.take(300), fontSize = 13.sp)
                Row {
                    Button(onClick = { onDownload(state.info) }) { Text("Descargar") }
                    Spacer(Modifier.size(8.dp))
                    TextButton(onClick = onDismiss) { Text("Ahora no") }
                }
            }
        }
        is UpdateState.Downloading -> Card(
            Modifier.fillMaxWidth().padding(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("Descargando actualización v${state.info.version}: ${state.percent} %", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
            }
        }
        is UpdateState.ReadyToInstall -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Actualización lista") },
            text = { Text("La versión ${state.info.version} ya se descargó desde GitHub. Android pide tu confirmación para instalarla.") },
            confirmButton = { Button(onClick = { onInstall(state.file) }) { Text("Instalar") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Después") } },
        )
        // #35: un fallo de red al buscar actualización es menor: aviso
        // discreto y descartable, sin banner rojo de alarma.
        is UpdateState.Error -> Card(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(state.message, Modifier.weight(1f), fontSize = 13.sp)
                TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
        }
        else -> Unit
    }
}
