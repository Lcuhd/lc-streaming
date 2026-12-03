package com.lcplayer.windows.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.awt.image.BufferedImage

internal fun generateQrCodeBitmap(text: String, size: Int = 172): ImageBitmap {
    return generateQrCodeBufferedImage(text, size).toComposeImageBitmap()
}

internal fun generateQrCodeBufferedImage(text: String, size: Int = 172): BufferedImage {
    val hints = mapOf(
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to 1
    )
    val bitMatrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val width = bitMatrix.width
    val height = bitMatrix.height
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    for (y in 0 until height) {
        for (x in 0 until width) {
            val color = if (bitMatrix[x, y]) java.awt.Color.BLACK.rgb else java.awt.Color.WHITE.rgb
            image.setRGB(x, y, color)
        }
    }
    return image
}
