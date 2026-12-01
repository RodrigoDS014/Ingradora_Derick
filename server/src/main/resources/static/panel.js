'use strict';
// Panel de la laptop: consume la misma API que la app. El token solo vive en memoria.
// Todo dato del servidor se escribe con textContent, nunca como HTML.

const $ = id => document.getElementById(id);
const money = cents => new Intl.NumberFormat('es-MX', { style: 'currency', currency: 'MXN' }).format(cents / 100);
const time = millis => new Date(millis).toLocaleTimeString('es-MX', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
const CHARGE_LIFETIME = 5 * 60 * 1000;

let token = null;
let products = [];
let cart = {};
let charge = null;      // cobro que se está mostrando en la caja
let lastSeen = null;    // id del movimiento más reciente ya mostrado
let timer = null;

class ApiError extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

async function api(method, path, body, extra) {
  const headers = { ...extra };
  if (token) headers.Authorization = 'Bearer ' + token;
  if (body) headers['Content-Type'] = 'application/json';
  const response = await fetch('/api/v1' + path, {
    method, headers, body: body && JSON.stringify(body), signal: AbortSignal.timeout(8000),
  });
  if (response.status === 204) return null;
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new ApiError(response.status, data.message || 'El servidor no pudo procesar la operación');
  return data;
}

function element(tag, text, className) {
  const node = document.createElement(tag);
  if (text !== undefined) node.textContent = text;
  if (className) node.className = className;
  return node;
}

function row(title, detail, ...extra) {
  const item = element('li');
  const text = element('div', undefined, 'grow');
  text.append(element('span', title), element('small', detail));
  item.append(text, ...extra);
  return item;
}

function showLogin(message) {
  stopCamera(); clearReview(); $('qr-code').value = ''; $('qr-error').textContent = '';
  // Se olvidan también los datos mostrados: la siguiente sesión los vuelve a pedir.
  token = null; charge = null; cart = {}; lastSeen = null; products = [];
  $('qr-terminal').replaceChildren(); delete $('qr-terminal').dataset.signature; clearTerminalQr();
  $('activity').replaceChildren(); $('products').replaceChildren();
  clearTimeout(timer);
  $('panel').hidden = true; $('logout').hidden = true; $('login').hidden = false;
  $('login-error').textContent = message || '';
  $('connection').textContent = '';
}

// ---------- Monitor ----------

function renderActivity(entries) {
  $('activity').replaceChildren(...entries.slice(0, 12).map(({ movement, studentName, username }) =>
    row(`${studentName} · ${username}`, `${time(movement.timestamp)} · ${movement.title}`,
      element('span', movement.kind === 'ACCESO' ? 'Entrada' : money(movement.amountCents), 'amount'))));
  const newest = entries[0];
  if (!newest) return;
  // La primera carga solo recuerda el último movimiento; después se resaltan los nuevos.
  if (lastSeen !== null && lastSeen !== newest.movement.id) {
    const kind = { ACCESO: 'Pase', COMPRA: 'Pago recibido', RECARGA: 'Recarga' }[newest.movement.kind];
    const amount = newest.movement.kind === 'ACCESO' ? '' : ' · ' + money(Math.abs(newest.movement.amountCents));
    // En las compras se muestra qué preparar.
    const detail = newest.movement.kind === 'COMPRA' ? '\n' + newest.movement.title : '';
    $('latest').textContent = `${kind}${amount}\n${newest.studentName}${detail}`;
    $('latest').className = 'latest new';
  }
  lastSeen = newest.movement.id;
}

// ---------- Caja ----------

function cartTotal() {
  return products.reduce((sum, product) => sum + product.priceCents * (cart[product.id] || 0), 0);
}

function renderProducts() {
  const available = products.filter(product => product.available);
  $('products').replaceChildren(...available.map(product => {
    const quantity = cart[product.id] || 0;
    const change = delta => { cart[product.id] = quantity + delta; renderProducts(); };
    const less = element('button', '−', 'ghost');
    const more = element('button', '+', 'ghost');
    less.type = more.type = 'button';
    less.disabled = quantity === 0; more.disabled = quantity >= 20;
    less.setAttribute('aria-label', 'Quitar ' + product.name);
    more.setAttribute('aria-label', 'Agregar ' + product.name);
    less.onclick = () => change(-1); more.onclick = () => change(1);
    return row(product.name, money(product.priceCents), less, element('span', String(quantity), 'amount'), more);
  }));
  $('total').textContent = money(cartTotal());
  $('send').disabled = cartTotal() === 0 || !$('register').value;
}

function renderCharge() {
  $('builder').hidden = charge !== null;
  $('charge').hidden = charge === null;
  if (!charge) return renderProducts();
  $('charge-lines').replaceChildren(...charge.lines.map(line =>
    row(`${line.quantity}× ${line.name}`, money(line.unitPriceCents) + ' c/u',
      element('span', money(line.quantity * line.unitPriceCents), 'amount'))));
  $('charge-total').textContent = money(charge.amountCents);
  const expired = charge.status === 'PENDIENTE' && Date.now() >= charge.createdAt + CHARGE_LIFETIME;
  const status = $('charge-status');
  status.className = charge.status === 'PAGADO' ? 'status paid' : 'status';
  status.textContent = charge.status === 'PAGADO' ? `Pagado por ${charge.studentName}`
    : charge.status === 'CANCELADO' ? 'Cobro cancelado'
    : expired ? 'El cobro venció. Cancélalo y prepara otro.'
    : 'Esperando a que el alumno acerque su celular al sticker de esta caja…';
  $('cancel').hidden = charge.status !== 'PENDIENTE';
  $('next').hidden = charge.status === 'PENDIENTE';
}

function renderRegisters(terminals) {
  const registers = terminals.filter(t => t.kind === 'CAFETERIA' && t.active);
  const select = $('register');
  const signature = JSON.stringify(registers.map(t => [t.id, t.name]));
  if (select.dataset.signature === signature) return;
  const previous = select.value;
  select.dataset.signature = signature;
  select.replaceChildren(...registers.map(t => new Option(t.name, t.id)));
  if (registers.some(t => t.id === previous)) select.value = previous;
  else charge = null;
  $('register-error').textContent = registers.length ? '' : 'No hay cajas activas. Actívalas en la app.';
}

// ---------- QR fijo de cada terminal ----------

function clearTerminalQr() {
  $('terminal-qr').hidden = true;
  $('terminal-qr').removeAttribute('src');
  $('terminal-qr-error').textContent = '';
}

async function showTerminalQr() {
  const id = $('qr-terminal').value;
  const session = token;
  clearTerminalQr();
  if (!id) return;
  try {
    const qr = await api('GET', `/admin/terminals/${encodeURIComponent(id)}/qr`);
    if (session !== token || id !== $('qr-terminal').value) return;
    $('terminal-qr').src = 'data:image/png;base64,' + qr.imageBase64;
    $('terminal-qr').alt = 'Código QR de ' + qr.terminal.name;
    $('terminal-qr').hidden = false;
  } catch (error) {
    if (error.status === 401) return showLogin('Tu sesión terminó. Vuelve a entrar.');
    delete $('qr-terminal').dataset.signature;   // Se reintenta en la siguiente actualización.
    $('terminal-qr-error').textContent = error.status ? error.message : 'No se pudo conectar con el servidor';
  }
}

function renderQrTerminals(terminals) {
  const active = terminals.filter(t => t.active);
  const select = $('qr-terminal');
  const signature = JSON.stringify(active.map(t => [t.id, t.name]));
  if (select.dataset.signature === signature) return;
  const previous = select.value;
  select.dataset.signature = signature;
  select.replaceChildren(...active.map(t => new Option(t.name, t.id)));
  if (active.some(t => t.id === previous)) select.value = previous;
  showTerminalQr();
}

// ---------- Actualización periódica ----------

async function refresh() {
  clearTimeout(timer);
  const session = token;
  try {
    const [entries, terminals, catalog] = await Promise.all(
      [api('GET', '/admin/movements'), api('GET', '/admin/terminals'), api('GET', '/catalog')]);
    if (session !== token) return;
    renderActivity(entries);
    const catalogChanged = JSON.stringify(catalog) !== JSON.stringify(products);
    products = catalog;
    for (const id of Object.keys(cart))
      if (!products.some(p => p.id === id && p.available)) delete cart[id];
    renderRegisters(terminals);
    renderQrTerminals(terminals);
    const register = $('register').value;
    if (register) {
      const latest = (await api('GET', `/admin/terminals/${encodeURIComponent(register)}/charge`)).charge;
      if (session !== token || register !== $('register').value) return;
      // Sigue el cobro visible; si no hay ninguno, recupera el pendiente (por ejemplo, al recargar).
      if (charge && latest && latest.id === charge.id) charge = latest;
      else if (latest && latest.status === 'PENDIENTE') charge = latest;
    }
    // Solo se redibuja el carrito si cambió algo, para no mover los botones mientras se usan.
    if (charge) renderCharge();
    else if (catalogChanged || $('builder').hidden || !$('products').childElementCount) renderCharge();
    else $('send').disabled = cartTotal() === 0 || !register;
    $('connection').textContent = '';
  } catch (error) {
    if (session !== token) return;
    if (error.status === 401) return showLogin('Tu sesión terminó. Vuelve a entrar.');
    $('connection').textContent = 'Sin conexión con el servidor. Reintentando…';
  }
  clearTimeout(timer);
  timer = setTimeout(refresh, 2000);
}

/** Ejecuta una acción de la caja, muestra su error y vuelve a consultar el estado. */
async function registerAction(button, action) {
  button.disabled = true;
  $('register-error').textContent = '';
  try { await action(); }
  catch (error) {
    if (error.status === 401) return showLogin('Tu sesión terminó. Vuelve a entrar.');
    $('register-error').textContent = error.status ? error.message : 'No se pudo conectar con el servidor';
  } finally { button.disabled = false; }
  renderCharge();
  refresh();
}

$('login').onsubmit = async event => {
  event.preventDefault();
  $('login-error').textContent = '';
  try {
    const session = await api('POST', '/auth/login', { username: $('username').value, password: $('password').value });
    token = session.token;
    if (session.user.role !== 'ADMINISTRADOR') {
      await api('POST', '/auth/logout');
      return showLogin('Este panel es solo para administradores.');
    }
    if (session.user.mustChangePassword) return showLogin('Cambia la contraseña temporal desde la app.');
    $('password').value = '';
    $('login').hidden = true; $('panel').hidden = false; $('logout').hidden = false;
    $('latest').textContent = 'Esperando actividad…'; $('latest').className = 'latest';
    refresh();
  } catch (error) {
    showLogin(error.status ? error.message : 'No se pudo conectar con el servidor');
  }
};

$('logout').onclick = async () => {
  try { await api('POST', '/auth/logout'); } catch { /* La sesión local se olvida de todos modos. */ }
  showLogin();
};
$('register').onchange = () => { charge = null; renderCharge(); refresh(); };
$('send').onclick = () => registerAction($('send'), async () => {
  const items = Object.entries(cart).filter(([, quantity]) => quantity > 0)
    .map(([productId, quantity]) => ({ productId, quantity }));
  charge = await api('POST', `/admin/terminals/${encodeURIComponent($('register').value)}/charge`, { items });
  cart = {};
});
$('cancel').onclick = () => registerAction($('cancel'), async () => {
  await api('DELETE', `/admin/terminals/${encodeURIComponent($('register').value)}/charge`);
  charge = null;
});
$('next').onclick = () => { charge = null; renderCharge(); };
$('qr-terminal').onchange = showTerminalQr;

// ---------- Validar QR (respaldo del NFC) ----------

let stream = null;      // cámara encendida
let review = null;      // { code, key, data, done }
let countdown = null;

function stopCamera() {
  if (stream) stream.getTracks().forEach(track => track.stop());
  stream = null;
  $('video').hidden = true; $('video').srcObject = null;
  $('camera').textContent = 'Escanear con la cámara';
}

function clearReview() {
  review = null;
  clearInterval(countdown);
  $('review').hidden = true;
}

function showQrError(error) {
  if (error.status === 401) return showLogin('Tu sesión terminó. Vuelve a entrar.');
  $('qr-error').textContent = error.status ? error.message : 'No se pudo conectar con el servidor';
}

/** Envía fotogramas al servidor hasta encontrar un QR o apagar la cámara. */
async function scan(active) {
  if (stream !== active) return;
  const video = $('video');
  if (video.videoWidth) {
    const canvas = document.createElement('canvas');
    const scale = Math.min(1, 1280 / video.videoWidth);
    canvas.width = Math.round(video.videoWidth * scale);
    canvas.height = Math.round(video.videoHeight * scale);
    canvas.getContext('2d').drawImage(video, 0, 0, canvas.width, canvas.height);
    try {
      const { code } = await api('POST', '/admin/qr/decode', { imageBase64: canvas.toDataURL('image/jpeg', 0.9).split(',')[1] });
      if (stream !== active) return;
      if (code) { stopCamera(); $('qr-code').value = code; return inspect(code); }
    } catch (error) { stopCamera(); return showQrError(error); }
  }
  setTimeout(() => scan(active), 350);
}

async function inspect(code) {
  clearReview();
  $('qr-error').textContent = '';
  try {
    const data = await api('POST', '/tokens/inspect', { token: code });
    review = { code, data, key: 'panel-' + Date.now() + '-' + Math.random().toString(36).slice(2), done: false };
    const payment = data.purpose === 'PAYMENT';
    $('review-title').textContent = payment ? 'Cobro en cafetería' : 'Acceso al campus';
    $('review-student').textContent = `${data.studentName} · ${data.username}`;
    $('review-lines').replaceChildren(...data.lines.map(line =>
      row(`${line.quantity}× ${line.name}`, money(line.unitPriceCents) + ' c/u',
        element('span', money(line.quantity * line.unitPriceCents), 'amount'))));
    $('confirm').textContent = payment ? `Confirmar cobro de ${money(data.amountCents)}` : 'Confirmar acceso';
    $('confirm').hidden = false; $('confirm').disabled = false;
    $('review').hidden = false;
    const tick = () => {
      const seconds = Math.max(0, Math.ceil((data.expiresAt - Date.now()) / 1000));
      $('review-status').className = 'status';
      $('review-status').textContent = seconds ? `Vigente por ${seconds} s` : 'QR vencido. Pide uno nuevo.';
      if (!seconds) { $('confirm').disabled = true; clearInterval(countdown); }
    };
    tick();
    countdown = setInterval(tick, 500);
  } catch (error) { showQrError(error); }
}

$('camera').onclick = async () => {
  if (stream) return stopCamera();
  clearReview();
  $('qr-error').textContent = '';
  $('camera').disabled = true;
  const session = token;
  try {
    const opened = await navigator.mediaDevices.getUserMedia({ video: { width: { ideal: 1280 } }, audio: false });
    if (session !== token) return opened.getTracks().forEach(track => track.stop());
    stream = opened;
    $('video').srcObject = stream; $('video').hidden = false;
    await $('video').play();
    $('camera').textContent = 'Apagar cámara';
    scan(stream);
  } catch {
    stopCamera();
    $('qr-error').textContent = 'No se pudo abrir la cámara. Revisa el permiso del navegador o pega el código.';
  } finally { $('camera').disabled = false; }
};

$('inspect').onclick = () => {
  const code = $('qr-code').value.trim();
  stopCamera();
  if (code) inspect(code);
};
$('qr-code').oninput = clearReview;

$('confirm').onclick = async () => {
  const current = review;
  if (!current) return;
  $('confirm').disabled = true;
  $('qr-error').textContent = '';
  try {
    if (current.data.purpose === 'PAYMENT')
      await api('POST', '/payments', { token: current.code }, { 'Idempotency-Key': current.key });
    else await api('POST', '/tokens/access/redeem', { token: current.code });
    if (review !== current) return;
    clearInterval(countdown);
    $('confirm').hidden = true;
    $('qr-code').value = '';
    $('review-status').className = 'status paid';
    $('review-status').textContent = current.data.purpose === 'PAYMENT' ? 'Cobro aprobado' : 'Pase';
    refresh();
  } catch (error) {
    // Con la misma clave, reintentar un cobro no descuenta dos veces.
    if (review === current) $('confirm').disabled = false;
    showQrError(error);
  }
};
