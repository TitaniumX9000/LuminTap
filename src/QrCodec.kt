package net.stellafield.lumintap

import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

internal object QrCodec {
    const val SIZE = 768
    fun render(text: String): IntArray {
        require(text.isNotEmpty() && text.toByteArray().size <= 2900)
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, SIZE, SIZE,
            mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L))
        return IntArray(SIZE * SIZE) { if (matrix[it % SIZE, it / SIZE]) -16777216 else -1 }
    }

    fun read(pixels: IntArray, width: Int, height: Int): String {
        val image = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
        return QRCodeReader().decode(image, mapOf(DecodeHintType.TRY_HARDER to true)).text
    }
}
