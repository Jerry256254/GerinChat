package cz.kuclab.hertzchat.ui.migration

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val QR_BLACK = -0x1000000
private const val QR_WHITE = -1

/**
 * [EncodeHintType.CHARACTER_SET] is not optional here. Left to itself the encoder
 * writes byte mode as ISO-8859-1, which cannot represent most Czech letters
 * (š, č, ř, ž, ě, ů) or anything outside Latin-1 - every one of them comes back
 * from a scan as "?", silently corrupting whatever nickname the payload carried.
 * Asking for UTF-8 makes the encoder emit an ECI marker that tells the scanner
 * which charset to decode with, and the text survives the round trip intact.
 */
internal fun qrPixels(content: String, sizePx: Int): IntArray {
    require(sizePx > 0)
    val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    // One bulk pixel array instead of sizePx*sizePx individual setPixel JNI calls.
    return IntArray(sizePx * sizePx) { index ->
        if (matrix[index % sizePx, index / sizePx]) QR_BLACK else QR_WHITE
    }
}

fun generateQrBitmap(content: String, sizePx: Int = 800): Bitmap {
    val pixels = qrPixels(content, sizePx)
    return Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565).apply {
        setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
    }
}

/** Generates a QR off main and returns null while loading, for null input, or on invalid payloads. */
@Composable
fun rememberQrBitmap(content: String?, sizePx: Int = 800): Bitmap? {
    val state = produceState<Bitmap?>(null, content, sizePx) {
        value = if (content == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching { generateQrBitmap(content, sizePx) }.getOrNull()
            }
        }
    }
    return state.value
}
