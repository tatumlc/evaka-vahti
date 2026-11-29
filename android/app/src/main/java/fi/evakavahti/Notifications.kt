// Copyright (c) 2026 Tatu Satoniitty. SPDX-License-Identifier: MIT
package fi.evakavahti

import android.app.*
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.util.UUID

internal const val lockscreenVisibilityForNotices = NotificationCompat.VISIBILITY_SECRET

internal data class NotificationText(val title: String, val collapsed: String, val expanded: String)

internal fun Notice.notificationText(detailed: Boolean): NotificationText {
    if (watch == Watch.ATTEND) {
        val times = detail.substringAfter('\n')
        val ordinaryVisit = !detail.substringBefore('\n').contains('–') && !times.contains(" – ")
        return NotificationText(title, times.replace("\n", " · "), if (ordinaryVisit) times else detail)
    }
    if (watch == Watch.CARE || watch == Watch.NIGHT) {
        val lines = detail.lines()
        // Keep the latest time visible even on a narrow, collapsed notification.
        val preview = (lines.drop(1).asReversed() + lines.first()).joinToString(" · ")
        return NotificationText(title, preview, detail)
    }
    val body = if (detailed) detail else "Tarkemmat tiedot sovelluksen tapahtumahistoriassa."
    return NotificationText("eVaka-vahti: $title", body, body)
}

class Notices(private val context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java)
    private fun channel(watch: Watch, reply: Boolean) = if (reply) "replies" else watch.name
    fun create() {
        for ((id,name) in Watch.entries.map { it.name to it.label } + ("replies" to "Vastaukset omiin viesteihin")) {
            val importance = if (id == "replies") NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
            manager.createNotificationChannel(NotificationChannel(id,name,importance).apply { lockscreenVisibility = lockscreenVisibilityForNotices })
        }
    }
    fun cancel(w: Watch) {
        manager.activeNotifications.filter { it.tag?.startsWith(w.name + "/") == true }.forEach { manager.cancel(it.tag,it.id) }
    }
    fun post(n: Notice, detailed: Boolean) {
        val id = channel(n.watch,n.reply)
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(id)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val text = n.notificationText(detailed)
        val intent = PendingIntent.getActivity(context, 1, Intent(context,MainActivity::class.java)
            .putExtra("history",true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val builder = NotificationCompat.Builder(context,id).setSmallIcon(R.drawable.status)
            .setShowWhen(false)
            .setContentTitle(text.title).setContentText(text.collapsed)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text.expanded))
            .setVisibility(lockscreenVisibilityForNotices).setLocalOnly(true)
            .setContentIntent(intent).setAutoCancel(true)
        try { manager.notify(n.watch.name + "/" + UUID.randomUUID(), 1, builder.build()) } catch (_: SecurityException) { /* Permission changed */ }
    }
}
