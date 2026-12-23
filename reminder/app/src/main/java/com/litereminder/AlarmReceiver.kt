package com.litereminder

import android.app.*
import android.content.*

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val list = Store.load(c)
        val id = i.data?.lastPathSegment?.toIntOrNull()
        val nm = c.getSystemService(NotificationManager::class.java)
        if (id == null) { list.forEach { Store.schedule(c, it) }; return } // boot, ganti jam, update
        val item = list.find { it.id == id } ?: return
        if (i.action == "snooze") {
            val s = Item(Store.nextId(c), item.title, System.currentTimeMillis() + 600_000)
            list.add(s); Store.schedule(c, s); nm.cancel(id)
        } else {
            nm.createNotificationChannel(NotificationChannel("r", c.getString(R.string.app_name), NotificationManager.IMPORTANCE_HIGH))
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            nm.notify(id, Notification.Builder(c, "r").setSmallIcon(R.drawable.ic_bell).setContentTitle(item.title)
                .setContentIntent(open).setAutoCancel(true)
                .addAction(Notification.Action.Builder(null, c.getString(R.string.snooze), Store.pending(c, id, "snooze")).build())
                .build())
            if (item.every > 0) item.at = Store.next(item.at, item.every) else item.done = true
            Store.schedule(c, item)
        }
        Store.save(c, list)
    }
}
