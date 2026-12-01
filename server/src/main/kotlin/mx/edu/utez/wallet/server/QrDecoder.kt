package mx.edu.utez.wallet.server

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import mx.edu.utez.wallet.core.WalletException
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.util.Base64
import javax.imageio.ImageIO

/** Busca un código QR en una imagen JPEG o PNG. La imagen no se guarda. */
object QrDecoder {
    private const val MAX_BASE64 = 2_000_000
    private const val MAX_SIDE = 1920

    fun decode(imageBase64: String): String? {
        val image = read(imageBase64)
        val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
        val source = RGBLuminanceSource(image.width, image.height, pixels)
        return try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text
        } catch (_: ReaderException) { null }
    }

    private fun invalid(): Nothing = throw WalletException(422, "INVALID_IMAGE", "No se pudo leer la imagen")

    /** Revisa el tamaño antes de cargar los píxeles en memoria. */
    private fun read(imageBase64: String): BufferedImage {
        if (imageBase64.length > MAX_BASE64) invalid()
        val bytes = try { Base64.getDecoder().decode(imageBase64) } catch (_: IllegalArgumentException) { invalid() }
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: invalid()
            try {
                reader.input = input
                if (reader.getWidth(0) > MAX_SIDE || reader.getHeight(0) > MAX_SIDE) invalid()
                return reader.read(0)
            } catch (_: java.io.IOException) { invalid() }
            finally { reader.dispose() }
        }
    }
}
