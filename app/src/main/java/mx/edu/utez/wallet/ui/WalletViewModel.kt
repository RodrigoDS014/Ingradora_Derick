package mx.edu.utez.wallet.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.edu.utez.wallet.core.*
import mx.edu.utez.wallet.data.LocalStateStore
import mx.edu.utez.wallet.data.WalletRepository
import mx.edu.utez.wallet.security.BiometricBinding
import java.util.UUID

data class WalletUiState(
    val user: UserProfile? = null, val busy: Boolean = false, val message: String? = null,
    val demo: Boolean = true, val movements: List<Movement> = emptyList(),
    val students: List<UserProfile> = emptyList(), val products: List<Product> = emptyList(),
    val qr: TokenResponse? = null, val order: Order? = null,
    val baseUrl: String = "http://10.0.2.2:8080", val terminalCode: String = "", val review: QrReview? = null,
    val receipt: PurchaseReceipt? = null, val detailStudent: UserProfile? = null,
    val detailMovements: List<Movement> = emptyList(), val detailAudit: List<AuditEntry> = emptyList(),
    val biometricInvalid: Boolean = false,
    val cart: Map<String, Int> = emptyMap(),
    // Acceso por QR que el administrador acaba de aprobar desde otro dispositivo.
    val accessApproved: Movement? = null,
    val terminals: List<Terminal> = emptyList(),
    val stickerTerminal: Terminal? = null,
    val chargeTerminal: Terminal? = null, val terminalCharge: Charge? = null,
    val tap: TapResult? = null, val tapCode: String = "", val tapDenied: String? = null, val tapError: String? = null,
)

class WalletViewModel(application: Application) : AndroidViewModel(application) {
    private val engine by lazy { WalletEngine(LocalStateStore(application)) }
    private var repository: WalletRepository? = null
    // Se recuerda cómo se inició sesión la última vez; por defecto, modo Servidor.
    private val settings = application.getSharedPreferences("wallet-settings", 0)
    private val mutable = MutableStateFlow(WalletUiState(demo = settings.getBoolean("demo", false),
        baseUrl = settings.getString("baseUrl", null) ?: "http://127.0.0.1:8080"))
    private fun remember(demo: Boolean, baseUrl: String) {
        settings.edit().putBoolean("demo", demo).putString("baseUrl", baseUrl).apply()
    }
    /** Muestra opciones que solo sirven para probar, como pagar en el mismo teléfono. */
    var devTools by mutableStateOf(settings.getBoolean("devTools", false))
        private set
    /** Se guarda desde el modo desarrollador, antes de iniciar sesión. */
    fun saveConnection(localOnly: Boolean, baseUrl: String, tools: Boolean) {
        val address = baseUrl.trim().trimEnd('/')
        remember(localOnly, address)
        settings.edit().putBoolean("devTools", tools).apply()
        devTools = tools
        mutable.update { it.copy(demo = localOnly, baseUrl = address) }
    }
    // Cambia con cada acción: una consulta automática anterior ya no debe sobrescribir la pantalla.
    private var generation = 0
    val state = mutable.asStateFlow()
    // Retained after network failure, so retrying a top-up uses the same idempotency key.
    private var topupAttempt: Pair<Long, String>? = null
    private var paymentAttempt: Pair<String, String>? = null
    private var chargeAttempt: Pair<String, String>? = null
    private fun action(block: suspend () -> Unit) {
        if (mutable.value.busy) return
        generation++
        mutable.update { it.copy(busy = true) }
        viewModelScope.launch {
            try { block() }
            catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                val message = when (error) {
                    is WalletException -> error.message
                    is java.io.IOException -> "No se pudo conectar con el servidor. Revisa tu conexión."
                    else -> error.message ?: "No se pudo completar la operación"
                }
                mutable.update { it.copy(message = message) }
                if (error is WalletException && error.code == "STUDENT_INACTIVE") {
                    mutable.update { it.copy(user = it.user?.takeIf { profile -> profile.role == Role.ALUMNO }
                        ?.copy(status = StudentStatus.INACTIVO) ?: it.user) }
                }
                if (error is WalletException && error.statusCode == 401) endSession(error, busy = true)
            } finally { mutable.update { it.copy(busy = false) } }
        }
    }
    private fun repo() = requireNotNull(repository)
    private fun endSession(error: WalletException, busy: Boolean) {
        repository = null
        mutable.update { WalletUiState(message = error.message, demo = it.demo, baseUrl = it.baseUrl, busy = busy,
            biometricInvalid = error.code.startsWith("BIOMETRIC_")) }
    }
    /** Consulta silenciosa para reflejar cambios hechos desde otro dispositivo o el panel. */
    suspend fun sync() {
        val current = repository ?: return
        val before = mutable.value
        val user = before.user ?: return
        if (before.busy || user.mustChangePassword) return
        val mark = generation
        fun stale() = repository !== current || generation != mark || mutable.value.busy
        try {
            val me = current.me()
            val products = current.catalog()
            if (me.role == Role.ALUMNO) {
                val movements = current.movements()
                if (stale()) return
                val known = before.movements.map { it.id }.toSet()
                val fresh = movements.filter { it.id !in known }
                val qr = mutable.value.qr
                val access = fresh.firstOrNull { qr?.purpose == "ACCESS" && it.kind == MovementKind.ACCESO && it.method == "QR" }
                val order = mutable.value.order
                val purchase = fresh.firstOrNull { order != null && it.orderId == order.id }
                mutable.update { it.copy(user = me, products = products, movements = movements) }
                if (access != null) mutable.update { it.copy(qr = null, accessApproved = access) }
                if (purchase != null) {
                    mutable.update { it.copy(qr = null, order = null, cart = emptyMap(), message = "Compra aprobada") }
                    val receipt = current.receipt(purchase.id)
                    if (!stale()) mutable.update { it.copy(receipt = receipt) }
                }
            } else {
                val students = current.students()
                val terminals = current.terminals()
                if (!stale()) mutable.update { it.copy(user = me, products = products, students = students, terminals = terminals) }
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            // Sin conexión se conserva lo último visto; una sesión vencida sí obliga a entrar de nuevo.
            if (error is WalletException && error.statusCode == 401 && !stale()) endSession(error, busy = false)
        }
    }
    fun closeAccessResult() { mutable.update { it.copy(accessApproved = null) } }
    /** Cambiar el carrito descarta el pedido preparado, que ya no coincide con lo que se ve. */
    fun setCart(productId: String, quantity: Int) {
        mutable.update { it.copy(cart = if (quantity > 0) it.cart + (productId to quantity) else it.cart - productId, order = null) }
    }
    private suspend fun refreshData() {
        val user = repo().me()
        mutable.update { it.copy(user = user) }
        if (user.mustChangePassword) return
        val products = repo().catalog()
        if (user.role == Role.ALUMNO) {
            val movements = repo().movements()
            mutable.update { it.copy(products = products, movements = movements) }
        } else {
            val students = repo().students()
            val terminals = repo().terminals()
            mutable.update { it.copy(products = products, students = students, terminals = terminals) }
        }
    }
    fun login(username: String, password: String, demo: Boolean, baseUrl: String) = action {
        val next = withContext(Dispatchers.IO) { WalletRepository(engine, if (demo) null else baseUrl.trim()) }
        val user = next.login(LoginRequest(username, password))
        repository = next
        remember(demo, baseUrl.trim().trimEnd('/'))
        mutable.update { WalletUiState(user = user, demo = demo, baseUrl = baseUrl.trim().trimEnd('/'), busy = true) }
        refreshData()
    }
    fun biometricLogin(binding: BiometricBinding) = action {
        val next = withContext(Dispatchers.IO) { WalletRepository(engine, if (binding.demo) null else binding.serverUrl) }
        val user = next.biometricLogin(binding.token)
        if (user.id != binding.userId) throw WalletException(401, "BIOMETRIC_REVOKED", "Inicia sesión con tu contraseña")
        repository = next
        remember(binding.demo, binding.serverUrl)
        mutable.update { WalletUiState(user = user, demo = binding.demo, baseUrl = binding.serverUrl, busy = true) }
        refreshData()
    }
    fun prepareBiometric(ready: (BiometricBinding) -> Unit) = action {
        val grant = repo().biometricGrant()
        val value = mutable.value; val user = requireNotNull(value.user)
        ready(BiometricBinding(grant.id, grant.token, user.id, user.username, value.demo, value.baseUrl, grant.expiresAt))
    }
    fun revokeBiometric(id: String) = action { repo().revokeBiometric(id) }
    fun clearBiometricInvalid() { mutable.update { it.copy(biometricInvalid = false) } }
    fun logout(forgetGrantId: String? = null, done: () -> Unit = {}) = action {
        try {
            if (forgetGrantId != null) repository?.revokeBiometric(forgetGrantId)
            repository?.logout()
        } catch (error: Exception) { if (error is kotlinx.coroutines.CancellationException) throw error }
        repository = null; topupAttempt = null; paymentAttempt = null; chargeAttempt = null
        mutable.update { WalletUiState(demo = it.demo, baseUrl = it.baseUrl, busy = true) }
        done()
    }
    fun refresh() = action { refreshData() }
    fun clearMessage() { mutable.update { it.copy(message = null) } }
    fun notify(message: String) { mutable.update { it.copy(message = message) } }
    fun dismissQr() { mutable.update { it.copy(qr = null) } }
    fun password(current: String, new: String, done: () -> Unit) = action {
        repo().changePassword(PasswordRequest(current, new)); refreshData()
        mutable.update { it.copy(message = "Contraseña actualizada") }; done()
    }
    fun photo(value: String) = action { repo().photo(value); refreshData(); mutable.update { it.copy(message = "Fotografía actualizada") } }
    fun topup(amount: Long, done: () -> Unit) = action {
        val attempt = topupAttempt?.takeIf { it.first == amount } ?: (amount to UUID.randomUUID().toString()).also { topupAttempt = it }
        val result = repo().topup(amount, attempt.second)
        topupAttempt = null
        mutable.update { it.copy(user = it.user?.copy(balanceCents = result.balanceCents), message = "Recarga aprobada") }
        done(); refreshData()
    }
    fun simulateAccess() = action { repo().simulateAccess(); refreshData(); mutable.update { it.copy(message = "Acceso registrado") } }
    fun accessQr() = action { val qr = repo().accessToken(); mutable.update { it.copy(qr = qr) } }
    fun order(items: List<OrderItem>, studentId: String? = null) = action {
        val order = repo().createOrder(items, studentId)
        mutable.update { it.copy(order = order, message = "Orden creada. Revisa el importe antes de autorizar") }
    }
    fun approve(orderId: String) = action {
        val qr = repo().approve(orderId.trim()); mutable.update { it.copy(qr = qr) }
    }
    fun pay(value: String, done: () -> Unit = {}) = action {
        val attempt = paymentAttempt?.takeIf { it.first == value } ?: (value to UUID.randomUUID().toString()).also { paymentAttempt = it }
        val result = repo().pay(value, attempt.second)
        paymentAttempt = null
        val fromCart = result.movement.orderId == mutable.value.order?.id
        mutable.update { it.copy(qr = null, order = null, cart = if (fromCart) emptyMap() else it.cart, review = null, terminalCode = "", message = "Compra aprobada",
            user = if(it.user?.role == Role.ALUMNO) it.user.copy(balanceCents = result.balanceCents) else it.user) }
        done()
        try {
            val receipt = repo().receipt(result.movement.id)
            mutable.update { it.copy(receipt = receipt) }
            refreshData()
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            mutable.update { it.copy(message = "Compra aprobada. Consulta el comprobante en el historial al recuperar la conexión.") }
        }
    }
    fun redeemAccess(value: String) = action {
        repo().redeemAccess(value.trim()); mutable.update { it.copy(review = null, terminalCode = "", message = "Acceso por QR aprobado") }
    }
    fun saveStudent(existing: UserProfile?, request: StudentRequest, done: () -> Unit) = action {
        if (existing == null) repo().createStudent(request) else repo().editStudent(existing.id, request)
        refreshData(); done(); mutable.update { it.copy(message = "Alumno guardado") }
    }
    fun status(user: UserProfile) = action {
        repo().status(user.id, if (user.status == StudentStatus.ACTIVO) StudentStatus.INACTIVO else StudentStatus.ACTIVO)
        refreshData(); mutable.update { it.copy(message = "Estatus actualizado") }
    }
    fun delete(user: UserProfile, done: () -> Unit) = action {
        repo().delete(user.id); refreshData(); done(); mutable.update { it.copy(message = "Alumno dado de baja; historial conservado") }
    }
    fun setTerminalCode(value: String) { mutable.update { it.copy(terminalCode = value, review = null) } }
    fun inspect(value: String) = action {
        val code = value.trim()
        mutable.update { it.copy(terminalCode = code, review = null) }
        val review = repo().inspect(code)
        mutable.update { it.copy(review = review) }
    }
    fun receipt(id: String) = action { val receipt = repo().receipt(id); mutable.update { it.copy(receipt = receipt) } }
    fun dismissReceipt() { mutable.update { it.copy(receipt = null) } }
    fun studentDetail(user: UserProfile) = action {
        val history = repo().studentMovements(user.id)
        val audit = repo().audit(user.id)
        mutable.update { it.copy(detailStudent = user, detailMovements = history, detailAudit = audit) }
    }
    fun dismissStudentDetail() { mutable.update { it.copy(detailStudent = null, detailMovements = emptyList(), detailAudit = emptyList()) } }
    fun resetPassword(user: UserProfile, temporary: String, done: () -> Unit) = action {
        repo().resetPassword(user.id, temporary); refreshData(); done()
        mutable.update { it.copy(message = "Contraseña temporal asignada. Las sesiones y accesos biométricos anteriores quedaron revocados.") }
    }
    fun saveProduct(product: Product?, request: ProductRequest, done: () -> Unit) = action {
        repo().saveProduct(product?.id, request); refreshData(); done()
        mutable.update { it.copy(message = "Producto guardado") }
    }
    fun productAvailability(product: Product) = action {
        repo().saveProduct(product.id, ProductRequest(product.name, product.description, product.priceCents, !product.available))
        refreshData()
    }
    // Administrador: terminales y cobros de caja.
    fun createTerminal(request: TerminalRequest, done: () -> Unit) = action {
        repo().createTerminal(request); refreshData(); done()
        mutable.update { it.copy(message = "Terminal creada. Graba su sticker") }
    }
    fun openSticker(terminal: Terminal) { mutable.update { it.copy(stickerTerminal = terminal) } }
    fun closeSticker() { mutable.update { it.copy(stickerTerminal = null) } }
    /** Se llama después de escribir el sticker: el servidor registra el mismo código. */
    fun linkSticker(terminal: Terminal, code: String) = action {
        val updated = repo().linkSticker(terminal.id, code); refreshData()
        mutable.update { it.copy(stickerTerminal = null, message = "Sticker listo para ${updated.name}") }
    }
    fun terminalActive(terminal: Terminal) = action {
        repo().terminalActive(terminal.id, !terminal.active); refreshData()
    }
    fun openCharge(terminal: Terminal) = action {
        val latest = repo().latestCharge(terminal.id).charge
        mutable.update { it.copy(chargeTerminal = terminal, terminalCharge = latest?.takeIf { charge -> charge.status == ChargeStatus.PENDIENTE }) }
    }
    fun closeCharge() { mutable.update { it.copy(chargeTerminal = null, terminalCharge = null) } }
    fun createCharge(terminal: Terminal, items: List<OrderItem>) = action {
        val charge = repo().createCharge(terminal.id, items)
        mutable.update { it.copy(terminalCharge = charge) }
    }
    fun cancelCharge(terminal: Terminal) = action {
        repo().cancelCharge(terminal.id)
        mutable.update { it.copy(terminalCharge = null, message = "Cobro cancelado") }
    }
    /** Consulta silenciosa para que la caja vea cuándo pagó el alumno. */
    suspend fun pollCharge(terminalId: String) {
        val current = repository ?: return
        try {
            val latest = current.latestCharge(terminalId).charge ?: return
            mutable.update { if (it.chargeTerminal?.id == terminalId && it.terminalCharge?.id == latest.id) it.copy(terminalCharge = latest) else it }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
        }
    }

    // Alumno: acercar el celular a un sticker.
    fun tap(code: String) = action {
        mutable.update { it.copy(tap = null, tapDenied = null, tapError = null) }
        try {
            val result = repo().tap(code)
            mutable.update { it.copy(tap = result, tapCode = code) }
            if (result.access != null) refreshData()
        } catch (error: WalletException) {
            if (error.statusCode == 401) throw error
            mutable.update { it.copy(tapDenied = error.message) }
            refreshData()
        }
    }
    fun closeTap() { mutable.update { it.copy(tap = null, tapCode = "", tapDenied = null, tapError = null) } }
    fun payCharge(charge: Charge, code: String) = action {
        tapPayment(charge.id, fromCart = false) { repo().payCharge(charge.id, code, it) }
    }
    fun payCart(request: CartPaymentRequest) = action {
        tapPayment(request.toString(), fromCart = true) { repo().payCart(request, it) }
    }
    /** Reintentar la misma compra usa la misma clave: no se descuenta dos veces. */
    private suspend fun tapPayment(purchase: String, fromCart: Boolean, send: suspend (String) -> TransactionResult) {
        val attempt = chargeAttempt?.takeIf { it.first == purchase } ?: (purchase to UUID.randomUUID().toString()).also { chargeAttempt = it }
        mutable.update { it.copy(tapError = null) }
        val result = try { send(attempt.second) }
            catch (error: WalletException) {
                if (error.statusCode == 401) throw error
                mutable.update { it.copy(tapError = error.message) }
                // El catálogo pudo cambiar: se muestra el total actualizado.
                val products = repo().catalog()
                mutable.update { it.copy(products = products) }
                return
            } catch (error: java.io.IOException) {
                mutable.update { it.copy(tapError = "Sin conexión. Vuelve a confirmar; no se cobrará dos veces.") }; return
            }
        chargeAttempt = null
        mutable.update { it.copy(tap = null, tapCode = "", message = "Compra aprobada",
            cart = if (fromCart) emptyMap() else it.cart, order = if (fromCart) null else it.order,
            user = it.user?.copy(balanceCents = result.balanceCents)) }
        try {
            val receipt = repo().receipt(result.movement.id)
            mutable.update { it.copy(receipt = receipt) }
            refreshData()
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            mutable.update { it.copy(message = "Compra aprobada. Consulta el comprobante en el historial al recuperar la conexión.") }
        }
    }
    fun archiveProduct(product: Product, done: () -> Unit) = action {
        repo().archiveProduct(product.id); refreshData(); done(); mutable.update { it.copy(message = "Producto retirado del catálogo; comprobantes conservados") }
    }
}
