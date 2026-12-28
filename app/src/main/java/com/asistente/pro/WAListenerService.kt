package com.asistente.pro

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

class WAListenerService : NotificationListenerService() {

    companion object {
        val incomingQueue = CopyOnWriteArrayList<JSONObject>()
        private val recentFirms = HashSet<String>()
    }

    private fun allowedPackages(): Set<String> {
        val prefs = getSharedPreferences("asistente_prefs", MODE_PRIVATE)
        return prefs.getStringSet("allowed_apps", null)
            ?: setOf("com.whatsapp", "com.whatsapp.w4b")
    }

    private fun allowedContacts(): List<String> {
        val prefs = getSharedPreferences("asistente_prefs", MODE_PRIVATE)
        val raw = prefs.getString("allowed_contacts", "") ?: ""
        return raw.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (!allowedPackages().contains(pkg)) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        if (title.isEmpty()) return
        if (title.equals("WhatsApp", ignoreCase = true) || title.equals("Telegram", ignoreCase = true)) return

        val contacts = allowedContacts()
        if (contacts.isNotEmpty() && contacts.none { title.lowercase().contains(it) }) return

        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()

        val mensajes = mutableListOf<String>()
        if (!lines.isNullOrEmpty()) {
            for (l in lines) {
                val s = l?.toString()?.trim().orEmpty()
                if (s.isNotEmpty()) mensajes.add(s)
            }
        } else {
            val body = bigText ?: normalText ?: ""
            if (body.isNotEmpty()) mensajes.add(body)
        }

        for (raw in mensajes) {
            val text = raw.removePrefix("$title:").trim()
            if (text.isEmpty()) continue

            val firma = "${sbn.key}|$pkg|$text"
            if (recentFirms.contains(firma)) continue
            recentFirms.add(firma)
            if (recentFirms.size > 300) {
                val first = recentFirms.first()
                recentFirms.remove(first)
            }

            val item = JSONObject()
                .put("id", System.currentTimeMillis())
                .put("from", title)
                .put("text", text)
                .put("package", pkg)
                .put("time", System.currentTimeMillis())

            incomingQueue.add(item)
            if (incomingQueue.size > 50) incomingQueue.removeAt(0)

            guardarEnArchivo(item)
        }
    }

    private fun guardarEnArchivo(item: JSONObject) {
        try {
            val file = File(filesDir, "inbox.json")
            val arr = if (file.exists()) JSONArray(file.readText()) else JSONArray()
            arr.put(item)
            while (arr.length() > 100) arr.remove(0)
            file.writeText(arr.toString())
        } catch (_: Exception) {
        }
    }
}
