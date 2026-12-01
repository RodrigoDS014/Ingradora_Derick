package mx.edu.utez.wallet.sensors.nfc

import android.content.Context
import android.content.Intent
import android.nfc.NfcAdapter
import android.provider.Settings

enum class NfcStatus { UNSUPPORTED, DISABLED, ENABLED }

/** NFC no pide permiso en ejecución (basta android.permission.NFC en el manifest); solo puede estar apagado. */
object NfcPermissionsHandler {
    fun status(context: Context): NfcStatus {
        val adapter = NfcAdapter.getDefaultAdapter(context) ?: return NfcStatus.UNSUPPORTED
        return if (adapter.isEnabled) NfcStatus.ENABLED else NfcStatus.DISABLED
    }

    fun settingsIntent(): Intent = Intent(Settings.ACTION_NFC_SETTINGS)
}
