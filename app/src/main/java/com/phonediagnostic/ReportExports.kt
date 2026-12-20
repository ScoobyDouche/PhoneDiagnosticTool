package com.phonediagnostic

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import java.io.File

/**
 * Share, save and copy for everything the app exports: text and JSON reports,
 * the log, and binary files (PDF reports, certificates, CSV).
 *
 * Must be constructed while the activity is being initialised (a property
 * initialiser), because it registers activity-result launchers.
 */
class ReportExports(private val activity: ComponentActivity) {

    /** Bytes queued for the document picker, written when it returns a target. */
    private var pendingExport: ByteArray? = null

    /** Called with the picked file's content, for the open-document flow. */
    private var pendingOpen: ((ByteArray?) -> Unit)? = null

    private val launchers = HashMap<String, ActivityResultLauncher<String>>()

    init {
        // One CreateDocument launcher per MIME type: the type is fixed when
        // the contract is built, and registration has to happen up front.
        for (mime in listOf(MIME_TEXT, MIME_JSON, MIME_PDF, MIME_CSV)) {
            launchers[mime] = activity.registerForActivityResult(
                ActivityResultContracts.CreateDocument(mime)
            ) { uri -> writePendingExport(uri) }
        }
    }

    private val openLauncher = activity.registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> readPicked(uri) }

    // ------------------------------------------------------------------- sharing

    fun shareText(text: String, mimeType: String, subject: String, title: String) {
        try {
            activity.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, text)
                    },
                    title
                )
            )
        } catch (_: Exception) {
            toast(R.string.toast_no_share_app)
        }
    }

    /**
     * Shares content as a real attachment. A full report is large enough that
     * some targets silently truncate or drop `EXTRA_TEXT`, so this route writes
     * files and hands over content URIs instead. Several files go as one
     * ACTION_SEND_MULTIPLE (a PDF with its certificate, for example).
     */
    fun shareFiles(files: List<Pair<String, ByteArray>>, mimeType: String, subject: String, title: String) {
        val uris = try {
            val dir = File(activity.cacheDir, SHARE_DIR).apply { mkdirs() }
            // One share at a time keeps this from growing without bound.
            clearSharedFiles(activity)
            files.map { (name, bytes) ->
                val file = File(dir, name)
                file.writeBytes(bytes)
                FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
            }
        } catch (e: Exception) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_prepare_file_failed, e.message ?: e.javaClass.simpleName),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }.apply {
            type = mimeType
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            activity.startActivity(Intent.createChooser(send, title))
        } catch (_: Exception) {
            toast(R.string.toast_no_share_app)
        }
    }

    // ------------------------------------------------------------------- saving

    fun save(content: ByteArray, mimeType: String, fileName: String) {
        val launcher = launchers[mimeType] ?: error("No save launcher for $mimeType")
        pendingExport = content
        try {
            launcher.launch(fileName)
        } catch (_: Exception) {
            pendingExport = null
            toast(R.string.toast_no_file_picker)
        }
    }

    private fun writePendingExport(uri: Uri?) {
        val content = pendingExport
        pendingExport = null
        if (uri == null || content == null) return
        try {
            activity.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(content)
            } ?: throw IllegalStateException(activity.getString(R.string.error_open_selected_file))
            toast(R.string.toast_report_saved)
        } catch (e: Exception) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_save_failed, e.message ?: e.javaClass.simpleName),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // ------------------------------------------------------------------- opening

    /** Lets the user pick a file and hands its bytes (null when cancelled or unreadable) to [onResult]. */
    fun open(mimeTypes: Array<String>, onResult: (ByteArray?) -> Unit) {
        pendingOpen = onResult
        try {
            openLauncher.launch(mimeTypes)
        } catch (_: Exception) {
            pendingOpen = null
            toast(R.string.toast_no_file_picker)
        }
    }

    private fun readPicked(uri: Uri?) {
        val callback = pendingOpen ?: return
        pendingOpen = null
        if (uri == null) return
        val bytes = try {
            activity.contentResolver.openInputStream(uri)?.use { input ->
                // A certificate is a few kilobytes; refuse anything absurd.
                val data = input.readBytes()
                if (data.size > MAX_OPEN_BYTES) null else data
            }
        } catch (_: Exception) {
            null
        }
        callback(bytes)
    }

    // ----------------------------------------------------------------- clipboard

    fun copySensitive(text: String) {
        // The application's service, so the delayed clear does not pin this activity.
        val clipboard = activity.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) {
            toast(R.string.toast_clipboard_unavailable)
            return
        }
        val clip = ClipData.newPlainText(CLIP_LABEL, text).apply {
            // Android 13+ hides sensitive clips from the copy preview and keyboard suggestions.
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
        scheduleClipboardClear(clipboard)
        // Android 13+ shows its own copy confirmation; a toast would duplicate it.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            toast(R.string.toast_report_copied)
        }
    }

    /**
     * Clears the copied report after [CLIPBOARD_CLEAR_MS] if it is still on the
     * clipboard. Only our own clip is touched; anything copied since is left alone.
     *
     * Android 10+ hides the clipboard from apps that are not in front, so once
     * the user has switched away the label check reads null and we cannot tell
     * whether our report is still there. Clearing blind could wipe something
     * copied since, so in that case the clear is deferred to [onWindowFocusChanged],
     * where the clipboard is readable again.
     */
    private fun scheduleClipboardClear(clipboard: ClipboardManager) {
        clipCopiedAt = SystemClock.elapsedRealtime()
        clipboardHandler.removeCallbacksAndMessages(null)
        clipboardHandler.postDelayed({ clearOwnClip(clipboard) }, CLIPBOARD_CLEAR_MS)
    }

    /** Returns true once the pending clear is settled (cleared, or our clip is gone). */
    private fun clearOwnClip(clipboard: ClipboardManager): Boolean {
        if (clipCopiedAt == 0L) return true
        return try {
            val description = clipboard.primaryClipDescription
            when {
                description == null && !clipboard.hasPrimaryClip() && hasWindowFocusSafe() -> {
                    clipCopiedAt = 0L
                    true
                }
                description == null -> false // unreadable from the background; retry on focus
                description.label == CLIP_LABEL -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        clipboard.clearPrimaryClip()
                    } else {
                        clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                    clipCopiedAt = 0L
                    true
                }
                else -> {
                    clipCopiedAt = 0L
                    true
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun hasWindowFocusSafe(): Boolean = runCatching { activity.hasWindowFocus() }.getOrDefault(false)

    /** The clipboard only becomes readable once we hold window focus, so the deferred clear runs here. */
    fun onWindowFocusChanged(hasFocus: Boolean) {
        if (hasFocus && clipCopiedAt != 0L &&
            SystemClock.elapsedRealtime() - clipCopiedAt >= CLIPBOARD_CLEAR_MS
        ) {
            val clipboard = activity.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) clearOwnClip(clipboard)
        }
    }

    private fun toast(res: Int) {
        Toast.makeText(activity, res, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val MIME_TEXT = "text/plain"
        const val MIME_JSON = "application/json"
        const val MIME_PDF = "application/pdf"
        const val MIME_CSV = "text/csv"
        private const val SHARE_DIR = "reports"
        private const val CLIP_LABEL = "Phone diagnostic report"
        private const val CLIPBOARD_CLEAR_MS = 60_000L
        private const val MAX_OPEN_BYTES = 2 * 1024 * 1024
        private val clipboardHandler = Handler(Looper.getMainLooper())

        /** elapsedRealtime of the last report copy still awaiting its clear; 0 when none. */
        @Volatile
        private var clipCopiedAt = 0L

        /**
         * A file shared from the cache stays there so the receiving app can
         * read it. Dropped on the next fresh launch instead of keeping a copy
         * of the last report around until the user happens to share again.
         */
        fun clearSharedFiles(context: Context) {
            runCatching { File(context.cacheDir, SHARE_DIR).listFiles()?.forEach { it.delete() } }
        }
    }
}
