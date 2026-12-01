package mx.edu.utez.wallet.server

import mx.edu.utez.wallet.core.*
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.transaction.support.TransactionTemplate
import java.sql.Connection
import javax.sql.DataSource

/**
 * Guarda el estado del motor en tablas de PostgreSQL. Cada operación se escribe en una sola
 * transacción: o se guardan saldo, movimiento y comprobante, o no se guarda nada.
 * Solo escribe las filas que cambiaron respecto a la última versión guardada.
 */
class PostgresStateStore(
    private val jdbc: JdbcTemplate,
    private val transaction: TransactionTemplate,
    dataSource: DataSource,
) : StateStore, AutoCloseable {
    private var saved: WalletState? = null
    private val lockConnection: Connection = dataSource.connection

    init {
        // Las sesiones y el estado viven en memoria: dos servidores sobre la misma base se pisarían.
        val locked = lockConnection.createStatement().use { statement ->
            statement.executeQuery("SELECT pg_try_advisory_lock(hashtext(current_schema()))").use { it.next() && it.getBoolean(1) }
        }
        if (!locked) {
            lockConnection.close()
            error("Otro servidor ya usa esta base de datos")
        }
    }

    override fun close() {
        lockConnection.createStatement().use { it.execute("SELECT pg_advisory_unlock_all()") }
        lockConnection.close()
    }

    override fun load(): WalletState? {
        if (jdbc.queryForObject("SELECT count(*) FROM wallet_meta", Int::class.java) == 0) return null
        val accounts = rows("SELECT * FROM accounts ORDER BY seq") { r, _ ->
            StoredAccount(
                UserProfile(r.getString("id"), r.getString("username"), r.getString("name"), Role.valueOf(r.getString("role")),
                    r.getString("career"), r.getString("email"), StudentStatus.valueOf(r.getString("status")),
                    r.getLong("balance_cents"), r.getBoolean("must_change_password"), r.getString("photo_base64")),
                r.getString("password_hash"), r.getBoolean("deleted"))
        }
        val products = rows("SELECT * FROM products ORDER BY seq") { r, _ ->
            Product(r.getString("id"), r.getString("name"), r.getString("description"), r.getLong("price_cents"),
                r.getBoolean("available"), r.getBoolean("archived"))
        }
        val movements = rows("SELECT * FROM movements ORDER BY seq") { r, _ ->
            Movement(r.getString("id"), r.getString("student_id"), MovementKind.valueOf(r.getString("kind")), r.getString("title"),
                r.getLong("amount_cents"), r.getLong("balance_after_cents"), r.getLong("created_at"), r.getString("method"), r.getString("order_id"))
        }
        val lines = rows("SELECT * FROM order_lines ORDER BY order_id, position") { r, _ ->
            r.getString("order_id") to OrderLine(r.getString("product_id"), r.getString("name"), r.getInt("quantity"), r.getLong("unit_price_cents"))
        }.groupBy({ it.first }, { it.second })
        val orders = rows("SELECT * FROM orders ORDER BY seq") { r, _ ->
            val own = lines[r.getString("id")].orEmpty()
            Order(r.getString("id"), r.getString("student_id"), own.map { OrderItem(it.productId, it.quantity) },
                r.getLong("amount_cents"), r.getLong("created_at"), r.getBoolean("paid"), own)
        }
        val tokens = rows("SELECT * FROM qr_tokens ORDER BY seq") { r, _ ->
            StoredToken(TokenClaims(r.getString("id"), r.getString("purpose"), r.getString("student_id"), r.getString("order_id"),
                r.getLong("expires_at")), r.getBoolean("consumed"))
        }
        val movementById = movements.associateBy { it.id }
        val receipts = rows("SELECT * FROM receipts ORDER BY seq") { r, _ ->
            Receipt(r.getString("operation_key"), r.getString("fingerprint"),
                TransactionResult(movementById.getValue(r.getString("movement_id")), r.getLong("balance_cents")))
        }
        val audit = rows("SELECT * FROM audit_log ORDER BY seq") { r, _ ->
            AuditEntry(r.getString("id"), r.getString("actor_id"), r.getString("actor_name"), r.getString("target_id"),
                r.getString("target_type"), r.getString("action"), r.getString("details"), r.getLong("created_at"))
        }
        val grants = rows("SELECT * FROM biometric_grants ORDER BY seq") { r, _ ->
            StoredBiometricGrant(r.getString("id"), r.getString("user_id"), r.getString("token_hash"), r.getLong("expires_at"))
        }
        val terminals = rows("SELECT * FROM terminals ORDER BY seq") { r, _ ->
            StoredTerminal(r.getString("id"), r.getString("name"), TerminalKind.valueOf(r.getString("kind")),
                r.getBoolean("active"), r.getString("code_hash"), r.getString("qr_code"))
        }
        val chargeLines = rows("SELECT * FROM charge_lines ORDER BY charge_id, position") { r, _ ->
            r.getString("charge_id") to OrderLine(r.getString("product_id"), r.getString("name"), r.getInt("quantity"), r.getLong("unit_price_cents"))
        }.groupBy({ it.first }, { it.second })
        val charges = rows("SELECT * FROM charges ORDER BY seq") { r, _ ->
            Charge(r.getString("id"), r.getString("terminal_id"), chargeLines[r.getString("id")].orEmpty(), r.getLong("amount_cents"),
                r.getLong("created_at"), ChargeStatus.valueOf(r.getString("status")), r.getString("student_name"), r.getString("movement_id"))
        }
        return WalletState(accounts, movements, orders, tokens, receipts, products, audit, grants, terminals, charges).also { saved = it }
    }

    override fun save(state: WalletState) {
        val old = saved
        transaction.executeWithoutResult {
            jdbc.update("INSERT INTO wallet_meta (id) VALUES (1) ON CONFLICT DO NOTHING")
            // El orden respeta las llaves foráneas.
            changed(old?.accounts, state.accounts) { it.profile.id }.forEach(::upsert)
            changed(old?.products, state.products) { it.id }.forEach(::upsert)
            changed(old?.movements, state.movements) { it.id }.forEach(::upsert)
            changed(old?.orders, state.orders) { it.id }.forEach(::upsert)
            removed(old?.tokens, state.tokens) { it.claims.id }.forEach { jdbc.update("DELETE FROM qr_tokens WHERE id = ?", it) }
            changed(old?.tokens, state.tokens) { it.claims.id }.forEach(::upsert)
            changed(old?.receipts, state.receipts) { it.key }.forEach(::upsert)
            changed(old?.audit, state.audit) { it.id }.forEach(::upsert)
            removed(old?.biometricGrants, state.biometricGrants) { it.id }.forEach { jdbc.update("DELETE FROM biometric_grants WHERE id = ?", it) }
            changed(old?.biometricGrants, state.biometricGrants) { it.id }.forEach(::upsert)
            changed(old?.terminals, state.terminals) { it.id }.forEach(::upsert)
            changed(old?.charges, state.charges) { it.id }.forEach(::upsert)
        }
        saved = state
    }

    private fun <T : Any> rows(sql: String, mapper: RowMapper<T>): List<T> = jdbc.query(sql, mapper)

    private fun <T> changed(old: List<T>?, new: List<T>, key: (T) -> String): List<T> {
        val previous = old.orEmpty().associateBy(key)
        return new.filter { previous[key(it)] != it }
    }

    private fun <T> removed(old: List<T>?, new: List<T>, key: (T) -> String): Set<String> =
        old.orEmpty().map(key).toSet() - new.map(key).toSet()

    /** INSERT que actualiza la fila si la llave ya existe. */
    private fun write(table: String, key: String, vararg values: Pair<String, Any?>) {
        val columns = values.joinToString { it.first }
        val marks = values.joinToString { "?" }
        val updates = values.filter { it.first != key }.joinToString { "${it.first} = EXCLUDED.${it.first}" }
        jdbc.update("INSERT INTO $table ($columns) VALUES ($marks) ON CONFLICT ($key) DO UPDATE SET $updates",
            *values.map { it.second }.toTypedArray())
    }

    private fun upsert(a: StoredAccount) = with(a.profile) {
        write("accounts", "id", "id" to id, "username" to username, "name" to name, "role" to role.name, "career" to career,
            "email" to email, "status" to status.name, "balance_cents" to balanceCents, "must_change_password" to mustChangePassword,
            "photo_base64" to photoBase64, "password_hash" to a.passwordHash, "deleted" to a.deleted)
    }

    private fun upsert(p: Product) = write("products", "id", "id" to p.id, "name" to p.name, "description" to p.description,
        "price_cents" to p.priceCents, "available" to p.available, "archived" to p.archived)

    private fun upsert(m: Movement) = write("movements", "id", "id" to m.id, "student_id" to m.studentId, "kind" to m.kind.name,
        "title" to m.title, "amount_cents" to m.amountCents, "balance_after_cents" to m.balanceAfterCents,
        "created_at" to m.timestamp, "method" to m.method, "order_id" to m.orderId)

    private fun upsert(o: Order) {
        write("orders", "id", "id" to o.id, "student_id" to o.studentId, "amount_cents" to o.amountCents,
            "created_at" to o.createdAt, "paid" to o.paid)
        // Las líneas guardan el precio acordado y no cambian después de crear el pedido.
        o.lines.forEachIndexed { position, line ->
            jdbc.update("INSERT INTO order_lines (order_id, position, product_id, name, quantity, unit_price_cents) " +
                "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                o.id, position, line.productId, line.name, line.quantity, line.unitPriceCents)
        }
    }

    private fun upsert(t: StoredToken) = with(t.claims) {
        write("qr_tokens", "id", "id" to id, "purpose" to purpose, "student_id" to studentId, "order_id" to orderId,
            "expires_at" to expiresAt, "consumed" to t.consumed)
    }

    private fun upsert(r: Receipt) = write("receipts", "operation_key", "operation_key" to r.key, "fingerprint" to r.fingerprint,
        "movement_id" to r.result.movement.id, "balance_cents" to r.result.balanceCents)

    private fun upsert(a: AuditEntry) = write("audit_log", "id", "id" to a.id, "actor_id" to a.actorId, "actor_name" to a.actorName,
        "target_id" to a.targetId, "target_type" to a.targetType, "action" to a.action, "details" to a.details, "created_at" to a.timestamp)

    private fun upsert(g: StoredBiometricGrant) = write("biometric_grants", "id", "id" to g.id, "user_id" to g.userId,
        "token_hash" to g.tokenHash, "expires_at" to g.expiresAt)

    private fun upsert(t: StoredTerminal) = write("terminals", "id", "id" to t.id, "name" to t.name, "kind" to t.kind.name,
        "active" to t.active, "code_hash" to t.codeHash, "qr_code" to t.qrCode)

    private fun upsert(c: Charge) {
        write("charges", "id", "id" to c.id, "terminal_id" to c.terminalId, "amount_cents" to c.amountCents,
            "created_at" to c.createdAt, "status" to c.status.name, "student_name" to c.studentName, "movement_id" to c.movementId)
        c.lines.forEachIndexed { position, line ->
            jdbc.update("INSERT INTO charge_lines (charge_id, position, product_id, name, quantity, unit_price_cents) " +
                "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                c.id, position, line.productId, line.name, line.quantity, line.unitPriceCents)
        }
    }
}
