package com.litemaps

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.*
import android.location.Location
import android.util.LruCache
import android.view.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.*

const val AGENT = "LiteMaps/1.0 (https://github.com/muhammadariqriandri-afk/system-app-made)"

data class Place(val lat: Double, val lon: Double, val name: String)

/** Peta ubin ringan tanpa library: online (OpenStreetMap), cache, dan MBTiles offline. */
class MapView(context: Context) : View(context) {
    var cx = 0.5
    var cy = 0.5
    var zoom = 4.0
    var follow = false
    var me: Location? = null
    var places = mutableListOf<Place>()
    var track = listOf<Place>()
    var onHold: (Double, Double) -> Unit = { _, _ -> }
    var onPlace: (Place) -> Unit = {}
    var onMoved: () -> Unit = {}

    private val density = resources.displayMetrics.density
    private val unit = 256.0 * max(1f, density * 0.6f)
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8192).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val pool = Executors.newFixedThreadPool(2)
    private val pending: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val failed = ConcurrentHashMap<String, Long>()
    private val folder = File(context.filesDir, "tiles")
    private var offline: SQLiteDatabase? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun dark(on: Boolean) {
        tilePaint.colorFilter = if (!on) null else ColorMatrixColorFilter(floatArrayOf(
            -0.85f, 0f, 0f, 0f, 235f, 0f, -0.85f, 0f, 0f, 235f, 0f, 0f, -0.85f, 0f, 245f, 0f, 0f, 0f, 1f, 0f))
    }
    fun useOffline(file: File): Boolean {
        offline?.close(); offline = null; cache.evictAll()
        if (!file.exists()) { invalidate(); return false }
        offline = try {
            val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
            val ok = db.rawQuery("SELECT tile_data FROM tiles LIMIT 1", null).use {
                it.moveToFirst() && it.getBlob(0).let { b -> BitmapFactory.decodeByteArray(b, 0, b.size) != null }
            }
            if (ok) db else { db.close(); null }
        } catch (e: Exception) { null }
        invalidate()
        return offline != null
    }
    fun clearTiles() { folder.deleteRecursively(); cache.evictAll(); invalidate() }
    fun close() { pool.shutdownNow() }

    private fun worldSize() = unit * 2.0.pow(zoom)
    fun moveTo(lat: Double, lon: Double, z: Double = zoom) {
        cx = (lon + 180) / 360
        val s = sin(Math.toRadians(lat.coerceIn(-85.05, 85.05)))
        cy = 0.5 - ln((1 + s) / (1 - s)) / (4 * PI)
        zoom = z
        invalidate(); onMoved()
    }
    fun latOf(y: Double) = Math.toDegrees(atan(sinh(PI * (1 - 2 * y))))
    fun lonOf(x: Double) = x * 360 - 180
    private fun screen(lat: Double, lon: Double): PointF {
        val x = (lon + 180) / 360
        val s = sin(Math.toRadians(lat.coerceIn(-85.05, 85.05)))
        val y = 0.5 - ln((1 + s) / (1 - s)) / (4 * PI)
        return PointF(((x - cx) * worldSize() + width / 2).toFloat(), ((y - cy) * worldSize() + height / 2).toFloat())
    }

    private fun read(z: Int, x: Int, y: Int): Bitmap? {
        val db = offline
        if (db != null) try {
            val args = arrayOf("$z", "$x", "${(1 shl z) - 1 - y}")
            db.rawQuery("SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=?", args).use {
                if (it.moveToFirst()) { val b = it.getBlob(0); return BitmapFactory.decodeByteArray(b, 0, b.size) }
            }
        } catch (e: Exception) { }
        val file = File(folder, "$z/$x/$y.png")
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < 7 * 86_400_000L
        if (!fresh) try {
            val c = URL("https://tile.openstreetmap.org/$z/$x/$y.png").openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", AGENT); c.connectTimeout = 8000; c.readTimeout = 8000
            if (c.responseCode == 200) {
                val bytes = c.inputStream.use { it.readBytes() }
                file.parentFile?.mkdirs(); file.writeBytes(bytes)
            }
            c.disconnect()
        } catch (e: Exception) { }
        return if (file.exists()) BitmapFactory.decodeFile(file.path) else null
    }

    private fun request(key: String, z: Int, x: Int, y: Int) {
        if (System.currentTimeMillis() - (failed[key] ?: 0L) < 15_000 || !pending.add(key)) return
        pool.execute {
            val bitmap = try { read(z, x, y) } catch (e: Exception) { null }
            if (bitmap != null) cache.put(key, bitmap) else failed[key] = System.currentTimeMillis()
            pending.remove(key)
            postInvalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.LTGRAY, PorterDuff.Mode.SRC)
        val z = floor(zoom).toInt().coerceIn(0, 19)
        val n = 1 shl z
        val size = worldSize() / n
        val left = cx * n - width / 2 / size
        val top = cy * n - height / 2 / size
        for (tx in floor(left).toInt()..floor(left + width / size).toInt()) {
            for (ty in floor(top).toInt()..floor(top + height / size).toInt()) {
                if (ty < 0 || ty >= n) continue
                val x = Math.floorMod(tx, n)
                val dst = RectF(((tx - left) * size).toFloat(), ((ty - top) * size).toFloat(),
                    ((tx - left + 1) * size).toFloat() + 1, ((ty - top + 1) * size).toFloat() + 1)
                val key = "$z/$x/$ty"
                val bitmap = cache.get(key)
                if (bitmap != null) canvas.drawBitmap(bitmap, null, dst, tilePaint)
                else {
                    request(key, z, x, ty)
                    // Sementara memuat (atau offline), perbesar ubin induk yang sudah ada.
                    for (up in 1..min(z, 4)) {
                        val parent = cache.get("${z - up}/${x shr up}/${ty shr up}") ?: continue
                        val part = parent.width shr up
                        val sx = (x and ((1 shl up) - 1)) * part
                        val sy = (ty and ((1 shl up) - 1)) * part
                        canvas.drawBitmap(parent, Rect(sx, sy, sx + part, sy + part), dst, tilePaint)
                        break
                    }
                }
            }
        }
        if (track.size > 1) {
            val path = Path()
            track.forEachIndexed { i, p ->
                val s = screen(p.lat, p.lon)
                if (i == 0) path.moveTo(s.x, s.y) else path.lineTo(s.x, s.y)
            }
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 5 * density; paint.color = 0xCC6750A4.toInt()
            canvas.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL
        for (p in places) {
            val s = screen(p.lat, p.lon)
            paint.color = 0xFFE53935.toInt()
            canvas.drawCircle(s.x, s.y - 18 * density, 10 * density, paint)
            paint.strokeWidth = 3 * density
            canvas.drawLine(s.x, s.y - 12 * density, s.x, s.y, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(s.x, s.y - 18 * density, 4 * density, paint)
        }
        me?.let {
            val s = screen(it.latitude, it.longitude)
            val metersPerPixel = 40_075_016.7 * cos(Math.toRadians(it.latitude)) / worldSize()
            paint.color = 0x331E88E5
            canvas.drawCircle(s.x, s.y, (it.accuracy / metersPerPixel).toFloat(), paint)
            paint.color = Color.WHITE; canvas.drawCircle(s.x, s.y, 10 * density, paint)
            paint.color = 0xFF1E88E5.toInt(); canvas.drawCircle(s.x, s.y, 7 * density, paint)
        }
        val credit = "© OpenStreetMap contributors"
        paint.textSize = 11 * density
        paint.color = 0xCCFFFFFF.toInt()
        canvas.drawRect(0f, height - 18 * density, paint.measureText(credit) + 10 * density, height.toFloat(), paint)
        paint.color = Color.BLACK
        canvas.drawText(credit, 5 * density, height - 5 * density, paint)
    }

    fun zoomBy(delta: Double, fx: Float = width / 2f, fy: Float = height / 2f) {
        val before = worldSize()
        val next = (zoom + delta).coerceIn(2.0, 19.0)
        zoom = next
        val shift = 1 / before - 1 / worldSize()
        cx += (fx - width / 2) * shift
        cy = (cy + (fy - height / 2) * shift).coerceIn(0.0, 1.0)
        invalidate(); onMoved()
    }

    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoomBy(ln(d.scaleFactor.toDouble()) / ln(2.0), d.focusX, d.focusY); return true
        }
    })
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            follow = false
            cx = (cx + distanceX / worldSize()).mod(1.0)
            cy = (cy + distanceY / worldSize()).coerceIn(0.0, 1.0)
            invalidate(); onMoved(); return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean { zoomBy(1.0, e.x, e.y); return true }
        override fun onLongPress(e: MotionEvent) {
            val x = cx + (e.x - width / 2) / worldSize()
            val y = cy + (e.y - height / 2) / worldSize()
            onHold(latOf(y), lonOf(x.mod(1.0)))
        }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            places.firstOrNull {
                val s = screen(it.lat, it.lon)
                hypot(e.x - s.x, e.y - (s.y - 14 * density)) < 24 * density
            }?.let(onPlace)
            return true
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        pinch.onTouchEvent(event)
        if (!pinch.isInProgress) gestures.onTouchEvent(event)
        return true
    }
}
