package mx.edu.utez.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import mx.edu.utez.wallet.core.*

private fun kindName(kind: TerminalKind) = if (kind == TerminalKind.ENTRADA) "Torniquete de entrada" else "Caja de cafetería"

// ---------- Administrador ----------

@Composable fun TerminalCard(terminal: Terminal, state: WalletUiState, vm: WalletViewModel) {
    PanelCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(terminal.name, fontWeight = FontWeight.Bold)
                Text(kindName(terminal.kind), color = Muted)
            }
            Switch(terminal.active, { vm.terminalActive(terminal) }, enabled = !state.busy)
        }
        Text(if (!terminal.active) "Desactivada" else if (terminal.hasSticker) "Sticker registrado" else "Falta grabar su sticker",
            color = if (terminal.active && terminal.hasSticker) Mint else Warning)
        OutlinedButton({ vm.openSticker(terminal) }, Modifier.fillMaxWidth(), enabled = !state.busy) { Text("Grabar sticker") }
        if (terminal.kind == TerminalKind.CAFETERIA)
            Button({ vm.openCharge(terminal) }, Modifier.fillMaxWidth(), enabled = !state.busy && terminal.active) { Text("Cobrar en esta caja") }
    }
}

@Composable fun NewTerminalDialog(state: WalletUiState, vm: WalletViewModel, dismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(TerminalKind.ENTRADA) }
    AlertDialog({ if (!state.busy) dismiss() }, title = { Text("Nueva terminal") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(name, { name = it.take(60) }, "Nombre", enabled = !state.busy)
            TerminalKind.entries.forEach { option ->
                FilterChip(kind == option, { kind = option }, { Text(kindName(option)) }, enabled = !state.busy)
            }
        }
    }, confirmButton = {
        Button({ vm.createTerminal(TerminalRequest(name, kind), dismiss) }, enabled = !state.busy && name.trim().length >= 3) { Text("Crear") }
    }, dismissButton = { TextButton(dismiss, enabled = !state.busy) { Text("Cancelar") } })
}

/** La caja arma el cobro y espera a que un alumno acerque su celular. */
@Composable fun ChargeDialog(terminal: Terminal, state: WalletUiState, vm: WalletViewModel) {
    var cart by remember(terminal.id) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    val charge = state.terminalCharge
    val pending = charge?.status == ChargeStatus.PENDIENTE
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(charge?.id, pending) {
        while (pending) { delay(2000); vm.pollCharge(terminal.id); now = System.currentTimeMillis() }
    }
    val total = state.products.sumOf { it.priceCents * (cart[it.id] ?: 0) }
    AlertDialog({ if (!state.busy) vm.closeCharge() }, title = { Text(terminal.name) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (charge == null) {
                state.products.filter { it.available }.forEach { product ->
                    val quantity = cart[product.id] ?: 0
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(product.name)
                            Text(money(product.priceCents), color = Mint)
                        }
                        TextButton({ cart = cart + (product.id to quantity - 1) }, enabled = !state.busy && quantity > 0) { Text("−") }
                        Text(quantity.toString())
                        TextButton({ cart = cart + (product.id to quantity + 1) }, enabled = !state.busy && quantity < 20) { Text("+") }
                    }
                }
                Text("Total: ${money(total)}", fontWeight = FontWeight.Bold)
            } else {
                charge.lines.forEach { Text("${it.quantity}× ${it.name} · ${money(it.quantity * it.unitPriceCents)}") }
                Text("Total: ${money(charge.amountCents)}", style = MaterialTheme.typography.headlineSmall, color = Mint)
                when {
                    charge.status == ChargeStatus.PAGADO -> InfoBox("Pagado por ${charge.studentName}.")
                    charge.status == ChargeStatus.CANCELADO -> InfoBox("Cobro cancelado.", true)
                    now >= charge.createdAt + 300_000 -> InfoBox("El cobro venció. Cancélalo y prepara otro.", true)
                    else -> InfoBox("Esperando: el alumno debe acercar su celular al sticker de esta caja.")
                }
            }
        }
    }, confirmButton = {
        when {
            charge == null -> Button({ vm.createCharge(terminal, cart.filterValues { it > 0 }.map { OrderItem(it.key, it.value) }) },
                enabled = !state.busy && total > 0) { Text("Enviar cobro") }
            pending -> TextButton({ vm.cancelCharge(terminal) }, enabled = !state.busy) { Text("Cancelar cobro", color = Danger) }
            else -> Button({ vm.closeCharge() }) { Text("Listo") }
        }
    }, dismissButton = { TextButton({ vm.closeCharge() }, enabled = !state.busy) { Text("Cerrar") } })
}

// ---------- Alumno ----------

/** Pantalla completa que simula la respuesta del torniquete. */
@Composable fun AccessResultScreen(approved: Boolean, title: String, detail: String, dismiss: () -> Unit) {
    Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(if (approved) Color(0xFF047857) else Color(0xFF9F1239)).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (approved) "✓" else "✕", color = Color.White, style = MaterialTheme.typography.displayLarge)
            Text(title, color = Color.White, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(detail, color = Color.White, textAlign = TextAlign.Center)
            OutlinedButton(dismiss) { Text("Cerrar", color = Color.White) }
        }
    }
}

/** Respuesta de una caja: cobro del mostrador, carrito propio o ambos para elegir. */
@Composable fun TapDialog(result: TapResult, state: WalletUiState, vm: WalletViewModel,
    confirm: (amountCents: Long, pay: () -> Unit) -> Unit) {
    val access = result.access
    if (access != null) {
        AccessResultScreen(true, "Pase", "${result.studentName}\n${result.terminal.name}\n${date(access.timestamp)}", vm::closeTap)
        return
    }
    val charge = result.charge
    val cartLines = state.products.filter { it.available }.mapNotNull { product ->
        state.cart[product.id]?.let { OrderLine(product.id, product.name, it, product.priceCents) }
    }
    val cartTotal = cartLines.sumOf { it.unitPriceCents * it.quantity }
    // Con cobro y carrito a la vez, el alumno elige: no se cobra ninguno por suposición.
    var chosen by remember(state.tapCode) { mutableStateOf<Boolean?>(null) }
    val useCart = when {
        charge == null -> cartLines.isNotEmpty()
        cartLines.isEmpty() -> false
        else -> chosen
    }
    val lines = if (useCart == true) cartLines else charge?.lines.orEmpty()
    val total = if (useCart == true) cartTotal else charge?.amountCents ?: 0
    val ready = useCart == true || (useCart == false && charge != null)
    AlertDialog({ if (!state.busy) vm.closeTap() }, title = { Text(result.terminal.name) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (charge != null && cartLines.isNotEmpty()) {
                Text("¿Qué quieres pagar?", fontWeight = FontWeight.Bold)
                FilterChip(chosen == false, { chosen = false }, { Text("Cobro del mostrador · ${money(charge.amountCents)}") }, enabled = !state.busy)
                FilterChip(chosen == true, { chosen = true }, { Text("Mi carrito · ${money(cartTotal)}") }, enabled = !state.busy)
            }
            if (charge == null && cartLines.isEmpty())
                InfoBox("No hay nada por pagar. Arma tu carrito o pide en el mostrador y vuelve a leer la caja.")
            else if (ready) {
                lines.forEach { Text("${it.quantity}× ${it.name} · ${money(it.quantity * it.unitPriceCents)}") }
                Text("Total: ${money(total)}", style = MaterialTheme.typography.headlineSmall, color = Mint)
                Text("Tu saldo: ${money(state.user?.balanceCents ?: 0)}", color = Muted)
            }
            state.tapError?.let { InfoBox(it, true) }
        }
    }, confirmButton = {
        if (ready) Button({
            val code = state.tapCode
            if (useCart == true) {
                val request = CartPaymentRequest(code, cartLines.map { OrderItem(it.productId, it.quantity) }, cartTotal)
                confirm(cartTotal) { vm.payCart(request) }
            } else if (charge != null) confirm(charge.amountCents) { vm.payCharge(charge, code) }
        }, enabled = !state.busy) { Text("Confirmar pago") }
    }, dismissButton = { TextButton({ vm.closeTap() }, enabled = !state.busy) { Text(if (ready) "Cancelar" else "Cerrar") } })
}
