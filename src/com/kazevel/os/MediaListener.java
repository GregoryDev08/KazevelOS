package com.kazevel.os;

import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Permite al launcher leer las sesiones multimedia activas (lo que suena) y la notificación
 * permanente de navegación de Waze / Google Maps (próxima maniobra y tiempo restante).
 * Incluye reconexión automática (requestRebind) con espera mínima de 60 s para radios
 * que desconectan el listener tras reposo o ahorro de energía.
 */
public class MediaListener extends NotificationListenerService {

    private static final long REBIND_GRACE_MS = 5_000L;
    private static final long REBIND_MIN_GAP_MS = 60_000L;

    private static volatile boolean connected;
    private static final AtomicBoolean rebindAsked = new AtomicBoolean(false);
    private static final AtomicLong lastRebindAt = new AtomicLong(0L);

    static boolean isConnected() {
        return connected;
    }

    static void rebindIfNeeded(Context c) {
        if (c == null || connected || !EditionCapabilities.hasNotifListener(c)) return;
        if (!rebindAsked.compareAndSet(false, true)) return;
        final Context app = c.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!connected) requestRebindSafe(app);
        }, REBIND_GRACE_MS);
    }

    private static void requestRebindSafe(Context c) {
        if (Build.VERSION.SDK_INT < 24 || !EditionCapabilities.hasNotifListener(c)) return;
        long now = SystemClock.elapsedRealtime();
        long prev = lastRebindAt.get();
        if (prev != 0L && now - prev < REBIND_MIN_GAP_MS) return;
        if (!lastRebindAt.compareAndSet(prev, now)) return;
        try {
            requestRebind(new ComponentName(c, MediaListener.class));
        } catch (Throwable ignored) { }
    }

    @Override
    public void onListenerConnected() {
        connected = true;
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification s : all) NavFeed.get().posted(s);
        } catch (RuntimeException ignored) { }
        try {
            NowPlaying.get(this).refreshSessions();
        } catch (Throwable ignored) { }
    }

    @Override
    public void onListenerDisconnected() {
        connected = false;
        requestRebindSafe(this);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        NavFeed.get().posted(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        NavFeed.get().removed(sbn);
    }
}
