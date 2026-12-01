package mx.edu.utez.wallet.server

import kotlinx.serialization.Serializable
import mx.edu.utez.wallet.core.*
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*

@Serializable data class Health(val status: String = "ok", val mode: String = "school-prototype", val storage: String = "postgresql")

/** Extrae el token de "Authorization: Bearer <token>". */
private fun bearer(header: String?): String {
    if (header == null || !header.startsWith("Bearer ", ignoreCase = true) || header.length <= 7)
        throw WalletException(401, "UNAUTHORIZED", "Inicia sesión para continuar")
    return header.substring(7)
}

// Los controladores solo traducen HTTP; permisos y reglas de negocio están en WalletEngine.

@RestController
class HealthController {
    @GetMapping("/health") fun health() = Health()
}

@RestController @RequestMapping("/api/v1/auth")
class AuthController(private val engine: WalletEngine) {
    @PostMapping("/login") fun login(@RequestBody body: LoginRequest) = engine.login(body)

    @PostMapping("/logout") @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?) = engine.logout(bearer(auth))

    @PostMapping("/password")
    fun password(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @RequestBody body: PasswordRequest) =
        engine.changePassword(bearer(auth), body)

    @PostMapping("/biometric") @ResponseStatus(HttpStatus.CREATED)
    fun createGrant(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?) = engine.createBiometricGrant(bearer(auth))

    @PostMapping("/biometric/login") fun biometricLogin(@RequestBody body: RedeemRequest) = engine.biometricLogin(body)

    @DeleteMapping("/biometric/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    fun revokeGrant(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String) =
        engine.revokeBiometricGrant(bearer(auth), id)
}

@RestController @RequestMapping("/api/v1")
class StudentController(private val engine: WalletEngine) {
    @GetMapping("/me")
    fun me(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?) = engine.me(bearer(auth))

    @PutMapping("/me/photo")
    fun photo(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @RequestBody body: PhotoRequest) =
        engine.updatePhoto(bearer(auth), body)

    @GetMapping("/me/movements")
    fun movements(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?) = engine.movements(bearer(auth))

    @GetMapping("/catalog")
    fun catalog(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?): List<Product> {
        engine.me(bearer(auth))
        return engine.catalog
    }

    @PostMapping("/wallet/topups")
    fun topup(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?,
        @RequestHeader("Idempotency-Key", required = false) key: String?, @RequestBody body: TopupRequest) =
        engine.topup(bearer(auth), body, key.orEmpty())

    @PostMapping("/orders") @ResponseStatus(HttpStatus.CREATED)
    fun order(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @RequestBody body: OrderRequest) =
        engine.createOrder(bearer(auth), body)

    @PostMapping("/orders/{id}/approve")
    fun approve(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String) =
        engine.approveOrder(bearer(auth), id)

    @PostMapping("/payments")
    fun pay(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?,
        @RequestHeader("Idempotency-Key", required = false) key: String?, @RequestBody body: RedeemRequest) =
        engine.pay(bearer(auth), body, key.orEmpty())

    @GetMapping("/receipts/{id}")
    fun receipt(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String) =
        engine.purchaseReceipt(bearer(auth), id)
}

/** Accesos al campus: simulación y QR temporal. */
@RestController @RequestMapping("/api/v1")
class AccessController(private val engine: WalletEngine) {
    @PostMapping("/access/simulate")
    fun simulate(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?) = engine.simulateAccess(bearer(auth))

    @PostMapping("/tokens/access")
    fun accessToken(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?) = engine.accessToken(bearer(auth))

    @PostMapping("/tokens/inspect")
    fun inspect(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @RequestBody body: RedeemRequest) =
        engine.inspectToken(bearer(auth), body)

    @PostMapping("/tokens/access/redeem")
    fun redeem(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @RequestBody body: RedeemRequest) =
        engine.redeemAccess(bearer(auth), body)
}

/** Lo que hace el celular del alumno al acercarse a un sticker NFC. */
@RestController @RequestMapping("/api/v1/terminals")
class TapController(private val engine: WalletEngine) {
    @PostMapping("/tap")
    fun tap(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @RequestBody body: StickerRequest) =
        engine.tap(bearer(auth), body)

    @PostMapping("/pay-cart")
    fun payCart(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?,
        @RequestHeader("Idempotency-Key", required = false) key: String?, @RequestBody body: CartPaymentRequest) =
        engine.payCart(bearer(auth), body, key.orEmpty())

    @PostMapping("/charges/{id}/pay")
    fun pay(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String,
        @RequestHeader("Idempotency-Key", required = false) key: String?, @RequestBody body: StickerRequest) =
        engine.payCharge(bearer(auth), id, body, key.orEmpty())
}

/** Administración de torniquetes y cajas. */
@RestController @RequestMapping("/api/v1/admin/terminals")
class TerminalController(private val engine: WalletEngine) {
    @GetMapping
    fun list(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?) = engine.terminals(bearer(auth))

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    fun create(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @RequestBody body: TerminalRequest) =
        engine.createTerminal(bearer(auth), body)

    @PutMapping("/{id}/sticker")
    fun sticker(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String,
        @RequestBody body: StickerRequest) = engine.linkSticker(bearer(auth), id, body)

    @PatchMapping("/{id}")
    fun active(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String,
        @RequestBody body: TerminalActiveRequest) = engine.setTerminalActive(bearer(auth), id, body.active)

    @GetMapping("/{id}/qr")
    fun qr(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String): TerminalQr {
        val qr = engine.terminalQr(bearer(auth), id)
        return qr.copy(imageBase64 = QrImages.png(qr.code))
    }

    @PostMapping("/{id}/charge") @ResponseStatus(HttpStatus.CREATED)
    fun createCharge(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String,
        @RequestBody body: ChargeRequest) = engine.createCharge(bearer(auth), id, body)

    @GetMapping("/{id}/charge")
    fun charge(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String) =
        engine.latestCharge(bearer(auth), id)

    @DeleteMapping("/{id}/charge") @ResponseStatus(HttpStatus.NO_CONTENT)
    fun cancelCharge(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String) =
        engine.cancelCharge(bearer(auth), id)
}

/** Lee el QR de una foto tomada por el panel; revisar y confirmar usan las rutas de /tokens y /payments. */
@RestController @RequestMapping("/api/v1/admin/qr")
class QrController(private val engine: WalletEngine) {
    @PostMapping("/decode")
    fun decode(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @RequestBody body: QrImageRequest): QrContent {
        engine.requireAdmin(bearer(auth))
        return QrContent(QrDecoder.decode(body.imageBase64))
    }
}

@RestController @RequestMapping("/api/v1/admin")
class AdminController(private val engine: WalletEngine) {
    @GetMapping("/students")
    fun students(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?,
        @RequestParam(defaultValue = "") query: String, @RequestParam(defaultValue = "") career: String,
        @RequestParam(defaultValue = "") status: String) = engine.students(bearer(auth), query, career, status)

    @PostMapping("/students") @ResponseStatus(HttpStatus.CREATED)
    fun create(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @RequestBody body: StudentRequest) =
        engine.createStudent(bearer(auth), body)

    @PutMapping("/students/{id}")
    fun edit(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String,
        @RequestBody body: StudentRequest) = engine.editStudent(bearer(auth), id, body)

    @PatchMapping("/students/{id}/status")
    fun status(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String,
        @RequestBody body: StatusRequest) = engine.setStatus(bearer(auth), id, body.status)

    @DeleteMapping("/students/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String) =
        engine.deleteStudent(bearer(auth), id)

    @PostMapping("/students/{id}/password")
    fun resetPassword(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String,
        @RequestBody body: ResetPasswordRequest) = engine.resetStudentPassword(bearer(auth), id, body)

    @GetMapping("/students/{id}/movements")
    fun movements(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String) =
        engine.studentMovements(bearer(auth), id)

    @GetMapping("/movements")
    fun activity(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?) = engine.recentActivity(bearer(auth))

    @GetMapping("/audit")
    fun audit(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?,
        @RequestParam(required = false) studentId: String?) = engine.audit(bearer(auth), studentId)

    @GetMapping("/products")
    fun products(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?) = engine.adminProducts(bearer(auth))

    @PostMapping("/products") @ResponseStatus(HttpStatus.CREATED)
    fun createProduct(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @RequestBody body: ProductRequest) =
        engine.createProduct(bearer(auth), body)

    @PutMapping("/products/{id}")
    fun editProduct(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String,
        @RequestBody body: ProductRequest) = engine.editProduct(bearer(auth), id, body)

    @DeleteMapping("/products/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    fun archiveProduct(@RequestHeader(HttpHeaders.AUTHORIZATION, required = false) auth: String?, @PathVariable id: String) =
        engine.archiveProduct(bearer(auth), id)
}
