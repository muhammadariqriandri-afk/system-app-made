package com.litereminder

import android.app.*
import android.content.*
import android.net.Uri
import org.json.*
import java.time.*

data class Item(val id: Int, var title: String, var at: Long, var every: Int = 0, var done: Boolean = false)

object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("data", 0)
    fun load(c: Context): MutableList<Item> {
        val a = JSONArray(prefs(c).getString("items", "[]")!!)
        return MutableList(a.length()) { i -> a.getJSONObject(i).let {
            Item(it.getInt("id"), it.getString("title"), it.getLong("at"), it.getInt("every"), it.getBoolean("done")) } }
    }
    fun save(c: Context, list: List<Item>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("title", it.title).put("at", it.at).put("every", it.every).put("done", it.done)) }
        prefs(c).edit().putString("items", a.toString()).apply()
    }
    fun nextId(c: Context): Int {
        val n = prefs(c).getInt("next", 1); prefs(c).edit().putInt("next", n + 1).apply(); return n
    }
    fun pending(c: Context, id: Int, action: String): PendingIntent = PendingIntent.getBroadcast(c, 0,
        Intent(c, AlarmReceiver::class.java).setAction(action).setData(Uri.parse("r://item/$id")),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun schedule(c: Context, item: Item) {
        val am = c.getSystemService(AlarmManager::class.java)
        val p = pending(c, item.id, "fire")
        am.cancel(p)
        if (item.done) return
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.at, p)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.at, p)
    }
    /** Jadwal berulang berikutnya, mengikuti jam lokal. */
    fun next(at: Long, days: Int): Long {
        var t = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        while (t.toInstant().toEpochMilli() <= System.currentTimeMillis()) t = t.plusDays(days.toLong())
        return t.toInstant().toEpochMilli()
    }
}
