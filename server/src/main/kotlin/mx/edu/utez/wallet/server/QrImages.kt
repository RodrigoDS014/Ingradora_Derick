package mx.edu.utez.wallet.server

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.ImageIO

/** Dibuja un código QR como PNG en base64 para mostrarlo en el panel. */
object QrImages {
    private const val SIZE = 480

    fun png(text: String): String {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, SIZE, SIZE, mapOf(EncodeHintType.MARGIN to 3))
        val image = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until SIZE) for (y in 0 until SIZE) image.setRGB(x, y, if (matrix[x, y]) 0x000000 else 0xFFFFFF)
        val bytes = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }
        return Base64.getEncoder().encodeToString(bytes.toByteArray())
    }
}
