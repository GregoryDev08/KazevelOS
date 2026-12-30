package com.kazevel.air.data

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.kazevel.air.BuildConfig
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class AllowedNotifApp(
    val pkg: String,
    val label: String
)

/**
 * Escucha notificaciones del celular y las reenvía por Bluetooth SPP a Kazevel OS.
 * También cachea PendingIntent + RemoteInput en memoria para soportar respuestas rápidas
 * ("Voy manejando", "Ya llego", etc.) directamente desde la pantalla del radio.
 */
class PhoneNotificationListener : NotificationListenerService() {

    private data class ReplyTarget(
        val pendingIntent: PendingIntent,
        val remoteInputs: Array<RemoteInput>,
        val storedAtMs: Long
    )

    companion object {
        val KNOWN_APPS: List<AllowedNotifApp> = listOf(
            AllowedNotifApp("com.whatsapp", "WhatsApp"),
            AllowedNotifApp("com.whatsapp.w4b", "WhatsApp Business"),
            AllowedNotifApp("org.telegram.messenger", "Telegram"),
            AllowedNotifApp("com.google.android.apps.messaging", "Mensajes (SMS)"),
            AllowedNotifApp("com.android.mms", "Mensajes"),
            AllowedNotifApp("com.samsung.android.messaging", "Mensajes Samsung"),
            AllowedNotifApp("com.google.android.gm", "Gmail"),
            AllowedNotifApp("com.instagram.android", "Instagram"),
            AllowedNotifApp("com.facebook.orca", "Messenger"),
            AllowedNotifApp("com.android.dialer", "Llamadas"),
            AllowedNotifApp("com.google.android.dialer", "Teléfono Google"),
            AllowedNotifApp("com.samsung.android.dialer", "Teléfono Samsung")
        )

        val DEFAULT_ALLOWED_PKGS: Set<String> = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.samsung.android.messaging",
            "com.google.android.gm",
            "com.facebook.orca"
        )

        private val replyTargets = ConcurrentHashMap<String, ReplyTarget>()
        private val lastSentFingerprint = ConcurrentHashMap<String, Pair<String, Long>>()

        @Volatile
        private var instance: PhoneNotificationListener? = null
        private val rebindAsked = AtomicBoolean(false)
        private val lastRebindAt = AtomicLong(0L)

        val isConnected: Boolean get() = instance != null

        @Volatile
        var prefsSnapshot: UserPreferences = UserPreferences()

        fun isPermissionGranted(context: Context): Boolean {
            if (!BuildConfig.HAS_NOTIF_LISTENER) return false
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val target = ComponentName(context, PhoneNotificationListener::class.java).flattenToString()
            return flat.split(':').any { it.equals(target, ignoreCase = true) }
        }

        fun rebindIfNeeded(context: Context) {
            if (!BuildConfig.HAS_NOTIF_LISTENER || isConnected || !isPermissionGranted(context)) return
            if (!rebindAsked.compareAndSet(false, true)) return
            val app = context.applicationContext
            Handler(Looper.getMainLooper()).postDelayed({
                if (!isConnected) requestRebindSafe(app)
            }, 5_000L)
        }

        private fun requestRebindSafe(context: Context) {
            if (!BuildConfig.HAS_NOTIF_LISTENER || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
            val now = SystemClock.elapsedRealtime()
            val prev = lastRebindAt.get()
            if (prev != 0L && now - prev < 60_000L) return
            if (!lastRebindAt.compareAndSet(prev, now)) return
            runCatching {
                requestRebind(ComponentName(context, PhoneNotificationListener::class.java))
            }
        }

        fun sendQuickReply(context: Context, key: String, text: String): Pair<Boolean, String> {
            val target = replyTargets[key]
                ?: return false to "La notificación ya no permite responder"
            return try {
                val intent = Intent()
                val bundle = Bundle()
                for (ri in target.remoteInputs) {
                    bundle.putCharSequence(ri.resultKey, text)
                }
                RemoteInput.addResultsToIntent(target.remoteInputs, intent, bundle)
                target.pendingIntent.send(context, 0, intent)
                true to "Respuesta enviada"
            } catch (e: Exception) {
                false to "No se pudo responder: ${e.message ?: "error"}"
            }
        }

        fun dismissNotification(key: String): Boolean {
            val svc = instance ?: return false
            return try {
                svc.cancelNotification(key)
                replyTargets.remove(key)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) instance = null
        requestRebindSafe(this)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val prefs = prefsSnapshot
        if (!prefs.bridgeNotifications) return
        if (!SppClientManager.isConnected()) return

        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        if (prefs.bridgeAllowedApps.isNotEmpty() && pkg !in prefs.bridgeAllowedApps) return

        val notif = sbn.notification ?: return
        if ((notif.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notif.extras ?: return
        val title = (extras.getCharSequence(Notification.EXTRA_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE))
            ?.toString()?.trim().orEmpty()
        val rawText = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString()?.trim().orEmpty()
        if (title.isEmpty() && rawText.isEmpty()) return

        // Deduplicación de 2.5s (WhatsApp suele disparar doble evento al actualizar el grupo)
        val fp = "$pkg|$title|$rawText"
        val now = SystemClock.elapsedRealtime()
        val prev = lastSentFingerprint[sbn.key]
        if (prev != null && prev.first == fp && now - prev.second < 2500L) return
        lastSentFingerprint[sbn.key] = fp to now
        if (lastSentFingerprint.size > 60) {
            lastSentFingerprint.entries.removeIf { now - it.value.second > 60_000L }
        }

        // Buscar RemoteInput para respuestas rápidas
        val replyAction = notif.actions?.firstOrNull { act ->
            act.remoteInputs?.isNotEmpty() == true && act.actionIntent != null
        }
        val canReply = replyAction != null
        if (replyAction != null) {
            replyTargets[sbn.key] = ReplyTarget(
                pendingIntent = replyAction.actionIntent,
                remoteInputs = replyAction.remoteInputs,
                storedAtMs = now
            )
            if (replyTargets.size > 40) {
                replyTargets.entries.removeIf { now - it.value.storedAtMs > 30 * 60_000L }
            }
        }

        val appLabel = KNOWN_APPS.firstOrNull { it.pkg == pkg }?.label
            ?: runCatching {
                val ai = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(ai).toString()
            }.getOrDefault(pkg)

        val bodyToSend = if (prefs.bridgePrivacyMode) "" else rawText.take(280)

        val json = JSONObject()
            .put("type", "notification")
            .put("id", sbn.key)
            .put("pkg", pkg)
            .put("app", appLabel)
            .put("title", title.take(80))
            .put("text", bodyToSend)
            .put("time", sbn.postTime)
            .put("canReply", canReply)
            .put("privateMode", prefs.bridgePrivacyMode)
        SppClientManager.sendBridgeJson(json)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        replyTargets.remove(sbn.key)
        lastSentFingerprint.remove(sbn.key)
        if (!SppClientManager.isConnected()) return
        val json = JSONObject()
            .put("type", "notification_removed")
            .put("id", sbn.key)
        SppClientManager.sendBridgeJson(json)
    }
}
