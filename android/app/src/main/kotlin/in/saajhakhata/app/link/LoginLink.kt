package `in`.saajhakhata.app.link

import android.content.Context
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

object LoginLink {
    // https://server/j#CODE from a QR, or saajhakhata://join?code=CODE from the web page's button
    private val PATTERN = Regex("""^(?:https?://[^#\s]+/j#|saajhakhata://join\?code=)([A-Za-z0-9_-]{43})$""")

    fun codeFrom(text: String?): String? = text?.let { PATTERN.find(it.trim())?.groupValues?.get(1) }

    /** Google's own scanner screen: free, and the app needs no camera permission. */
    fun scan(context: Context, onCode: (String) -> Unit, onNotOurs: () -> Unit, onError: () -> Unit) {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { barcode ->
                val code = codeFrom(barcode.rawValue)
                if (code != null) onCode(code) else onNotOurs()
            }
            .addOnFailureListener { onError() }
    }
}
