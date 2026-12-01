package mx.edu.utez.wallet.server

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mx.edu.utez.wallet.core.*
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.ConfigurableApplicationContext
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.sql.DriverManager
import java.util.Base64
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.test.*

/**
 * Pruebas reales: arrancan Spring Boot contra PostgreSQL (docker compose up -d).
 * Cada prueba usa un esquema temporal y lo borra al terminar; no toca los datos de la demo.
 */
class ApiTest {
    private val url = System.getenv("WALLET_DB_URL") ?: "jdbc:postgresql://127.0.0.1:5440/wallet"
    private val user = System.getenv("WALLET_DB_USER") ?: "wallet"
    private val password = System.getenv("WALLET_DB_PASSWORD") ?: "wallet_dev"
    private val schema = "test_" + UUID.randomUUID().toString().replace("-", "")
    private val client = HttpClient.newHttpClient()
    private var context: ConfigurableApplicationContext? = null

    private fun sql(statement: String) =
        DriverManager.getConnection(url, user, password).use { c -> c.createStatement().use { it.execute(statement) } }

    private fun start(): ConfigurableApplicationContext {
        val separator = if ('?' in url) "&" else "?"
        return SpringApplicationBuilder(WalletApplication::class.java).run(
            "--server.port=0", "--spring.datasource.url=$url${separator}currentSchema=$schema",
            "--spring.datasource.username=$user", "--spring.datasource.password=$password",
        ).also { context = it }
    }

    @BeforeTest fun createSchema() { sql("CREATE SCHEMA $schema") }
    @AfterTest fun dropSchema() { context?.close(); sql("DROP SCHEMA $schema CASCADE") }

    private fun call(method: String, path: String, token: String? = null, body: String? = null, key: String? = null): HttpResponse<String> {
        val port = requireNotNull(context).environment.getProperty("local.server.port")
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path"))
            .method(method, body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody())
        token?.let { request.header("Authorization", "Bearer $it") }
        key?.let { request.header("Idempotency-Key", it) }
        if (body != null) request.header("Content-Type", "application/json")
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    private inline fun <reified T> HttpResponse<String>.read(): T = Json.decodeFromString<T>(body())
    private fun login(username: String, secret: String) =
        call("POST", "/api/v1/auth/login", body = Json.encodeToString(LoginRequest(username, secret))).read<SessionResponse>()
    private fun student() = login(DemoAccounts.STUDENT, DemoAccounts.STUDENT_PASSWORD)
    private fun admin() = login(DemoAccounts.ADMIN, DemoAccounts.ADMIN_PASSWORD)

    @Test fun `HTTP requires authentication and reports errors as JSON`() {
        start()
        assertEquals(200, call("GET", "/health").statusCode())
        assertEquals(401, call("GET", "/api/v1/me").statusCode())
        assertEquals(403, call("GET", "/api/v1/admin/students", student().token).statusCode())
        val malformed = call("POST", "/api/v1/auth/login", body = "{")
        assertEquals(400, malformed.statusCode())
        assertEquals("INVALID_JSON", malformed.read<ApiError>().code)
        assertEquals(404, call("GET", "/api/v1/no-existe").statusCode())
        val missingKey = call("POST", "/api/v1/wallet/topups", student().token, Json.encodeToString(TopupRequest(5000)))
        assertEquals(422, missingKey.statusCode())
        assertEquals("IDEMPOTENCY_REQUIRED", missingKey.read<ApiError>().code)
    }

    @Test fun `purchase retry returns the same receipt and rejects a reused QR`() {
        start()
        val token = student().token
        val created = call("POST", "/api/v1/orders", token, Json.encodeToString(OrderRequest(listOf(OrderItem("cafe", 1)))))
        assertEquals(201, created.statusCode())
        val qr = call("POST", "/api/v1/orders/${created.read<Order>().id}/approve", token).read<TokenResponse>()
        val body = Json.encodeToString(RedeemRequest(qr.token))
        val first = call("POST", "/api/v1/payments", token, body, "http-pay")
        assertEquals(200, first.statusCode())
        assertEquals(first.body(), call("POST", "/api/v1/payments", token, body, "http-pay").body())
        assertEquals(409, call("POST", "/api/v1/payments", token, body, "http-other-pay").statusCode())
    }

    private fun sticker(admin: String, terminal: String): String {
        val body = Json.encodeToString(StickerRequest(StickerCodes.generate()))
        assertTrue(call("PUT", "/api/v1/admin/terminals/$terminal/sticker", admin, body).read<Terminal>().hasSticker)
        return body
    }

    @Test fun `student tapping the entrance sticker gets access only while active`() {
        start()
        val student = student(); val admin = admin().token
        val unknown = Json.encodeToString(StickerRequest(StickerCodes.generate()))
        assertEquals("STICKER_UNKNOWN", call("POST", "/api/v1/terminals/tap", student.token, unknown).read<ApiError>().code)
        assertEquals(403, call("PUT", "/api/v1/admin/terminals/entrada-principal/sticker", student.token, unknown).statusCode())
        val entrance = sticker(admin, "entrada-principal")
        assertEquals("STICKER_IN_USE", call("PUT", "/api/v1/admin/terminals/caja-cafeteria/sticker", admin, entrance).read<ApiError>().code)
        fun tap() = call("POST", "/api/v1/terminals/tap", student.token, entrance)
        assertEquals("NFC", tap().read<TapResult>().access?.method)
        val status = "/api/v1/admin/students/${student.user.id}/status"
        call("PATCH", status, admin, Json.encodeToString(StatusRequest(StudentStatus.INACTIVO)))
        assertEquals("STUDENT_INACTIVE", tap().read<ApiError>().code)
        call("PATCH", status, admin, Json.encodeToString(StatusRequest(StudentStatus.ACTIVO)))
        call("PATCH", "/api/v1/admin/terminals/entrada-principal", admin, Json.encodeToString(TerminalActiveRequest(false)))
        assertEquals("TERMINAL_INACTIVE", tap().read<ApiError>().code)
    }

    @Test fun `cafeteria charge is paid once by the student who taps the register`() {
        start()
        val token = student().token; val admin = admin().token
        val register = sticker(admin, "caja-cafeteria")
        val entrance = sticker(admin, "entrada-principal")
        fun tap() = call("POST", "/api/v1/terminals/tap", token, register).read<TapResult>()
        assertNull(tap().charge)
        val items = Json.encodeToString(ChargeRequest(listOf(OrderItem("cafe", 2))))
        assertEquals(403, call("POST", "/api/v1/admin/terminals/caja-cafeteria/charge", token, items).statusCode())
        val created = call("POST", "/api/v1/admin/terminals/caja-cafeteria/charge", admin, items)
        assertEquals(201, created.statusCode())
        val charge = requireNotNull(tap().charge)
        assertEquals(5000, charge.amountCents)
        val path = "/api/v1/terminals/charges/${charge.id}/pay"
        assertEquals(404, call("POST", path, token, entrance, "wrong-register").statusCode())
        val first = call("POST", path, token, register, "nfc-pay")
        assertEquals(13500, first.read<TransactionResult>().balanceCents)
        assertEquals(first.body(), call("POST", path, token, register, "nfc-pay").body())
        assertEquals("CHARGE_UNAVAILABLE", call("POST", path, token, register, "again").read<ApiError>().code)
        val paid = call("GET", "/api/v1/admin/terminals/caja-cafeteria/charge", admin).read<ChargeResponse>().charge
        assertEquals(ChargeStatus.PAGADO, paid?.status)
        val receipt = call("GET", "/api/v1/receipts/${paid?.movementId}", token).read<PurchaseReceipt>()
        assertEquals(2, receipt.lines.single().quantity)
        assertEquals(13500, student().user.balanceCents)
    }

    @Test fun `web panel is served and only administrators see recent activity`() {
        start()
        val page = call("GET", "/")
        assertEquals(200, page.statusCode())
        assertTrue("panel.js" in page.body())
        assertEquals(200, call("GET", "/panel.js").statusCode())
        val token = student().token
        assertEquals(403, call("GET", "/api/v1/admin/movements", token).statusCode())
        call("POST", "/api/v1/wallet/topups", token, Json.encodeToString(TopupRequest(5000)), "panel")
        val latest = call("GET", "/api/v1/admin/movements", admin().token).read<List<ActivityEntry>>().first()
        assertEquals(DemoAccounts.STUDENT, latest.username)
        assertEquals(MovementKind.RECARGA, latest.movement.kind)
    }

    @Test fun `panel reads a student QR from a camera picture`() {
        start()
        val token = student().token; val admin = admin().token
        val qr = call("POST", "/api/v1/tokens/access", token).read<TokenResponse>()
        fun picture(text: String?): String {
            val size = 480
            val image = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
            val matrix = text?.let { QRCodeWriter().encode(it, BarcodeFormat.QR_CODE, size, size) }
            for (x in 0 until size) for (y in 0 until size) image.setRGB(x, y, if (matrix?.get(x, y) == true) 0 else 0xFFFFFF)
            val bytes = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
            return Json.encodeToString(QrImageRequest(Base64.getEncoder().encodeToString(bytes)))
        }
        val path = "/api/v1/admin/qr/decode"
        assertEquals(403, call("POST", path, token, picture(qr.token)).statusCode())
        assertEquals(qr.token, call("POST", path, admin, picture(qr.token)).read<QrContent>().code)
        assertNull(call("POST", path, admin, picture(null)).read<QrContent>().code)
        val broken = call("POST", path, admin, Json.encodeToString(QrImageRequest("bm8gZXMgdW5hIGltYWdlbg==")))
        assertEquals("INVALID_IMAGE", broken.read<ApiError>().code)
    }

    @Test fun `fixed terminal QR works beside the sticker and pays the student cart once`() {
        start()
        val token = student().token; val admin = admin().token
        val entrance = sticker(admin, "entrada-principal")
        fun qr(terminal: String) = call("GET", "/api/v1/admin/terminals/$terminal/qr", admin).read<TerminalQr>()
        assertEquals(403, call("GET", "/api/v1/admin/terminals/caja-cafeteria/qr", token).statusCode())
        val door = qr("entrada-principal")
        assertEquals(door.code, qr("entrada-principal").code)
        val picture = ImageIO.read(Base64.getDecoder().decode(door.imageBase64).inputStream())
        assertTrue(picture.width >= 400)
        assertEquals(door.code, QrDecoder.decode(door.imageBase64))
        fun tap(body: String) = call("POST", "/api/v1/terminals/tap", token, body).read<TapResult>()
        assertEquals("QR_FIJO", tap(Json.encodeToString(StickerRequest(door.code))).access?.method)
        assertEquals("NFC", tap(entrance).access?.method)
        val register = qr("caja-cafeteria").code
        val items = listOf(OrderItem("cafe", 1), OrderItem("agua", 2))
        fun pay(code: String, total: Long, key: String) = call("POST", "/api/v1/terminals/pay-cart", token,
            Json.encodeToString(CartPaymentRequest(code, items, total)), key)
        assertEquals("NOT_A_REGISTER", pay(door.code, 5500, "door").read<ApiError>().code)
        assertEquals("PRICE_CHANGED", pay(register, 100, "price").read<ApiError>().code)
        val first = pay(register, 5500, "cart")
        assertEquals("QR_CAJA", first.read<TransactionResult>().movement.method)
        assertEquals(first.body(), pay(register, 5500, "cart").body())
        assertEquals(13000, student().user.balanceCents)
        val receipt = call("GET", "/api/v1/receipts/${first.read<TransactionResult>().movement.id}", token).read<PurchaseReceipt>()
        assertEquals(2, receipt.lines.size)
    }

    @Test fun `database keeps the full state across restarts and refuses a second server`() {
        val first = start()
        val token = student().token; val admin = admin().token
        call("POST", "/api/v1/wallet/topups", token, Json.encodeToString(TopupRequest(5000)), "persist")
        val order = call("POST", "/api/v1/orders", token, Json.encodeToString(OrderRequest(listOf(OrderItem("cafe", 2))))).read<Order>()
        val qr = call("POST", "/api/v1/orders/${order.id}/approve", token).read<TokenResponse>()
        call("POST", "/api/v1/payments", token, Json.encodeToString(RedeemRequest(qr.token)), "pay")
        call("POST", "/api/v1/auth/biometric", token)
        sticker(admin, "caja-cafeteria")
        call("POST", "/api/v1/admin/terminals/caja-cafeteria/charge", admin, Json.encodeToString(ChargeRequest(listOf(OrderItem("agua", 1)))))
        call("POST", "/api/v1/admin/products", admin, Json.encodeToString(ProductRequest("Té", "Caliente", 2000)))
        val before = first.getBean(PostgresStateStore::class.java).load()
        assertFails { start() }
        context = first
        first.close()
        val second = start()
        assertEquals(before, second.getBean(PostgresStateStore::class.java).load())
        assertEquals(18500L + 5000 - 5000, student().user.balanceCents)
        val retry = call("POST", "/api/v1/wallet/topups", student().token, Json.encodeToString(TopupRequest(5000)), "persist")
        assertEquals(23500, retry.read<TransactionResult>().balanceCents)
        assertEquals(18500, student().user.balanceCents)
    }
}
