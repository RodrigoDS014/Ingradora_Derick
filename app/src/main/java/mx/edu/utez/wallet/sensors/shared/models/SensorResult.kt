package mx.edu.utez.wallet.sensors.shared.models

/** Motivos de fallo al leer o grabar un sticker. */
enum class SensorError {
    UNSUPPORTED, DISABLED, PERMISSION_DENIED, INVALID_PAYLOAD,
    IO, TAG_READ_ONLY, TAG_TOO_SMALL
}

/** Resultado uniforme de las operaciones NFC. */
sealed interface SensorResult<out T> {
    data class Success<out T>(val value: T) : SensorResult<T>
    data class Failure(val error: SensorError, val message: String) : SensorResult<Nothing>
}
