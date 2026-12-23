package com.litefm

import android.app.Activity
import android.graphics.*
import android.graphics.drawable.*

object Ui {
    fun mode(a: Activity) = a.getSharedPreferences("ui", 0).getInt("theme", 0) // 0 terang, 1 gelap, 2 gradient
    fun apply(a: Activity) = a.setTheme(
        if (mode(a) == 0) android.R.style.Theme_Material_Light_NoActionBar else android.R.style.Theme_Material_NoActionBar)
    fun next(a: Activity) {
        a.getSharedPreferences("ui", 0).edit().putInt("theme", (mode(a) + 1) % 3).apply(); a.recreate()
    }
    fun fg(a: Activity) = if (mode(a) == 0) 0xFF1B1B1F.toInt() else Color.WHITE
    fun bg(a: Activity): Drawable = when (mode(a)) {
        0 -> ColorDrawable(0xFFFAFAFC.toInt())
        1 -> ColorDrawable(0xFF121216.toInt())
        else -> GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF23155B.toInt(), 0xFF6A1B7A.toInt(), 0xFF0B5563.toInt()))
    }
}

/** Ikon digambar dengan Canvas: folder, atau lembar berwarna dengan label ekstensi. */
class FileIcon(private val dir: Boolean, ext: String, private val size: Int) : Drawable() {
    private val label = ext.take(4).uppercase()
    private val color = if (dir) 0xFFFFB300.toInt() else when (ext.lowercase()) {
        "jpg", "jpeg", "png", "gif", "webp" -> 0xFF26A69A
        "mp3", "wav", "ogg", "flac", "m4a" -> 0xFFAB47BC
        "mp4", "mkv", "webm", "avi" -> 0xFFEF5350
        "zip", "rar", "7z", "tar", "gz" -> 0xFF8D6E63
        "pdf" -> 0xFFE53935
        "apk" -> 0xFF43A047
        in EditorActivity.TEXT -> 0xFF1E88E5
        else -> 0xFF78909C
    }.toInt()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { setBounds(0, 0, size, size) }
    override fun draw(c: Canvas) {
        val s = size.toFloat(); p.color = color
        if (dir) {
            c.drawRoundRect(s * .08f, s * .16f, s * .5f, s * .4f, s * .08f, s * .08f, p)
            c.drawRoundRect(s * .08f, s * .28f, s * .92f, s * .84f, s * .1f, s * .1f, p)
        } else {
            c.drawRoundRect(s * .16f, s * .06f, s * .84f, s * .94f, s * .12f, s * .12f, p)
            p.color = Color.WHITE; p.textSize = s * .2f; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = true
            c.drawText(label, s / 2, s * .68f, p)
        }
    }
    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
