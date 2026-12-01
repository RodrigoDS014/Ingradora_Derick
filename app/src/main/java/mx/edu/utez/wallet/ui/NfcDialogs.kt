package mx.edu.utez.wallet.ui

import android.app.Activity
import android.nfc.NfcAdapter
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import mx.edu.utez.wallet.core.StickerCodes
import mx.edu.utez.wallet.core.Terminal
import mx.edu.utez.wallet.sensors.nfc.NfcPermissionsHandler
import mx.edu.utez.wallet.sensors.nfc.NfcReaderManager
import mx.edu.utez.wallet.sensors.nfc.NfcStatus
import mx.edu.utez.wallet.sensors.nfc.NfcWriterManager
import mx.edu.utez.wallet.sensors.shared.models.SensorResult

/**
 * Retiene el NFC mientras la app está en pantalla. Sin esto, al terminar de leer o grabar
 * con el sticker todavía cerca, Android abre su propia pantalla de "Nueva etiqueta".
 */
object NfcGuard {
    private var sessions = 0
    /** Ignora las etiquetas cuando ninguna ventana está esperando un sticker. */
    fun hold(activity: Activity) {
        if (sessions > 0) return
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
        runCatching { NfcAdapter.getDefaultAdapter(activity)?.enableReaderMode(activity, { }, flags, null) }
    }
    fun begin() { sessions++ }
    fun end(activity: Activity, stillVisible: Boolean) {
        sessions--
        if (stillVisible) hold(activity)
    }
}

/**
 * Lee o graba solo mientras este contenido está en pantalla y la actividad está en primer
 * plano; al cerrarse devuelve el NFC a [NfcGuard]. [start] devuelve el fallo inmediato, si lo hay.
 */
@Composable private fun NfcSession(key: Any, start: (Activity) -> SensorResult<Unit>, onFailure: (String) -> Unit) {
    val activity = LocalActivity.current ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(key, lifecycle) {
        NfcGuard.begin()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) (start(activity) as? SensorResult.Failure)?.let { onFailure(it.message) }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            NfcGuard.end(activity, lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
    }
}

/** Aviso cuando el teléfono no tiene NFC o está apagado. */
@Composable private fun NfcUnavailable() {
    val activity = LocalActivity.current ?: return
    val status = NfcPermissionsHandler.status(activity)
    if (status == NfcStatus.UNSUPPORTED) InfoBox("Este dispositivo no tiene NFC.", true)
    if (status == NfcStatus.DISABLED) {
        InfoBox("NFC está apagado. Actívalo y regresa a la aplicación.", true)
        OutlinedButton({ activity.startActivity(NfcPermissionsHandler.settingsIntent()) }, Modifier.fillMaxWidth()) { Text("Abrir ajustes de NFC") }
    }
}

@Composable fun NfcReadDialog(onCode: (String) -> Unit, scanQr: () -> Unit, dismiss: () -> Unit) {
    val reader = remember { NfcReaderManager() }
    val latestCode by rememberUpdatedState(onCode)
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    NfcSession(attempt, { activity ->
        reader.start(activity) { result ->
            when (result) {
                is SensorResult.Success -> latestCode(result.value)
                is SensorResult.Failure -> error = result.message
            }
        }
    }) { error = it }
    AlertDialog(dismiss, title = { Text("Acerca tu celular") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Coloca la parte trasera del teléfono sobre el sticker de la terminal.")
            NfcUnavailable()
            error?.let { InfoBox(it, true) }
            OutlinedButton(scanQr, Modifier.fillMaxWidth()) { Text("Escanear el QR de la terminal") }
        }
    }, confirmButton = { if (error != null) TextButton({ error = null; attempt++ }) { Text("Reintentar") } },
        dismissButton = { TextButton(dismiss) { Text("Cancelar") } })
}

/**
 * Primero escribe un código aleatorio en el sticker y después lo registra en el servidor.
 * Si el registro falla, el sticker no funciona y se puede reintentar sin acercarlo otra vez.
 */
@Composable fun TerminalStickerDialog(terminal: Terminal, state: WalletUiState, vm: WalletViewModel) {
    val writer = remember { NfcWriterManager() }
    var writing by remember(terminal.id) { mutableStateOf(false) }
    var written by remember(terminal.id) { mutableStateOf<String?>(null) }
    var error by remember(terminal.id) { mutableStateOf<String?>(null) }
    var attempt by remember(terminal.id) { mutableIntStateOf(0) }
    if (writing) {
        val code = remember(attempt) { StickerCodes.generate() }
        NfcSession(attempt, { activity ->
            writer.start(activity, code) { result ->
                writing = false
                when (result) {
                    is SensorResult.Success -> { written = code; vm.linkSticker(terminal, code) }
                    is SensorResult.Failure -> error = result.message
                }
            }
        }) { error = it; writing = false }
    }
    AlertDialog({ if (!state.busy) vm.closeSticker() }, title = { Text("Grabar sticker") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(terminal.name)
            if (terminal.hasSticker) Text("Ya tiene un sticker. Al grabar otro, el anterior dejará de funcionar.", color = Muted)
            if (writing) {
                InfoBox("Acerca el sticker y mantenlo quieto. Su contenido se reemplazará.")
                OutlinedButton({ writing = false }, Modifier.fillMaxWidth()) { Text("Cancelar escritura") }
            } else {
                Button({ error = null; written = null; attempt++; writing = true }, Modifier.fillMaxWidth(), enabled = !state.busy) {
                    Text("Grabar sticker")
                }
                written?.let { code ->
                    if (!state.busy) TextButton({ vm.linkSticker(terminal, code) }) { Text("Reintentar registro") }
                }
            }
            NfcUnavailable()
            error?.let { InfoBox(it, true) }
        }
    }, confirmButton = { TextButton({ vm.closeSticker() }, enabled = !state.busy) { Text("Cerrar") } })
}
