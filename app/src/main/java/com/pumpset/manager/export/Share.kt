package com.pumpset.manager.export

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.pumpset.manager.core.Phone
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.io.OutputStream

/** Sharing, WhatsApp, calling, printing and saving files. All files are handed over through a FileProvider. */
object Share {
    const val PDF = "application/pdf"
    const val CSV = "text/csv"
    const val JSON = "application/json"
    const val ZIP = "application/zip"

    private val whatsappPackages = listOf("com.whatsapp", "com.whatsapp.w4b")

    /** Writes a file into the app's cache (exports/), removing exports older than a day. */
    fun cacheFile(context: Context, name: String, write: (OutputStream) -> Unit): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        val file = File(dir, PdfStyle.safeName(name))
        FileOutputStream(file).use(write)
        return file
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

    /** Opens the Android share sheet for [file]. */
    fun shareFile(context: Context, file: File, mime: String, title: String, text: String? = null) {
        val uri = uriFor(context, file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            if (text != null) putExtra(Intent.EXTRA_TEXT, text)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        start(context, Intent.createChooser(send, title))
    }

    /**
     * Sends [file] (and [text]) straight to WhatsApp, to the customer's chat when [phone] is known.
     * Returns false when WhatsApp is not installed, so the caller can fall back to the share sheet.
     */
    fun sendToWhatsApp(context: Context, file: File?, mime: String, text: String, phone: String?): Boolean {
        val uri = file?.let { uriFor(context, it) }
        val fileName = file?.name.orEmpty()
        val intl = phone?.let { Phone.international(it) }
        for (pkg in whatsappPackages) {
            val send = Intent(Intent.ACTION_SEND).apply {
                setPackage(pkg)
                type = if (uri != null) mime else "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                if (uri != null) {
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(fileName, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (intl != null) putExtra("jid", "$intl@s.whatsapp.net")
            }
            try {
                start(context, send)
                return true
            } catch (e: ActivityNotFoundException) {
                // try the next WhatsApp variant
            }
        }
        return false
    }

    /** Opens a WhatsApp chat with the customer (with [text] prefilled). False when there is no valid number. */
    fun openWhatsAppChat(context: Context, phone: String, text: String = ""): Boolean {
        val intl = Phone.international(phone) ?: return false
        val link = "https://wa.me/$intl" + if (text.isNotEmpty()) "?text=" + Uri.encode(text) else ""
        return try {
            start(context, Intent(Intent.ACTION_VIEW, Uri.parse(link)))
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    /** Opens the dialer with the number filled in (no permission needed, the user presses call). */
    fun dial(context: Context, phone: String): Boolean {
        val digits = Phone.digits(phone)
        if (digits.isEmpty()) return false
        return try {
            start(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")))
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    /** Opens Android's print dialog (printers or "Save as PDF") for a PDF produced by [write]. */
    fun print(context: Context, jobName: String, write: (OutputStream) -> Unit) {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        manager.print(jobName, PdfPrintAdapter(jobName, write), null)
    }

    /** Writes to a document chosen with the system file picker (Storage Access Framework). */
    fun writeToUri(context: Context, uri: Uri, write: (OutputStream) -> Unit): Boolean {
        val stream = context.contentResolver.openOutputStream(uri, "w") ?: return false
        stream.use(write)
        return true
    }

    fun readText(context: Context, uri: Uri): String? =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }

    private fun start(context: Context, intent: Intent) {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private class PdfPrintAdapter(private val name: String, private val write: (OutputStream) -> Unit) : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?, newAttributes: PrintAttributes?, cancellationSignal: CancellationSignal?,
            callback: PrintDocumentAdapter.LayoutResultCallback?, extras: Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback?.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(PdfStyle.safeName(name) + ".pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback?.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?, destination: ParcelFileDescriptor?, cancellationSignal: CancellationSignal?,
            callback: PrintDocumentAdapter.WriteResultCallback?,
        ) {
            if (destination == null) {
                callback?.onWriteFailed("No destination")
                return
            }
            // The PDF is drawn on a worker thread: onWrite itself runs on the main thread, and a long bill or report
            // would freeze the print dialog. The result goes back to the main thread, where the callback expects it.
            val cancelled = AtomicBoolean(false)
            cancellationSignal?.setOnCancelListener { cancelled.set(true) }
            Thread({
                val failure = try {
                    FileOutputStream(destination.fileDescriptor).use(write)
                    null
                } catch (e: Exception) {
                    e.message ?: "Could not create the PDF"
                }
                main.post {
                    when {
                        cancelled.get() -> callback?.onWriteCancelled()
                        failure != null -> callback?.onWriteFailed(failure)
                        else -> callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    }
                }
            }, "print-pdf").start()
        }

        private val main = Handler(Looper.getMainLooper())
    }
}
