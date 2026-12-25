package com.litemaps

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.*
import android.location.*
import android.net.Uri
import android.os.*
import android.util.Xml
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.json.JSONArray
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs

class MainActivity : Activity(), LocationListener {
    private lateinit var map: MapView
    private lateinit var status: TextView
    private var mode = 0 // 0 terang, 1 gelap, 2 gradient
    private var dms = false
    private var lastGps = 0L
    private val prefs by lazy { getSharedPreferences("maps", 0) }
    private val manager by lazy { getSystemService(LocationManager::class.java) }
    private val mbtiles by lazy { File(filesDir, "offline.mbtiles") }
    private val gpx by lazy { File(filesDir, "track.gpx") }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(state: Bundle?) {
        mode = prefs.getInt("theme", 0); dms = prefs.getBoolean("dms", false)
        setTheme(if (mode == 0) android.R.style.Theme_Material_Light_NoActionBar else android.R.style.Theme_Material_NoActionBar)
        super.onCreate(state)
        val fg = if (mode == 0) 0xFF1B1B1F.toInt() else Color.WHITE
        fun bar(): Drawable = if (mode == 2) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xFF23155B.toInt(), 0xFF6A1B7A.toInt(), 0xFF0B5563.toInt()))
        else ColorDrawable(if (mode == 0) 0xFFF6F4FB.toInt() else 0xFF16161C.toInt())

        map = MapView(this)
        map.dark(mode == 1)
        map.cx = prefs.getFloat("x", 0.825f).toDouble()
        map.cy = prefs.getFloat("y", 0.51f).toDouble()
        map.zoom = prefs.getFloat("z", 5f).toDouble()
        map.places = prefs.getString("places", "")!!.split("\n").mapNotNull {
            val p = it.split("|", limit = 3)
            if (p.size == 3) Place(p[0].toDouble(), p[1].toDouble(), p[2]) else null
        }.toMutableList()
        if (mbtiles.exists()) map.useOffline(mbtiles)
        if (gpx.exists()) map.track = parseGpx(gpx)

        val search = EditText(this).apply {
            setHint(R.string.search); isSingleLine = true; setTextColor(fg); imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { v, _, _ -> find(v.text.toString().trim()); true }
        }
        status = TextView(this).apply { setTextColor(fg); textSize = 12f; setPadding(dp(12), 0, dp(12), dp(4)) }
        map.onMoved = { update() }
        map.onHold = { lat, lon -> addPlace(lat, lon) }
        map.onPlace = { showPlace(it) }

        val buttons = LinearLayout(this).apply { background = bar() }
        fun button(label: String, action: () -> Unit) = buttons.addView(
            Button(this, null, android.R.attr.borderlessButtonStyle).apply {
                text = label; textSize = 20f; setTextColor(fg); setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, dp(56), 1f))
        button("📍") { locate() }
        button("➕") { map.zoomBy(1.0) }
        button("➖") { map.zoomBy(-1.0) }
        button("⭐") { listPlaces() }
        button("🎨") { prefs.edit().putInt("theme", (mode + 1) % 3).apply(); recreate() }
        button("⋮") { menu() }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; background = bar(); addView(search, -1, -2); addView(status)
            })
            addView(map, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(buttons)
        })
        update()
    }

    private fun coord(value: Double, positive: String, negative: String): String {
        if (!dms) return String.format(Locale.US, "%.5f", value)
        val total = Math.round(abs(value) * 3600)
        return "${total / 3600}°${total / 60 % 60}′${total % 60}″${if (value >= 0) positive else negative}"
    }
    private fun update() {
        val here = map.me
        val lat = here?.latitude ?: map.latOf(map.cy)
        val lon = here?.longitude ?: map.lonOf(map.cx)
        var text = coord(lat, "N", "S") + ", " + coord(lon, "E", "W")
        if (here != null) text = "● $text  ±${here.accuracy.toInt()} m  ${(here.speed * 3.6f).toInt()} km/h"
        status.text = text
    }

    private fun allowed() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    private fun listen() {
        if (!allowed()) return
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try { manager.requestLocationUpdates(provider, 1000L, 1f, this) } catch (e: Exception) { }
        }
    }
    private fun locate() {
        if (!allowed()) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
            return
        }
        if (!manager.isLocationEnabled) toast(R.string.gps_off)
        map.follow = true; listen()
        map.me?.let { map.moveTo(it.latitude, it.longitude, maxOf(map.zoom, 16.0)) }
    }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { if (allowed()) locate() }
    override fun onLocationChanged(location: Location) {
        if (location.provider == LocationManager.GPS_PROVIDER) lastGps = SystemClock.elapsedRealtime()
        else if (lastGps > 0 && SystemClock.elapsedRealtime() - lastGps < 10_000) return
        val first = map.me == null
        map.me = location
        if (map.follow) map.moveTo(location.latitude, location.longitude, if (first) maxOf(map.zoom, 16.0) else map.zoom)
        map.invalidate(); update()
    }
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onResume() { super.onResume(); listen() }
    override fun onPause() {
        manager.removeUpdates(this)
        prefs.edit().putFloat("x", map.cx.toFloat()).putFloat("y", map.cy.toFloat()).putFloat("z", map.zoom.toFloat()).apply()
        super.onPause()
    }
    override fun onDestroy() { map.close(); super.onDestroy() }

    private fun toast(id: Int) = Toast.makeText(this, id, Toast.LENGTH_SHORT).show()
    private fun savePlaces() {
        prefs.edit().putString("places", map.places.joinToString("\n") { "${it.lat}|${it.lon}|${it.name}" }).apply()
        map.invalidate()
    }
    private fun addPlace(lat: Double, lon: Double) {
        val input = EditText(this).apply { setHint(R.string.name); isSingleLine = true }
        AlertDialog.Builder(this).setTitle(R.string.name).setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = input.text.toString().replace("\n", " ").trim().ifEmpty { "${map.places.size + 1}" }
                map.places.add(Place(lat, lon, name)); savePlaces()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }
    private fun showPlace(p: Place) {
        AlertDialog.Builder(this).setTitle(p.name).setMessage(coord(p.lat, "N", "S") + ", " + coord(p.lon, "E", "W"))
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.delete) { _, _ -> map.places.remove(p); savePlaces() }.show()
    }
    private fun listPlaces() {
        if (map.places.isEmpty()) return toast(R.string.empty)
        AlertDialog.Builder(this).setItems(map.places.map { it.name }.toTypedArray()) { _, i ->
            val p = map.places[i]
            map.follow = false; map.moveTo(p.lat, p.lon, 16.0); showPlace(p)
        }.show()
    }

    private fun find(query: String) {
        if (query.isEmpty()) return
        Thread {
            val found = try {
                val c = URL("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=8&q=" + Uri.encode(query) +
                    "&accept-language=" + Locale.getDefault().toLanguageTag()).openConnection() as HttpURLConnection
                c.setRequestProperty("User-Agent", AGENT); c.connectTimeout = 8000; c.readTimeout = 8000
                val a = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
                List(a.length()) { a.getJSONObject(it).let { o ->
                    Place(o.getString("lat").toDouble(), o.getString("lon").toDouble(), o.getString("display_name")) } }
            } catch (e: Exception) { null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (found == null) toast(R.string.failed)
                else if (found.isEmpty()) toast(R.string.empty)
                else AlertDialog.Builder(this).setItems(found.map { it.name }.toTypedArray()) { _, i ->
                    map.follow = false; map.moveTo(found[i].lat, found[i].lon, 15.0)
                }.show()
            }
        }.start()
    }

    private fun menu() {
        val items = listOf(R.string.offline, R.string.gpx, R.string.export, R.string.format, R.string.remove_offline)
        AlertDialog.Builder(this).setItems(items.map { getString(it) }.toTypedArray()) { _, i ->
            when (items[i]) {
                R.string.offline -> pick(2)
                R.string.gpx -> pick(3)
                R.string.export -> startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("application/gpx+xml")
                    .putExtra(Intent.EXTRA_TITLE, "places.gpx"), 4)
                R.string.format -> { dms = !dms; prefs.edit().putBoolean("dms", dms).apply(); update() }
                R.string.remove_offline -> { mbtiles.delete(); gpx.delete(); map.track = emptyList(); map.useOffline(mbtiles); map.clearTiles() }
            }
        }.show()
    }
    private fun pick(code: Int) = startActivityForResult(
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), code)

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (result != RESULT_OK) return
        Thread {
            val ok = try {
                if (code == 4) {
                    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    val body = map.places.joinToString("") { "<wpt lat=\"${it.lat}\" lon=\"${it.lon}\"><name>${esc(it.name)}</name></wpt>\n" }
                    contentResolver.openOutputStream(uri, "wt")!!.use {
                        it.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"LiteMaps\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n$body</gpx>\n".toByteArray())
                    }
                } else {
                    val temp = File(filesDir, "import.tmp")
                    contentResolver.openInputStream(uri)!!.use { from -> temp.outputStream().use { from.copyTo(it) } }
                    if (code == 3) require(parseGpx(temp).isNotEmpty())
                    require(temp.renameTo(if (code == 2) mbtiles else gpx))
                }
                true
            } catch (e: Exception) { false }
            runOnUiThread {
                var good = ok
                if (ok && code == 2) good = map.useOffline(mbtiles)
                if (ok && code == 3) {
                    map.track = parseGpx(gpx)
                    map.follow = false
                    map.track.firstOrNull()?.let { map.moveTo(it.lat, it.lon, 14.0) }
                }
                toast(if (good) R.string.done else R.string.bad_file)
            }
        }.start()
    }

    private fun parseGpx(file: File): List<Place> = try {
        file.inputStream().use { stream ->
            val xml = Xml.newPullParser()
            xml.setInput(stream, null)
            val points = mutableListOf<Place>()
            while (xml.next() != XmlPullParser.END_DOCUMENT && points.size < 20_000) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name in listOf("trkpt", "rtept", "wpt")) {
                    val lat = xml.getAttributeValue(null, "lat")?.toDoubleOrNull()
                    val lon = xml.getAttributeValue(null, "lon")?.toDoubleOrNull()
                    if (lat != null && lon != null) points.add(Place(lat, lon, ""))
                }
            }
            points
        }
    } catch (e: Exception) { emptyList() }
}
