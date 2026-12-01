package mx.edu.utez.wallet.core

import kotlinx.serialization.Serializable

@Serializable enum class Role { ALUMNO, ADMINISTRADOR }
@Serializable enum class StudentStatus { ACTIVO, INACTIVO }
@Serializable enum class MovementKind { RECARGA, COMPRA, ACCESO }
@Serializable data class UserProfile(
    val id: String, val username: String, val name: String, val role: Role,
    val career: String = "", val email: String = "",
    val status: StudentStatus = StudentStatus.ACTIVO, val balanceCents: Long = 0,
    val mustChangePassword: Boolean = false, val photoBase64: String? = null,
)
@Serializable data class SessionResponse(val token: String, val user: UserProfile)
@Serializable data class LoginRequest(val username: String, val password: String)
@Serializable data class PasswordRequest(val currentPassword: String, val newPassword: String)
@Serializable data class PhotoRequest(val photoBase64: String)
@Serializable data class StudentRequest(
    val name: String, val username: String, val career: String, val email: String,
    val initialPassword: String = "", val status: StudentStatus = StudentStatus.ACTIVO,
)
@Serializable data class StatusRequest(val status: StudentStatus)
@Serializable data class TopupRequest(val amountCents: Long, val testCard: String = "4242424242424242")
@Serializable data class Product(val id: String, val name: String, val description: String, val priceCents: Long,
    val available: Boolean = true, val archived: Boolean = false)
@Serializable data class ProductRequest(val name: String, val description: String, val priceCents: Long, val available: Boolean = true)
@Serializable data class OrderItem(val productId: String, val quantity: Int)
@Serializable data class OrderRequest(val items: List<OrderItem>, val studentId: String? = null)
@Serializable data class Order(
    val id: String, val studentId: String, val items: List<OrderItem>, val amountCents: Long,
    val createdAt: Long, val paid: Boolean = false,
    val lines: List<OrderLine> = emptyList(),
)
@Serializable data class OrderLine(val productId: String, val name: String, val quantity: Int, val unitPriceCents: Long)
@Serializable data class Movement(
    val id: String, val studentId: String, val kind: MovementKind,
    val title: String, val amountCents: Long, val balanceAfterCents: Long,
    val timestamp: Long, val method: String,
    val orderId: String? = null,
)
@Serializable data class TransactionResult(val movement: Movement, val balanceCents: Long)
@Serializable data class TokenResponse(val token: String, val expiresAt: Long, val purpose: String)
@Serializable data class RedeemRequest(val token: String)
@Serializable data class ResetPasswordRequest(val temporaryPassword: String)
@Serializable data class BiometricGrantResponse(val id: String, val token: String, val expiresAt: Long)
@Serializable data class AuditEntry(val id: String, val actorId: String, val actorName: String,
    val targetId: String, val targetType: String, val action: String, val details: String, val timestamp: Long)
@Serializable data class QrReview(val purpose: String, val studentName: String, val username: String,
    val expiresAt: Long, val amountCents: Long = 0, val lines: List<OrderLine> = emptyList())
@Serializable data class PurchaseReceipt(val movement: Movement, val studentName: String, val username: String,
    val lines: List<OrderLine> = emptyList(), val currency: String = "MXN", val simulated: Boolean = true)
@Serializable data class ApiError(val code: String, val message: String)
class WalletException(val statusCode: Int, val code: String, override val message: String) : RuntimeException(message)

/** Un sticker NFC representa un lugar (torniquete o caja); el celular del alumno lo lee. */
@Serializable enum class TerminalKind { ENTRADA, CAFETERIA }
@Serializable data class Terminal(val id: String, val name: String, val kind: TerminalKind,
    val active: Boolean = true, val hasSticker: Boolean = false)
@Serializable data class TerminalRequest(val name: String, val kind: TerminalKind)
@Serializable data class TerminalActiveRequest(val active: Boolean)
@Serializable data class StickerRequest(val code: String)
@Serializable enum class ChargeStatus { PENDIENTE, PAGADO, CANCELADO }
/** Cobro que la cafetería prepara en una caja; lo paga el alumno que acerque su celular. */
@Serializable data class Charge(val id: String, val terminalId: String, val lines: List<OrderLine>, val amountCents: Long,
    val createdAt: Long, val status: ChargeStatus = ChargeStatus.PENDIENTE,
    val studentName: String? = null, val movementId: String? = null)
@Serializable data class ChargeRequest(val items: List<OrderItem>)
@Serializable data class ChargeResponse(val charge: Charge? = null)
/** Respuesta al acercar el celular: en la entrada trae el acceso; en la caja, el cobro pendiente. */
@Serializable data class TapResult(val terminal: Terminal, val studentName: String,
    val access: Movement? = null, val charge: Charge? = null)

/** Movimiento con el alumno al que pertenece, para el panel de monitoreo. */
@Serializable data class ActivityEntry(val movement: Movement, val studentName: String, val username: String)

/** El panel envía una foto de la cámara de la laptop y recibe el texto del QR, si hay uno. */
@Serializable data class QrImageRequest(val imageBase64: String)
@Serializable data class QrContent(val code: String? = null)

/** Autoservicio: el alumno paga su carrito en la caja que leyó. El total confirmado evita cobrar otro precio. */
@Serializable data class CartPaymentRequest(val code: String, val items: List<OrderItem>, val expectedAmountCents: Long)
/** QR fijo de una terminal, para mostrarlo en el panel. */
@Serializable data class TerminalQr(val terminal: Terminal, val code: String, val imageBase64: String = "")

object StickerCodes {
    private val format = Regex("utez-term:[A-Za-z0-9_-]{43}")
    fun generate(): String = "utez-term:" + java.util.Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32).also { java.security.SecureRandom().nextBytes(it) })
    fun isValid(code: String) = format.matches(code)
}

object DemoAccounts {
    const val STUDENT = "20240001"
    const val STUDENT_PASSWORD = "Alumno123!"
    const val ADMIN = "admin"
    const val ADMIN_PASSWORD = "Admin123!"
}
