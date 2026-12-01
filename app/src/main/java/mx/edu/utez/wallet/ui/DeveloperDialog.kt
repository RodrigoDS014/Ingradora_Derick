package mx.edu.utez.wallet.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import mx.edu.utez.wallet.data.WalletRepository

private const val USB_ADDRESS = "http://127.0.0.1:8080"
private const val HOTSPOT_ADDRESS = "http://192.168.137.1:8080"

/** Ajustes de conexión para el equipo: dirección del servidor y opciones de prueba. */
@Composable fun DeveloperDialog(state: WalletUiState, vm: WalletViewModel, dismiss: () -> Unit) {
    var address by rememberSaveable { mutableStateOf(state.baseUrl) }
    var localOnly by rememberSaveable { mutableStateOf(state.demo) }
    var tools by rememberSaveable { mutableStateOf(vm.devTools) }
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(dismiss, title = { Text("Modo desarrollador") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(address, { address = it; result = null }, "Dirección del servidor", enabled = !localOnly)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(address == USB_ADDRESS, { address = USB_ADDRESS; result = null }, { Text("USB") }, enabled = !localOnly)
                FilterChip(address == HOTSPOT_ADDRESS, { address = HOTSPOT_ADDRESS; result = null }, { Text("Zona Wi-Fi") }, enabled = !localOnly)
            }
            OutlinedButton({
                val tested = address
                checking = true; result = null
                scope.launch {
                    val ok = WalletRepository.check(tested)
                    if (tested == address) result = ok
                    checking = false
                }
            }, Modifier.fillMaxWidth(), enabled = !localOnly && !checking && address.isNotBlank()) {
                Text(if (checking) "Probando…" else "Probar conexión")
            }
            result?.let { InfoBox(if (it) "El servidor responde." else "Sin respuesta. Revisa la dirección, la red y que el servidor esté encendido.", !it) }
            SettingSwitch("Usar sin servidor", "Datos guardados solo en este teléfono", localOnly) { localOnly = it; result = null }
            SettingSwitch("Herramientas de prueba", "Pagar en este teléfono y copiar el QR", tools) { tools = it }
        }
    }, confirmButton = {
        Button({ vm.saveConnection(localOnly, address, tools); dismiss() }, enabled = localOnly || address.isNotBlank()) { Text("Guardar") }
    }, dismissButton = { TextButton(dismiss) { Text("Cancelar") } })
}

@Composable private fun SettingSwitch(title: String, detail: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(detail, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked, change)
    }
}
