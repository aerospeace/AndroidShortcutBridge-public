package com.shortcutbridge.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import com.shortcutbridge.core.ShortcutKey
import com.shortcutbridge.domain.IconSink
import java.io.File

object Icons {
    fun render(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null &&
            drawable.bitmap.width == sizePx && drawable.bitmap.height == sizePx
        ) {
            return drawable.bitmap
        }
        val bitmap = createBitmap(sizePx, sizePx)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }
}

/** Stores mapping icons as small PNG files in app-private storage. */
class IconStore(context: Context, private val gateway: LauncherAppsGateway) : IconSink {
    private val dir = File(context.filesDir, "icons")

    private fun fileFor(mappingId: String) = File(dir, "$mappingId.png")

    override fun saveShortcutIcon(key: ShortcutKey, mappingId: String): Boolean {
        val bitmap = gateway.shortcutIcon(key, ICON_SIZE_PX)
            ?: gateway.appIcon(key.packageName, key.userSerial)?.let { Icons.render(it, ICON_SIZE_PX) }
            ?: return false
        return runCatching {
            dir.mkdirs()
            val tmp = File(dir, "$mappingId.png.tmp")
            tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            tmp.renameTo(fileFor(mappingId))
        }.getOrDefault(false)
    }

    fun load(mappingId: String): Bitmap? {
        val f = fileFor(mappingId)
        return if (f.isFile) runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull() else null
    }

    override fun delete(mappingId: String) {
        fileFor(mappingId).delete()
    }

    companion object {
        /** Small enough for Binder transactions in shortcut result intents. */
        const val ICON_SIZE_PX = 192
    }
}
