package com.litereminder

import android.app.*
import android.graphics.Color
import android.graphics.drawable.*
import android.os.*
import android.text.format.DateFormat
import android.view.*
import android.widget.*
import java.time.*

class MainActivity : Activity() {
    private lateinit var box: LinearLayout
    private var mode = 0 // 0 terang, 1 gelap, 2 gradient
    private val fg get() = if (mode == 0) 0xFF1B1B1F.toInt() else Color.WHITE
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(18).toFloat() }

    override fun onCreate(state: Bundle?) {
        mode = getSharedPreferences("ui", 0).getInt("theme", 0)
        setTheme(if (mode == 0) android.R.style.Theme_Material_Light_NoActionBar else android.R.style.Theme_Material_NoActionBar)
        super.onCreate(state)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)

        val input = EditText(this).apply { id = 1; setHint(R.string.hint); setTextColor(fg) }
        fun chip(text: String, action: () -> Unit) = Button(this).apply {
            this.text = text; isAllCaps = false; setTextColor(Color.WHITE); background = round(0xFF6750A4.toInt())
            setOnClickListener { action() }
        }
        fun title() = input.text.toString().trim().ifEmpty { getString(R.string.app_name) }
        fun quick(time: LocalDateTime) { add(title(), time, 0); input.setText("") }
        val chips = LinearLayout(this).apply {
            val all = listOf(
                chip("⚡") {
                    val text = input.text.toString().trim()
                    if (text.isNotEmpty()) {
                        val r = QuickParser.parse(text)
                        val t = r.time
                        if (t != null) { add(r.title, t, r.every); input.setText("") }
                        else pick(r.title, r.every) { input.setText("") }
                    }
                },
                chip("+10m") { quick(LocalDateTime.now().plusMinutes(10)) },
                chip("+1h") { quick(LocalDateTime.now().plusHours(1)) },
                chip("📅") { pick(title(), 0) { input.setText("") } },
                chip("🎨") {
                    getSharedPreferences("ui", 0).edit().putInt("theme", (mode + 1) % 3).apply(); recreate()
                })
            all.forEach { addView(it, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(4), dp(8), dp(4), dp(8)) }) }
        }
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(14), dp(14), 0)
            background = if (mode == 2) GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF23155B.toInt(), 0xFF6A1B7A.toInt(), 0xFF0B5563.toInt()))
            else ColorDrawable(if (mode == 0) 0xFFF6F4FB.toInt() else 0xFF121216.toInt())
            addView(input); addView(chips)
            addView(ScrollView(context).apply { addView(box) }, LinearLayout.LayoutParams(-1, 0, 1f))
        })
    }

    override fun onResume() { super.onResume(); render() }

    private fun add(title: String, time: LocalDateTime, every: Int, id: Int? = null) {
        var at = time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (every > 0 && at <= System.currentTimeMillis()) at = Store.next(at, every)
        val list = Store.load(this)
        val item = Item(id ?: Store.nextId(this), title, at, every)
        list.removeAll { it.id == item.id }
        list.add(item); Store.save(this, list); Store.schedule(this, item); render()
    }

    private fun pick(title: String, every: Int, id: Int? = null, after: () -> Unit) {
        val now = LocalDateTime.now().plusMinutes(5)
        DatePickerDialog(this, { _, y, m, d ->
            TimePickerDialog(this, { _, h, min ->
                val t = LocalDateTime.of(y, m + 1, d, h, min)
                val names = arrayOf(getString(R.string.once), getString(R.string.daily), getString(R.string.weekly))
                val days = intArrayOf(0, 1, 7)
                if (every == 0 && t.isAfter(LocalDateTime.now()))
                    AlertDialog.Builder(this).setTitle(title).setItems(names) { _, i -> add(title, t, days[i], id); after() }.show()
                else if (every > 0 || t.isAfter(LocalDateTime.now())) { add(title, t, every, id); after() }
                else Toast.makeText(this, R.string.past, Toast.LENGTH_SHORT).show()
            }, now.hour, now.minute, DateFormat.is24HourFormat(this)).show()
        }, now.year, now.monthValue - 1, now.dayOfMonth).show()
    }

    private fun render() {
        box.removeAllViews()
        val list = Store.load(this).sortedWith(compareBy<Item>({ it.done }, { it.at }))
        fun label(text: String) = TextView(this).apply {
            this.text = text; textSize = 16f; setTextColor(fg); setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        if (list.isEmpty()) box.addView(label(getString(R.string.empty)))
        for (item in list) {
            val time = DateFormat.getMediumDateFormat(this).format(item.at) + " " + DateFormat.getTimeFormat(this).format(item.at)
            val mark = if (item.done) "✅" else if (item.every > 0) "🔁" else "⏰"
            val card = label("$mark  ${item.title}\n$time").apply {
                background = round(if (mode == 0) Color.WHITE else 0x33FFFFFF)
                alpha = if (item.done) .5f else 1f
                setOnClickListener { edit(item) }
            }
            box.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
    }

    private fun edit(item: Item) {
        val field = EditText(this).apply { setText(item.title) }
        AlertDialog.Builder(this).setView(field)
            .setPositiveButton("📅") { _, _ ->
                pick(field.text.toString().trim().ifEmpty { item.title }, item.every, item.id) {} }
            .setNeutralButton(R.string.delete) { _, _ ->
                val list = Store.load(this)
                list.removeAll { it.id == item.id }
                Store.save(this, list)
                item.done = true; Store.schedule(this, item) // membatalkan alarm
                getSystemService(NotificationManager::class.java).cancel(item.id)
                render()
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
}
