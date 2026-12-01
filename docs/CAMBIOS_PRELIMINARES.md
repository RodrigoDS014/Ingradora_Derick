# Cambios preliminares (29 de noviembre de 2026)

Rama local: `preliminar/spring-nfc`. Son una propuesta para revisarla en equipo.

## Sobre el código NFC, QR y validación del commit del 24/11

### Corregido

- La app no compilaba: `PassValidator.kt` estaba repetido. Se borró
  `app/.../wallet/validation/PassValidator.kt` y se conservó la copia de `shared/validation/`
  (ahora en `sensors/shared/validation/`).

### Conectado a la app

- Permiso `android.permission.NFC` en el manifest (NFC marcado como opcional).
- `NfcReaderManager`, `NfcWriterManager`, `NfcPermissionsHandler` y `NdefPassCodec` ahora se usan
  desde `ui/NfcDialogs.kt`. No se modificó su código.
- Alumno: **Entrar acercando al torniquete** y **Pagar acercando a la caja**.
- Administrador: pestaña **Terminales** para crearlas, grabar stickers y preparar cobros.

### Carpetas

- `nfc/`, `qr/` y `shared/` se movieron a `wallet/sensors/` para coincidir con sus paquetes.
  Antes de seguir editando esos archivos, actualiza tu copia.
- El QR se mantiene como respaldo para cuando no haya un celular con NFC.

### Cambio de enfoque

- Cada sticker representa un lugar (torniquete o caja), no a un alumno. El celular del alumno lo lee.
- Se quitó el botón «Simular entrada sin sticker» de la app (la ruta de la API se conserva).

### Sin usar todavía: decidir en equipo

| Código | Situación | Propuesta |
| --- | --- | --- |
| `HceService`, `HcePassStore`, `HcePassProtocol` | No está registrado en el manifest ni tiene XML de AID; requiere dos teléfonos con NFC | Quitarlo, o terminarlo después de la entrega |
| `qr/QrScanner`, `qr/QrScannerView`, `qr/QrPermissionsHandler` | Repiten el escáner de `ui/QrScanner.kt`; no avisan si la cámara falla y usan una API obsoleta | Quitarlos |
| `qr/QrGeneratorManager` | La app ya genera el QR en `ui/Components.kt` | Quitarlo |
| `SensorModule`, `sensors/shared/validation/PassValidator` | Nadie los llama | Quitarlos, o usarlos desde el ViewModel |

Conviene resolverlo antes de la entrega: en las preguntas individuales pueden pedir explicar
cualquier archivo.

## Servidor y base de datos

- Se reemplazó Ktor por Spring Boot 4.0.10 en Kotlin, con las mismas rutas y respuestas.
- El archivo JSON se reemplazó por PostgreSQL 17 en Docker (`compose.yaml`).
- Las reglas siguen en `shared/WalletEngine.kt`; los controladores solo traducen HTTP.
- `PostgresStateStore` guarda en una transacción las filas que cambiaron.
- Rutas nuevas bajo `/terminals` y `/admin/terminals`.

## Panel web

- `server/src/main/resources/static/`: monitor en vivo y caja de cafetería en `http://127.0.0.1:8080/`.
- Ruta nueva `GET /admin/movements`. La app móvil no cambió.

## Ajustes del 30 de noviembre

- La app arranca en modo Servidor y recuerda el último modo y la dirección.
- El carrito se conserva al cambiar de pantalla y descarta el pedido si se modifica.
- La app consulta cambios cada 3 segundos y cierra el QR cuando se usa desde otro dispositivo.
- El panel valida QR con la cámara de la laptop (`QrDecoder` con ZXing) o pegando el código.
- Girar el teléfono ya no reinicia la pantalla (`configChanges`).
- La app retiene el NFC en primer plano para que Android no muestre «Nueva etiqueta escaneada».

- QR fijo por terminal en el panel (`QrImages`), independiente del sticker.
- Autoservicio: el carrito del alumno se paga leyendo la caja (`POST /terminals/pay-cart`).
- `iniciar-wifi.ps1`: servidor accesible desde la zona Wi-Fi.

## Falta probar en el celular

- [ ] Grabar los dos stickers, entrar, y probar con un alumno inactivo.
- [ ] Preparar un cobro, pagarlo con huella, cancelarlo y probar saldo insuficiente.
- [ ] Leer un sticker vacío o ajeno y apagar el NFC.
- [ ] Revisar que Android no abra otra pantalla al dejar el sticker pegado después de leerlo.
- [ ] Cámara QR, fotografía y biometría.
- [ ] Rotar la pantalla y apagar el servidor durante una operación.
