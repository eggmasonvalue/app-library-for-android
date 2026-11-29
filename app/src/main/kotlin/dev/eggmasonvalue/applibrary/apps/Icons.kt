package dev.eggmasonvalue.applibrary.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.util.UUID

/**
 * App icons as bitmaps, cached in memory and on disk, so widgets and the folder panel don't wait
 * on PackageManager (a cold widget draw took 5–7 s without this).
 */
object Icons {
    private val memory =
        object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
            override fun sizeOf(
                key: String,
                value: Bitmap,
            ) = value.allocationByteCount
        }

    fun get(
        context: Context,
        app: App,
        px: Int,
    ): Bitmap {
        // sourceDir changes on every app update, so an outdated icon is never reused.
        val id = "${app.key}|${app.info.applicationInfo.sourceDir}|$px"
        memory.get(id)?.let { return it }
        val dir = File(context.cacheDir, "icons").apply { mkdirs() }
        val file = File(dir, UUID.nameUUIDFromBytes(id.toByteArray()).toString() + ".png")
        val bitmap =
            BitmapFactory.decodeFile(file.path)
                ?: app.info.getIcon(context.resources.displayMetrics.densityDpi).toBitmap(px, px).also { b ->
                    val tmp = File.createTempFile("icon", ".tmp", dir)
                    tmp.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    tmp.renameTo(file)
                }
        memory.put(id, bitmap)
        return bitmap
    }
}
