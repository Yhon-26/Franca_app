package com.grafito.finanzas.receipts

import com.grafito.finanzas.data.RecipientHistory

import android.content.Context
import android.content.Intent
import androidx.core.graphics.createBitmap
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.IntentCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

internal enum class PaymentSource(val account: String, val sourceResource: Int) {
    YAPE("Yape", com.grafito.finanzas.R.string.share_yape_source),
    BCP("BCP", com.grafito.finanzas.R.string.share_bcp_source)
}

internal enum class ReadIssue(val message: String) {
    TIMEOUT("La lectura tardó demasiado. Escribe el importe o vuelve a compartir el archivo."),
    ENGINE("No se pudo leer el archivo en el teléfono. Escribe el importe."),
    UNCERTAIN("No se identificó un importe seguro. Comprueba el comprobante antes de escribirlo.")
}

internal data class SharedReceipt(
    val fingerprint: String,
    val suggestedCents: Long?,
    val operationFingerprint: String? = null,
    val source: PaymentSource? = null,
    val occurredAt: Long? = null,
    val recipientKey: String? = null,
    val merchantName: String? = null,
    val issue: ReadIssue? = null
)

internal class SharedReceiptReader(private val context: Context) {
    suspend fun isFrom(source: PaymentSource, intent: Intent, callers: Set<String>): Boolean = withContext(Dispatchers.IO) {
        val expected = context.getString(source.sourceResource)
        if (expected in callers) return@withContext true
        val stream = sharedStream(intent) ?: return@withContext false
        if (stream.scheme != "content" || intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) return@withContext false
        val authority = stream.authority ?: return@withContext false
        if (context.packageManager.resolveContentProvider(authority, 0)?.packageName == expected) return@withContext true
        if (authority != android.provider.MediaStore.AUTHORITY || Build.VERSION.SDK_INT < 30) return@withContext false
        val owner = android.provider.MediaStore.MediaColumns.OWNER_PACKAGE_NAME
        try {
            context.contentResolver.query(stream, arrayOf(owner), null, null, null)?.use { cursor ->
                cursor.count == 1 && cursor.moveToFirst() && cursor.getString(0) == expected
            } == true
        } catch (_: RuntimeException) {
            false
        }
    }

    suspend fun read(intent: Intent): SharedReceipt = withContext(Dispatchers.IO) {
        require(intent.action == Intent.ACTION_SEND)
        val uri = sharedStream(intent)
        if (uri == null) {
            val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            require(text.isNotBlank() && text.length <= 12_000)
            return@withContext fromText(fingerprint(text.replace(Regex("\\s+"), " ").toByteArray()), text)
        }
        require(uri.scheme == "content")
        val bytes = readLimited(uri)
        val hash = fingerprint(bytes)
        val text = try {
            val bitmap = (if (bytes.take(5).toByteArray().decodeToString() == "%PDF-") readPdf(bytes) else readImage(bytes))
                ?: return@withContext SharedReceipt(hash, null, issue = ReadIssue.ENGINE)
            withTimeoutOrNull(45_000) { recognize(bitmap) }
                ?: return@withContext SharedReceipt(hash, null, issue = ReadIssue.TIMEOUT)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return@withContext SharedReceipt(hash, null, issue = ReadIssue.ENGINE)
        } finally {
            bytes.fill(0)
        }
        val result = fromText(hash, text)
        if (result.suggestedCents == null) result.copy(issue = ReadIssue.UNCERTAIN) else result
    }

    internal fun fromText(fingerprint: String, text: String?): SharedReceipt {
        val content = text.orEmpty()
        val amount = BcpReceiptAmount.parse(content)
        val operation = BcpOperation.fromReceipt(content)
        val manual = SharedReceipt(fingerprint, amount, operation)
        if (ambiguousStatus.containsMatchIn(content)) return SharedReceipt(fingerprint, null)
        val yape = com.grafito.finanzas.model.YapeSentParser.read(content.lines(), sharedReceipt = true).payment
        if (yape != null && amount == yape.amountCents) {
            val recipient = RecipientHistory.yapeRecipient(content.lines())
            return SharedReceipt(fingerprint, amount, yape.id, PaymentSource.YAPE, yape.occurredAt,
                recipient?.key, recipient?.merchantName)
        }
        val bcp = BcpScreenParser.read(content.lines()).payment
        if (bcp != null && (amount == null || bcp.amountCents == amount)) {
            return SharedReceipt(fingerprint, bcp.amountCents, bcp.id, PaymentSource.BCP, bcp.occurredAt)
        }
        if (operation != null && amount != null && outgoing.containsMatchIn(content)) {
            return manual.copy(source = PaymentSource.BCP)
        }
        return manual
    }

    companion object {
        fun cleanOrphanedPdfs(context: Context) {
            val cutoff = System.currentTimeMillis() - 3_600_000L
            context.cacheDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("franca-receipt-") && file.extension == "pdf" &&
                    file.isFile && file.lastModified() < cutoff) file.delete()
            }
        }

        private val ambiguousStatus = Regex(
            """\b(?:pendiente|rechazad[oa]|fallid[oa]|anulad[oa]|revertid[oa]|cancelad[oa]|programad[oa]|recibid[oa]|recibiste|te\s+yape[oó]|no\s+se\s+pudo|d[oó]lares|USD)\b|\$\s*\d""",
            RegexOption.IGNORE_CASE
        )
        private val outgoing = Regex("""\b(?:monto pagado|monto enviado|enviado a|transferiste|pago realizado)\b""", RegexOption.IGNORE_CASE)

        fun sharedStream(intent: Intent): Uri? =
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.uri
    }

    private fun readLimited(uri: Uri): ByteArray = requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            require(output.size() + count <= 12 * 1024 * 1024)
            output.write(buffer, 0, count)
        }
        output.toByteArray().also { require(it.isNotEmpty()) }
    }

    private fun readImage(bytes: ByteArray): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                // Normalize small screenshots for OCR. Do not merge similar recipient names.
                val edge = maxOf(width, height)
                val scale = (edge.coerceIn(1200, 2048) / edge.toFloat()).coerceAtMost(1.5f)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
            }
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        val largest = maxOf(options.outWidth, options.outHeight)
        if (largest <= 0) return null
        var sample = 1
        while (largest / sample > 2048) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun readPdf(bytes: ByteArray): Bitmap? {
        val file = File.createTempFile("franca-receipt-", ".pdf", context.cacheDir)
        try {
            file.writeBytes(bytes)
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                // Keep the descriptor open without leaving a named copy during rendering.
                file.delete()
                PdfRenderer(descriptor).use { pdf ->
                    if (pdf.pageCount != 1) return null
                    pdf.openPage(0).use { page ->
                        // Avoid oversizing glyphs on small receipts. Keep the same memory cap for large pages.
                        val scale = (1280f / maxOf(page.width, page.height)).coerceAtMost(2f)
                        val bitmap = createBitmap((page.width * scale).roundToInt().coerceAtLeast(1),
                            (page.height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        return bitmap
                    }
                }
            }
        } finally {
            file.delete()
        }
    }

    private suspend fun recognize(bitmap: Bitmap): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            return suspendCancellableCoroutine { continuation ->
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { if (continuation.isActive) continuation.resume(it.textBlocks.flatMap { block -> block.lines.map { line -> line.text } }.joinToString("\n")) }
                    .addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
                    .addOnCanceledListener { continuation.cancel() }
            }
        } finally {
            recognizer.close()
        }
    }

    private fun fingerprint(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
