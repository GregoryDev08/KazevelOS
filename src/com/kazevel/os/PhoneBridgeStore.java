package com.kazevel.os;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Almacén en memoria del puente Celular -> Radio (estado de batería/red/reloj y notificaciones).
 * Notifica a TopStatusBar, NotificationBanner y PhoneHubDialog en el hilo principal.
 */
final class PhoneBridgeStore {

    static final int MAX_NOTIFS = 30;
    static final String[] QUICK_REPLIES = {
            "Voy manejando",
            "Llego en 10 min",
            "Te llamo luego"
    };

    static final class PhoneState {
        final int battery;
        final boolean charging;
        final String net;
        final String operator;
        final String name;
        final long phoneTimeMs;
        final String tzId;
        final boolean torchOn;
        final boolean dndOn;
        final String ringerMode;
        final boolean wifiOn;
        final boolean mobileDataOn;
        final boolean hotspotOn;
        final boolean airplaneOn;
        final boolean btOn;
        final boolean nfcOn;
        final boolean locationOn;
        final boolean autoSyncOn;
        final boolean batterySaverOn;
        final boolean autoRotateOn;
        final boolean darkModeOn;
        final int brightnessPct;
        final int mediaVolPct;
        final int hotspotClients;
        final long receivedAtMs;

        PhoneState(int battery, boolean charging, String net, String operator, String name,
                   long phoneTimeMs, String tzId, boolean torchOn, boolean dndOn, String ringerMode,
                   boolean wifiOn, boolean mobileDataOn, boolean hotspotOn, boolean airplaneOn,
                   boolean btOn, boolean nfcOn, boolean locationOn, boolean autoSyncOn,
                   boolean batterySaverOn, boolean autoRotateOn, boolean darkModeOn,
                   int brightnessPct, int mediaVolPct, int hotspotClients) {
            this.battery = battery;
            this.charging = charging;
            this.net = net == null ? "" : net;
            this.operator = operator == null ? "" : operator;
            this.name = (name == null || name.isEmpty()) ? "Celular" : name;
            this.phoneTimeMs = phoneTimeMs;
            this.tzId = tzId == null ? "" : tzId;
            this.torchOn = torchOn;
            this.dndOn = dndOn;
            this.ringerMode = (ringerMode == null || ringerMode.isEmpty()) ? "NORMAL" : ringerMode;
            this.wifiOn = wifiOn;
            this.mobileDataOn = mobileDataOn;
            this.hotspotOn = hotspotOn;
            this.airplaneOn = airplaneOn;
            this.btOn = btOn;
            this.nfcOn = nfcOn;
            this.locationOn = locationOn;
            this.autoSyncOn = autoSyncOn;
            this.batterySaverOn = batterySaverOn;
            this.autoRotateOn = autoRotateOn;
            this.darkModeOn = darkModeOn;
            this.brightnessPct = brightnessPct;
            this.mediaVolPct = mediaVolPct;
            this.hotspotClients = hotspotClients;
            this.receivedAtMs = System.currentTimeMillis();
        }
    }

    static final class CallInfo {
        final String state; // RINGING, OFFHOOK, IDLE
        final String number;
        final String name;
        final long updatedMs;

        CallInfo(String state, String number, String name) {
            this.state = state == null ? "IDLE" : state;
            this.number = number == null ? "" : number;
            this.name = name == null ? "" : name;
            this.updatedMs = System.currentTimeMillis();
        }

        boolean isActive() {
            return "RINGING".equalsIgnoreCase(state) || "OFFHOOK".equalsIgnoreCase(state);
        }
    }

    static final class PhoneNotif {
        final String id;
        final String pkg;
        final String app;
        final String title;
        final String text;
        final long timeMs;
        final boolean canReply;
        final boolean privateMode;
        boolean read;

        PhoneNotif(String id, String pkg, String app, String title, String text,
                   long timeMs, boolean canReply, boolean privateMode) {
            this.id = id;
            this.pkg = pkg == null ? "" : pkg;
            this.app = (app == null || app.isEmpty()) ? "App" : app;
            this.title = title == null ? "" : title;
            this.text = text == null ? "" : text;
            this.timeMs = timeMs > 0 ? timeMs : System.currentTimeMillis();
            this.canReply = canReply;
            this.privateMode = privateMode;
        }
    }

    interface Listener {
        void onBridgeStateChanged();
        void onNewNotification(PhoneNotif notif);
    }

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private static final List<PhoneNotif> notifs = new ArrayList<>();
    private static volatile PhoneState state;
    private static volatile CallInfo activeCall;
    private static volatile boolean findingPhone;

    private PhoneBridgeStore() { }

    static void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    static void removeListener(Listener l) {
        listeners.remove(l);
    }

    static PhoneState state() {
        return state;
    }

    static CallInfo activeCall() {
        CallInfo c = activeCall;
        return (c != null && c.isActive()) ? c : null;
    }

    static void handleCallState(String callState, String number, String name) {
        if ("IDLE".equalsIgnoreCase(callState) || callState == null || callState.isEmpty()) {
            activeCall = null;
        } else {
            activeCall = new CallInfo(callState.toUpperCase(java.util.Locale.ROOT), number, name);
        }
        notifyState();
    }

    static boolean isFindingPhone() {
        return findingPhone;
    }

    static void setFindingPhone(boolean ringing) {
        findingPhone = ringing;
        notifyState();
    }

    static synchronized List<PhoneNotif> snapshotNotifs() {
        return new ArrayList<>(notifs);
    }

    static synchronized int unreadCount() {
        int c = 0;
        for (PhoneNotif n : notifs) if (!n.read) c++;
        return c;
    }

    static synchronized void markAllRead() {
        for (PhoneNotif n : notifs) n.read = true;
        notifyState();
    }

    static synchronized void clearAll() {
        notifs.clear();
        notifyState();
    }

    static synchronized void removeById(String id) {
        if (id == null || id.isEmpty()) return;
        for (int i = notifs.size() - 1; i >= 0; i--) {
            if (id.equals(notifs.get(i).id)) notifs.remove(i);
        }
        notifyState();
    }

    static void clearOnDisconnect() {
        state = null;
        activeCall = null;
        findingPhone = false;
        notifyState();
    }

    static void handlePhoneState(JSONObject obj) {
        state = new PhoneState(
                obj.optInt("battery", -1),
                obj.optBoolean("charging", false),
                obj.optString("net", ""),
                obj.optString("operator", ""),
                obj.optString("name", "Celular"),
                obj.optLong("phoneTimeMs", 0L),
                obj.optString("tzId", ""),
                obj.optBoolean("torchOn", false),
                obj.optBoolean("dndOn", false),
                obj.optString("ringerMode", "NORMAL"),
                obj.optBoolean("wifiOn", false),
                obj.optBoolean("mobileDataOn", false),
                obj.optBoolean("hotspotOn", false),
                obj.optBoolean("airplaneOn", false),
                obj.optBoolean("btOn", false),
                obj.optBoolean("nfcOn", false),
                obj.optBoolean("locationOn", false),
                obj.optBoolean("autoSyncOn", false),
                obj.optBoolean("batterySaverOn", false),
                obj.optBoolean("autoRotateOn", false),
                obj.optBoolean("darkModeOn", false),
                obj.optInt("brightnessPct", -1),
                obj.optInt("mediaVolPct", -1),
                obj.optInt("hotspotClients", 0)
        );
        notifyState();
    }

    static void handleNotification(Context ctx, JSONObject obj) {
        String id = obj.optString("id", "").trim();
        if (id.isEmpty()) return;
        final PhoneNotif n = new PhoneNotif(
                id,
                obj.optString("pkg", ""),
                obj.optString("app", "App"),
                obj.optString("title", ""),
                obj.optString("text", ""),
                obj.optLong("time", System.currentTimeMillis()),
                obj.optBoolean("canReply", false),
                obj.optBoolean("privateMode", false)
        );
        synchronized (PhoneBridgeStore.class) {
            for (int i = notifs.size() - 1; i >= 0; i--) {
                if (id.equals(notifs.get(i).id)) notifs.remove(i);
            }
            notifs.add(0, n);
            while (notifs.size() > MAX_NOTIFS) notifs.remove(notifs.size() - 1);
        }
        main.post(() -> {
            for (Listener l : listeners) {
                l.onNewNotification(n);
                l.onBridgeStateChanged();
            }
        });
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        if (prefs.bridgeAutoReadVoice() && !prefs.bridgeRadioPrivacy()) {
            speakNotification(ctx, n);
        }
    }

    static void speakNotification(Context ctx, PhoneNotif n) {
        if (n == null) return;
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        String msg;
        if (n.privateMode || prefs.bridgeRadioPrivacy() || n.text.isEmpty()) {
            msg = "Nueva notificación de " + n.app + (n.title.isEmpty() ? "" : ", de " + n.title) + ".";
        } else {
            msg = "Mensaje de " + (n.title.isEmpty() ? n.app : n.title) + " en " + n.app + ": " + n.text;
        }
        new VoiceAnnouncer(ctx).speak(msg, prefs.selectedVoiceId(), prefs.voiceSpeed(), null);
    }

    private static void notifyState() {
        main.post(() -> {
            for (Listener l : listeners) l.onBridgeStateChanged();
        });
    }
}
