package com.secondmind.app.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import java.io.File

/**
 * The text box of the Save sheet. It looks like any other text field but, unlike a plain Compose one, it tells the
 * keyboard that it accepts pictures. So a copied screenshot can be pasted from the keyboard's clipboard tray or the
 * Paste menu instead of the keyboard answering "not supported".
 */
class PictureEditText(context: Context) : EditText(context) {
    /** Called with pictures already copied into the app's own cache, so they stay readable. */
    var onPictures: (List<Uri>) -> Unit = {}

    /** True while the app itself is changing the text, so that is not mistaken for typing. */
    var syncing = false

    /** The cursor colour already applied, so it is only rebuilt when it changes. */
    var cursorArgb = 0

    init {
        // Tells Android 12+ that Paste makes sense for a picture too, and receives pictures from every source.
        ViewCompat.setOnReceiveContentListener(this, arrayOf("image/*", "text/*")) { _, payload ->
            val split = payload.partition { item -> item.uri != null && isPicture(context, item.uri) }
            val pictures = split.first
            if (pictures != null) {
                val clip = pictures.clip
                val uris = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
                deliver(uris)
            }
            split.second
        }
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val base = super.onCreateInputConnection(outAttrs) ?: return null
        EditorInfoCompat.setContentMimeTypes(outAttrs, arrayOf("image/png", "image/jpeg", "image/webp", "image/gif"))
        val listener = InputConnectionCompat.OnCommitContentListener { info, flags, _ ->
            val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 &&
                (flags and InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION) != 0
            if (needsPermission) {
                try {
                    info.requestPermission()
                } catch (e: Exception) {
                    return@OnCommitContentListener false
                }
            }
            deliver(listOf(info.contentUri))
            runCatching { info.releasePermission() }
            true
        }
        return InputConnectionCompat.createWrapper(base, outAttrs, listener)
    }

    override fun onTextContextMenuItem(id: Int): Boolean {
        if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) {
            val pictures = clipboardPictureUris(context)
            if (pictures.isNotEmpty()) {
                deliver(pictures)
                return true
            }
        }
        return super.onTextContextMenuItem(id)
    }

    private fun deliver(sources: List<Uri>) {
        val copies = sources.mapNotNull { copyPictureToCache(context, it) }
        if (copies.isNotEmpty()) onPictures(copies)
    }
}

/** The pictures on the clipboard, only when it holds a picture and no text (so ordinary pasting is never touched). */
private fun clipboardPictureUris(context: Context): List<Uri> = try {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip: ClipData? = cm.primaryClip
    if (clip == null || clip.itemCount == 0) {
        emptyList()
    } else {
        val hasText = (0 until clip.itemCount).any { !clip.getItemAt(it).text.isNullOrEmpty() }
        if (hasText) {
            emptyList()
        } else {
            (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }.filter { isPicture(context, it) }
        }
    }
} catch (e: Exception) {
    emptyList()
}

private fun isPicture(context: Context, uri: Uri): Boolean = try {
    context.contentResolver.getType(uri)?.startsWith("image/") == true
} catch (e: Exception) {
    false
}

/** Copies a picture the keyboard or clipboard is lending us into the app's cache, because the loan is short. */
internal fun copyPictureToCache(context: Context, source: Uri): Uri? {
    return try {
        val target = File(context.cacheDir, "clip-${System.nanoTime()}.img")
        val input = context.contentResolver.openInputStream(source) ?: return null
        input.use { stream -> target.outputStream().use { out -> stream.copyTo(out) } }
        if (target.length() == 0L) null else Uri.fromFile(target)
    } catch (e: Exception) {
        null
    }
}

@Composable
fun GuidanceField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    placeholderColor: Color,
    textColor: Color,
    cursorColor: Color,
    onPictures: (List<Uri>) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestChange by rememberUpdatedState(onValueChange)
    val latestPictures by rememberUpdatedState(onPictures)

    AndroidView(
        modifier = modifier,
        factory = { context ->
            PictureEditText(context).apply {
                background = null
                setPadding(0, 0, 0, 0)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                gravity = Gravity.TOP or Gravity.START
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                minLines = 1
                maxLines = 6
                imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
                this.onPictures = { latestPictures(it) }
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                    override fun afterTextChanged(s: Editable?) {
                        if (!syncing) latestChange(s?.toString().orEmpty())
                    }
                })
            }
        },
        update = { view ->
            view.setTextColor(textColor.toArgb())
            view.setHintTextColor(placeholderColor.toArgb())
            if (view.hint?.toString() != placeholder) view.hint = placeholder
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && view.cursorArgb != cursorColor.toArgb()) {
                val density = view.resources.displayMetrics.density
                view.cursorArgb = cursorColor.toArgb()
                view.textCursorDrawable = GradientDrawable().apply {
                    setColor(cursorColor.toArgb())
                    setSize((2 * density).toInt().coerceAtLeast(2), 0)
                }
            }
            if (view.text.toString() != value) {
                view.syncing = true
                view.setText(value)
                view.setSelection(value.length)
                view.syncing = false
            }
        }
    )
}
