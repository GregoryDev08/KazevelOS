package com.kazevel.os;

import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Servidor Bluetooth SPP (Serial Port Profile / RFCOMM) para controlar el volumen real del amplificador MCU,
 * la reproduccion multimedia y el lanzamiento de apps del radio desde una app companera en el celular.
 */
public class SppRemoteService extends Service implements NowPlaying.Listener {

    interface StatusListener {
        void onSppStatusChanged();
    }

    static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final String TAG = "SppRemote";
    private static final String SERVICE_NAME = "KazevelAir";

    private static volatile String statusLine = "Inactivo";
    private static volatile String connectedDevice = "";
    private static volatile boolean running;
    private static volatile SppRemoteService instance;
    interface AlarmStateListener {
        void onAlarmStateChanged(boolean ready, String reason);
    }

    private static volatile boolean alarmReady;
    private static volatile String alarmReason = "Alarma Bluetooth desactivada";
    private static final java.util.concurrent.CopyOnWriteArrayList<AlarmStateListener> alarmStateListeners =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    private static volatile CallStateListener callStateListener;

    interface CallStateListener {
        void onCallState(String state, String number, String name);
    }

    static void setCallStateListener(CallStateListener listener) {
        callStateListener = listener;
    }
    private static final java.util.concurrent.ExecutorService alarmTx =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    static void addAlarmStateListener(AlarmStateListener listener) {
        if (listener != null && !alarmStateListeners.contains(listener)) {
            alarmStateListeners.add(listener);
        }
    }

    static void removeAlarmStateListener(AlarmStateListener listener) {
        if (listener != null) alarmStateListeners.remove(listener);
    }

    /** Compatibilidad: reemplaza únicamente el listener de tipo legado si se llama directamente. */
    static void setAlarmStateListener(AlarmStateListener listener) {
        if (listener == null) return;
        addAlarmStateListener(listener);
    }

    static String alarmStatusReason() {
        if (connectedDevice.isEmpty()) return "Sin conexión SPP con celular";
        if (alarmReady()) return "Alarma lista (BLE)";
        return alarmReason == null || alarmReason.isEmpty() ? "Alarma no disponible en celular" : alarmReason;
    }

    static boolean alarmReady() {
        SppRemoteService service = instance;
        return alarmReady && service != null && service.clientOut != null && !connectedDevice.isEmpty();
    }

    /** Queues a request to the phone. The phone reports BLE transmission separately. */
    static boolean sendAlarmCommand(String action) {
        if (!("lock".equals(action) || "unlock".equals(action) || "trunk".equals(action)
                || "find".equals(action) || "mute".equals(action))) return false;
        SppRemoteService service = instance;
        if (!alarmReady() || service == null) return false;
        final OutputStream session = service.clientOut;
        alarmTx.execute(() -> {
            try {
                JSONObject json = new JSONObject().put("cmd", "alarm").put("action", action);
                if (!service.writeAlarmLine(session, json)) service.alarmToast(alarmStatusReason());
            } catch (Exception e) {
                service.alarmToast(alarmStatusReason());
            }
        });
        return true;
    }

    static boolean sendFindPhone(boolean start) {
        return sendRawPhoneCmd(new JSONObject(), "find_phone", "action", start ? "start" : "stop");
    }

    static boolean sendPhoneUtility(String cmd) {
        return sendPhoneUtility(cmd, "");
    }

    static boolean sendPhoneUtility(String cmd, String value) {
        try {
            JSONObject json = new JSONObject().put("cmd", cmd);
            if (value != null && !value.isEmpty()) json.put("val", value);
            return sendBridgeCommand(json);
        } catch (Exception e) {
            return false;
        }
    }

    static boolean sendBridgeJson(JSONObject obj) {
        return sendBridgeCommand(obj);
    }

    static void sendObdAlert(String title, String message) {
        try {
            sendBridgeCommand(new JSONObject()
                    .put("type", "obd_alert")
                    .put("title", title)
                    .put("message", message));
        } catch (Exception ignored) { }
    }

    static boolean sendQuickReply(String notifId, String text) {
        try {
            JSONObject json = new JSONObject()
                    .put("cmd", "reply_notif")
                    .put("id", notifId)
                    .put("text", text);
            return sendBridgeCommand(json);
        } catch (Exception e) {
            return false;
        }
    }

    static boolean sendDismissNotif(String notifId) {
        return sendRawPhoneCmd(new JSONObject(), "dismiss_notif", "id", notifId);
    }

    private static boolean sendRawPhoneCmd(JSONObject obj, String cmd, String key, String val) {
        try {
            obj.put("cmd", cmd).put(key, val);
            return sendBridgeCommand(obj);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean sendBridgeCommand(final JSONObject json) {
        final SppRemoteService service = instance;
        if (service == null || service.clientOut == null || connectedDevice.isEmpty()) return false;
        final OutputStream session = service.clientOut;
        alarmTx.execute(() -> service.writeSessionLine(session, json));
        return true;
    }

    private synchronized boolean writeSessionLine(OutputStream session, JSONObject json) {
        if (session == null || clientOut != session) return false;
        try {
            session.write((json.toString() + "\n").getBytes(StandardCharsets.UTF_8));
            session.flush();
            return true;
        } catch (IOException e) {
            closeClient();
            return false;
        }
    }

    private void notifyAlarmState() {
        final boolean ready = alarmReady();
        final String reason = alarmStatusReason();
        main.post(() -> {
            for (AlarmStateListener l : alarmStateListeners) {
                try {
                    l.onAlarmStateChanged(ready, reason);
                } catch (Throwable ignored) { }
            }
        });
    }

    private synchronized boolean writeAlarmLine(OutputStream session, JSONObject json) {
        if (session == null || clientOut != session || !alarmReady()) return false;
        try {
            session.write((json.toString() + "\n").getBytes(StandardCharsets.UTF_8));
            session.flush();
            return true;
        } catch (IOException e) {
            closeClient();
            return false;
        }
    }

    private void alarmToast(String message) {
        main.post(() -> android.widget.Toast.makeText(getApplicationContext(), message,
                android.widget.Toast.LENGTH_SHORT).show());
    }

    private static StatusListener statusListener;

    static String statusText() {
        return statusLine;
    }

    static String connectedDeviceName() {
        return connectedDevice;
    }

    static boolean isRunning() {
        return running;
    }

    static void setStatusListener(StatusListener l) {
        statusListener = l;
    }

    /** Arranca o detiene el servidor segun la preferencia del usuario. */
    static void sync(Context c) {
        LauncherPrefs prefs = new LauncherPrefs(c);
        Intent i = new Intent(c, SppRemoteService.class);
        if (prefs.sppRemoteEnabled()) {
            try {
                c.startService(i);
            } catch (RuntimeException e) {
                Log.w(TAG, "No se pudo iniciar SppRemoteService", e);
            }
        } else {
            try {
                c.stopService(i);
            } catch (RuntimeException ignored) { }
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean alive;
    private Thread acceptThread;
    private BluetoothServerSocket serverSocket;
    private BluetoothSocket activeClient;
    private volatile OutputStream clientOut;

    private final BroadcastReceiver btStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
            if (state == BluetoothAdapter.STATE_ON) {
                restartServer();
            } else if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                closeClient();
                closeServer();
                updateStatus("Bluetooth del radio apagado", "");
            }
        }
    };

    private final BroadcastReceiver volReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            sendStatusAsync();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        alive = true;
        instance = this;
        running = true;
        McuAudio.get(this).bindIfNeeded();
        NowPlaying.get(this).addListener(this);
        try {
            registerReceiver(btStateReceiver, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED));
            registerReceiver(volReceiver, new IntentFilter("android.media.VOLUME_CHANGED_ACTION"));
        } catch (RuntimeException ignored) { }
        restartServer();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (acceptThread == null || !acceptThread.isAlive()) restartServer();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        alive = false;
        running = false;
        instance = null;
        alarmReady = false;
        alarmReason = "Servicio SPP detenido";
        notifyAlarmState();
        NowPlaying.get(this).removeListener(this);
        try {
            unregisterReceiver(btStateReceiver);
        } catch (RuntimeException ignored) { }
        try {
            unregisterReceiver(volReceiver);
        } catch (RuntimeException ignored) { }
        closeClient();
        closeServer();
        updateStatus("Desactivado", "");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onNowPlayingChanged() {
        sendStatusAsync();
    }

    private void updateStatus(String text, String dev) {
        statusLine = text;
        connectedDevice = dev == null ? "" : dev;
        main.post(() -> {
            if (statusListener != null) statusListener.onSppStatusChanged();
        });
    }

    private synchronized void restartServer() {
        closeServer();
        if (!alive) return;
        acceptThread = new Thread(this::acceptLoop, "KazevelSpp");
        acceptThread.start();
    }

    private boolean hasBtConnectPermission() {
        if (Build.VERSION.SDK_INT < 31) return true;
        return checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED;
    }

    private void acceptLoop() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            updateStatus("Este radio no expone BluetoothAdapter Android", "");
            return;
        }
        if (!hasBtConnectPermission()) {
            updateStatus("Falta permiso BLUETOOTH_CONNECT", "");
            return;
        }
        while (alive) {
            if (!adapter.isEnabled()) {
                updateStatus("Bluetooth apagado · esperando encendido", "");
                sleepQuiet(3000);
                continue;
            }
            try {
                BluetoothServerSocket localServer = adapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SPP_UUID);
                serverSocket = localServer;
                if (localServer == null) {
                    sleepQuiet(3000);
                    continue;
                }
                updateStatus("Esperando conexión SPP (" + SERVICE_NAME + ")", "");
                while (alive) {
                    BluetoothServerSocket srv = serverSocket;
                    if (srv == null) break;
                    BluetoothSocket sock = srv.accept();
                    handleClient(sock);
                }
            } catch (SecurityException se) {
                updateStatus("Permiso Bluetooth denegado", "");
                Log.w(TAG, "Permiso BT denegado en acceptLoop", se);
                return;
            } catch (IOException | NullPointerException e) {
                if (alive) {
                    updateStatus("Canal SPP no disponible en este hardware: " + e.getMessage(), "");
                    Log.w(TAG, "listen/accept fallo", e);
                    closeServer();
                    sleepQuiet(5000);
                }
            }
        }
    }

    private void handleClient(BluetoothSocket sock) {
        closeClient();
        activeClient = sock;
        BluetoothDevice dev = sock.getRemoteDevice();
        String name = "Teléfono";
        try {
            if (dev != null && hasBtConnectPermission() && dev.getName() != null && !dev.getName().trim().isEmpty()) {
                name = dev.getName().trim();
            } else if (dev != null) {
                name = dev.getAddress();
            }
        } catch (SecurityException ignored) { }

        updateStatus("Conectado: " + name, name);
        try {
            clientOut = sock.getOutputStream();
            sendJsonLine(buildStatusJson());
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while (alive && (line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) processLine(trimmed);
            }
        } catch (Exception e) {
            Log.i(TAG, "Cliente SPP desconectado: " + e.getMessage());
        } finally {
            closeClient();
            if (alive) updateStatus("Esperando conexión SPP (" + SERVICE_NAME + ")", "");
        }
    }

    private void processLine(String raw) {
        try {
            if (raw.startsWith("{")) {
                JSONObject obj = new JSONObject(raw);
                String type = obj.optString("type");
                if ("alarm_ready".equals(type) || "alarm_ack".equals(type)) {
                    alarmReady = obj.optBoolean("alarmReady", false);
                    String r = obj.optString("reason", "").trim();
                    if (!alarmReady && !r.isEmpty()) alarmReason = r;
                    else if (alarmReady) alarmReason = "Alarma lista (BLE)";
                    if ("alarm_ack".equals(type)) {
                        alarmToast(obj.optBoolean("ok", false) ? "Señal enviada" :
                                (r.isEmpty() ? "No se pudo enviar la señal" : r));
                    }
                    notifyAlarmState();
                    return;
                }
                if ("phone_state".equals(type)) {
                    PhoneBridgeStore.handlePhoneState(obj);
                    return;
                }
                if ("notification".equals(type)) {
                    PhoneBridgeStore.handleNotification(getApplicationContext(), obj);
                    return;
                }
                if ("notification_removed".equals(type)) {
                    PhoneBridgeStore.removeById(obj.optString("id", ""));
                    return;
                }
                if ("phone_ack".equals(type)) {
                    String action = obj.optString("action", "");
                    boolean ok = obj.optBoolean("ok", false);
                    String reason = obj.optString("reason", "");
                    if ("find_phone".equals(action) && (!ok || "Silenciado".equals(reason))) {
                        PhoneBridgeStore.setFindingPhone(false);
                    }
                    if (!reason.isEmpty()) alarmToast(reason);
                    return;
                }
                if ("share_location".equals(type)) {
                    final double lat = obj.optDouble("lat", Double.NaN);
                    final double lon = obj.optDouble("lon", Double.NaN);
                    final String label = obj.optString("label", "Destino");
                    main.post(() -> openSharedLocation(lat, lon, label));
                    return;
                }
                if ("call_state".equals(type)) {
                    final String st = obj.optString("state", "idle");
                    final String num = obj.optString("number", "");
                    final String nm = obj.optString("name", "");
                    PhoneBridgeStore.handleCallState(st, num, nm);
                    main.post(() -> {
                        CallStateListener l = callStateListener;
                        if (l != null) l.onCallState(st, num, nm);
                    });
                    return;
                }
                if ("favorites".equals(type)) {
                    org.json.JSONArray arr = obj.optJSONArray("items");
                    if (arr != null) {
                        new LauncherPrefs(getApplicationContext()).setFavoriteContactsJson(arr.toString());
                    }
                    return;
                }
                if ("clipboard".equals(type)) {
                    final String text = obj.optString("text", "").trim();
                    if (!text.isEmpty()) {
                        main.post(() -> {
                            LauncherPrefs lp = new LauncherPrefs(getApplicationContext());
                            android.widget.Toast.makeText(getApplicationContext(), "Texto recibido: " + text, android.widget.Toast.LENGTH_LONG).show();
                            if (obj.optBoolean("speak", false)) {
                                new VoiceAnnouncer(getApplicationContext()).speak(text, lp.selectedVoiceId(), lp.voiceSpeed(), null);
                            }
                        });
                    }
                    return;
                }
                if ("set_vehicle".equals(type)) {
                    LauncherPrefs lp = new LauncherPrefs(getApplicationContext());
                    if (obj.has("odoKm")) {
                        long km = obj.optLong("odoKm", -1L);
                        if (km >= 0) {
                            Odometer.setCurrentKm(getApplicationContext(), (int) km);
                            lp.setSeenGps(0f);
                        }
                    }
                    if (obj.has("fuelLiters")) {
                        float liters = (float) obj.optDouble("fuelLiters", -1.0);
                        if (liters >= 0f) {
                            lp.setLiters(Math.max(0f, Math.min(lp.tankCapacity(), liters)));
                        }
                    }
                    sendStatusAsync();
                    alarmToast("Datos del vehículo actualizados desde el celular");
                    return;
                }
                if ("request_backup".equals(type)) {
                    sendBackupAsync();
                    return;
                }
                if ("restore_backup".equals(type)) {
                    applyBackupJson(obj);
                    return;
                }
                if ("fuel_fill".equals(type)) {
                    LauncherPrefs lp = new LauncherPrefs(getApplicationContext());
                    float usd = (float) obj.optDouble("usd", 0.0);
                    float liters = (float) obj.optDouble("liters", 0.0);
                    int odoKm = obj.optInt("odoKm", Odometer.currentKm(getApplicationContext()));
                    boolean fullTank = obj.optBoolean("fullTank", true);
                    if (liters > 0f) {
                        if (odoKm > Odometer.currentKm(getApplicationContext())) {
                            Odometer.setCurrentKm(getApplicationContext(), odoKm);
                            lp.setSeenGps(0f);
                        }
                        float nextL = Math.min(lp.tankCapacity(), lp.liters() + liters);
                        lp.setLiters(nextL);
                        FuelIntelligence.Stats st = FuelIntelligence.recordFillAndLearn(
                                getApplicationContext(), lp, usd, liters, odoKm, fullTank);
                        alarmToast("Carga registrada · " + FuelIntelligence.formatSummary(st));
                        sendStatusAsync();
                    }
                    return;
                }
                if ("speak_tts".equals(type)) {
                    final String msg = obj.optString("text", "").trim();
                    if (!msg.isEmpty()) {
                        LauncherPrefs lp = new LauncherPrefs(getApplicationContext());
                        new VoiceAnnouncer(getApplicationContext()).speak(msg, lp.selectedVoiceId(), lp.voiceSpeed(), null);
                    }
                    return;
                }
                String cmd = obj.optString("cmd", "").trim().toLowerCase(Locale.ROOT);
                executeCommand(cmd, obj);
                return;
            }
            // Alias cortos para pruebas rapidas desde apps seriales BT
            String low = raw.toLowerCase(Locale.ROOT);
            JSONObject obj = new JSONObject();
            if (low.equals("vol+") || low.equals("+")) {
                obj.put("step", 1);
                executeCommand("vol_up", obj);
            } else if (low.equals("vol-") || low.equals("-")) {
                obj.put("step", 1);
                executeCommand("vol_down", obj);
            } else if (low.startsWith("vol:")) {
                obj.put("val", Integer.parseInt(low.substring(4).trim()));
                executeCommand("vol_set", obj);
            } else if (low.equals("bt") || low.equals("local") || low.equals("radio") || low.equals("app")) {
                obj.put("val", low);
                executeCommand("source", obj);
            } else if (low.equals("nav") || low.equals("phone") || low.equals("eq")) {
                obj.put("slot", low);
                executeCommand("launch", obj);
            } else {
                executeCommand(low, obj);
            }
        } catch (Exception e) {
            Log.w(TAG, "Comando SPP invalido: " + raw, e);
        }
    }

    private void executeCommand(final String cmd, final JSONObject args) {
        main.post(() -> {
            McuAudio mcu = McuAudio.get(SppRemoteService.this);
            NowPlaying np = NowPlaying.get(SppRemoteService.this);
            LauncherPrefs prefs = new LauncherPrefs(SppRemoteService.this);

            switch (cmd) {
                case "vol_up": {
                    int step = Math.max(1, Math.min(10, args.optInt("step", 1)));
                    mcu.stepVolume(step);
                    break;
                }
                case "vol_down": {
                    int step = Math.max(1, Math.min(10, args.optInt("step", 1)));
                    mcu.stepVolume(-step);
                    break;
                }
                case "vol_set": {
                    if (args.has("val")) mcu.setVolume(args.optInt("val", mcu.getVolume()));
                    break;
                }
                case "mute": {
                    if (args.has("val")) mcu.setMute(args.optBoolean("val", true));
                    else mcu.toggleMute();
                    break;
                }
                case "unmute": {
                    mcu.setMute(false);
                    break;
                }
                case "amp_on": {
                    mcu.setExternalAmp(true);
                    break;
                }
                case "amp_off": {
                    mcu.setExternalAmp(false);
                    break;
                }
                case "amp_toggle":
                case "amp": {
                    if (args.has("val")) mcu.setExternalAmp(args.optBoolean("val", true));
                    else mcu.toggleExternalAmp();
                    break;
                }
                case "loudness": {
                    LoudnessInit.apply(SppRemoteService.this);
                    break;
                }
                case "open_eq": {
                    launchTarget(prefs.shortcutTarget(LauncherPrefs.SHORTCUT_EQ));
                    break;
                }
                case "play_pause":
                case "play":
                case "pause": {
                    np.playPause();
                    break;
                }
                case "next": {
                    np.skip(true);
                    break;
                }
                case "prev": {
                    np.skip(false);
                    break;
                }
                case "source": {
                    String val = args.optString("val", LauncherPrefs.FSRC_BT);
                    np.switchToFloatingSource(val);
                    break;
                }
                case "switch_source": {
                    String aSrc = prefs.floatingSourceA();
                    String bSrc = prefs.floatingSourceB();
                    String cur = np.activeFloatingSource();
                    np.switchToFloatingSource(aSrc.equals(cur) ? bSrc : aSrc);
                    break;
                }
                case "radio_seek": {
                    final int dir = args.optInt("dir", 1);
                    RadioBridge rb = RadioBridge.get(SppRemoteService.this);
                    rb.connect(() -> rb.seek(dir >= 0));
                    break;
                }
                case "radio_step": {
                    final int dir = args.optInt("dir", 1);
                    RadioBridge rb = RadioBridge.get(SppRemoteService.this);
                    rb.connect(() -> rb.nudge(dir >= 0 ? 1 : -1));
                    break;
                }
                case "radio_freq": {
                    final int rawFreq = args.optInt("khz", 0);
                    if (rawFreq > 0) {
                        RadioBridge rb = RadioBridge.get(SppRemoteService.this);
                        rb.connect(() -> rb.setFreq(rawFreq));
                    }
                    break;
                }
                case "launch": {
                    String slot = args.optString("slot", "").trim();
                    String pkg = args.optString("pkg", "").trim();
                    if (!slot.isEmpty()) {
                        launchTarget(prefs.shortcutTarget(slot));
                    } else if (!pkg.isEmpty()) {
                        launchTarget(pkg);
                    }
                    break;
                }
                case "set_theme": {
                    String style = args.optString("val", "").trim();
                    if (!style.isEmpty()) {
                        prefs.setThemeStyle(style);
                        Intent i = new Intent(SppRemoteService.this, WebHomeActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        i.putExtra("reload_theme", true);
                        startActivity(i);
                    }
                    break;
                }
                case "set_theme_mode": {
                    String mode = args.optString("val", LauncherPrefs.THEME_AUTO).trim();
                    prefs.setThemeMode(mode);
                    Intent i = new Intent(SppRemoteService.this, WebHomeActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    i.putExtra("reload_theme", true);
                    startActivity(i);
                    break;
                }
                case "set_garage_car": {
                    String carId = args.optString("val", "").trim();
                    if (!carId.isEmpty()) {
                        prefs.setUseCustomCarPhoto(false);
                        prefs.setGarageCarId(carId);
                        Intent i = new Intent(SppRemoteService.this, WebHomeActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        i.putExtra("reload_car", true);
                        startActivity(i);
                    }
                    break;
                }
                case "set_screen_dim": {
                    if (args.has("dim")) prefs.setScreenDimPct(args.optInt("dim", 0));
                    if (args.has("bright")) prefs.setScreenBrightnessPct(args.optInt("bright", -1));
                    Intent i = new Intent(SppRemoteService.this, WebHomeActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    i.putExtra("reload_display", true);
                    startActivity(i);
                    break;
                }
                case "radio_recents": {
                    NavAccessibilityService.recents();
                    break;
                }
                case "open_url": {
                    String url = args.optString("url", args.optString("val", "")).trim();
                    if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("geo:")) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                            alarmToast("Abriendo enlace del celular");
                        } catch (Exception ignored) { }
                    }
                    break;
                }
                case "nav_kazevel": {
                    double lat = args.optDouble("lat", Double.NaN);
                    double lon = args.optDouble("lon", Double.NaN);
                    String label = args.optString("label", "").trim();
                    String query = args.optString("query", "").trim();
                    Intent i = new Intent(SppRemoteService.this, MapActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    i.putExtra(MapActivity.EXTRA_AUTO_START, true);
                    if (!Double.isNaN(lat) && !Double.isNaN(lon)) {
                        i.putExtra(MapActivity.EXTRA_DEST_LAT, lat);
                        i.putExtra(MapActivity.EXTRA_DEST_LON, lon);
                        i.putExtra(MapActivity.EXTRA_DEST_NAME, label.isEmpty() ? "Destino" : label);
                    } else if (!query.isEmpty()) {
                        i.putExtra(MapActivity.EXTRA_SEARCH_QUERY, query);
                    } else if (!label.isEmpty()) {
                        i.putExtra(MapActivity.EXTRA_SEARCH_QUERY, label);
                    }
                    startActivity(i);
                    alarmToast("Ruta enviada a Kazevel Navegador");
                    break;
                }
                case "nav_stop": {
                    NavState.get(SppRemoteService.this).stop();
                    alarmToast("Navegación detenida");
                    break;
                }
                case "nav_save_place": {
                    String name = args.optString("name", "").trim();
                    double lat = args.optDouble("lat", Double.NaN);
                    double lon = args.optDouble("lon", Double.NaN);
                    if (!name.isEmpty() && !Double.isNaN(lat) && !Double.isNaN(lon)) {
                        NavState.get(SppRemoteService.this).addSaved(new NavState.Place(name, lat, lon));
                        alarmToast("Lugar guardado: " + name);
                    }
                    break;
                }
                case "home": {
                    Intent i = new Intent(SppRemoteService.this, WebHomeActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                    break;
                }
                case "apps": {
                    sendAppsAsync();
                    return;
                }
                case "status":
                case "ping":
                default:
                    break;
            }
            sendStatusAsync();
        });
    }

    private void launchTarget(String target) {
        if (target == null || target.isEmpty()) return;
        try {
            if (LauncherPrefs.TARGET_PLAYER.equals(target)) {
                startActivity(new Intent(this, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            if (LauncherPrefs.TARGET_MAP.equals(target)) {
                startActivity(new Intent(this, MapActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            if (LauncherPrefs.TARGET_BT.equals(target)) {
                startActivity(new Intent(this, BtMusicActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            if (LauncherPrefs.TARGET_RADIO.equals(target)) {
                startActivity(new Intent(this, RadioActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            if (target.contains("/")) {
                ComponentName cn = ComponentName.unflattenFromString(target);
                if (cn != null) {
                    startActivity(new Intent(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(cn)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                }
            }
            Intent launch = getPackageManager().getLaunchIntentForPackage(target);
            if (launch != null) {
                startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "No se pudo abrir desde SPP: " + target, e);
        }
    }

    private void sendStatusAsync() {
        final OutputStream out = clientOut;
        if (out == null) return;
        new Thread(() -> {
            try {
                sendJsonLine(buildStatusJson());
            } catch (Exception ignored) { }
        }, "SppTx").start();
    }

    private void sendAppsAsync() {
        final OutputStream out = clientOut;
        if (out == null) return;
        new Thread(() -> {
            try {
                PackageManager pm = getPackageManager();
                List<ResolveInfo> list = pm.queryIntentActivities(
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
                Collections.sort(list, (x, y) ->
                        String.valueOf(x.loadLabel(pm)).compareToIgnoreCase(String.valueOf(y.loadLabel(pm))));
                JSONArray arr = new JSONArray();
                java.util.Set<String> seenPkgs = new java.util.HashSet<>();
                String self = getPackageName();
                for (ResolveInfo ri : list) {
                    String pkg = ri.activityInfo.packageName;
                    if (self.equals(pkg) || !seenPkgs.add(pkg.toLowerCase(Locale.ROOT))) continue;
                    JSONObject item = new JSONObject();
                    item.put("pkg", pkg);
                    item.put("label", String.valueOf(ri.loadLabel(pm)));
                    arr.put(item);
                }
                JSONObject res = new JSONObject();
                res.put("type", "apps");
                res.put("apps", arr);
                sendJsonLine(res);
            } catch (Exception ignored) { }
        }, "SppAppsTx").start();
    }

    private JSONObject buildStatusJson() {
        JSONObject o = new JSONObject();
        try {
            McuAudio mcu = McuAudio.get(this);
            NowPlaying np = NowPlaying.get(this);
            LauncherPrefs prefs = new LauncherPrefs(this);
            NowPlaying.Source src = np.current();
            NowPlaying.Track tr = src == null ? null : np.track(src);

            o.put("type", "status");
            o.put("vol", mcu.getVolume());
            o.put("maxVol", mcu.getMaxVolume());
            o.put("muted", mcu.isMuted());
            o.put("mcu", mcu.isMcuAvailable());
            o.put("amp", mcu.isExternalAmpOn());
            o.put("source", np.activeFloatingSource());
            o.put("sourceLabel", src == null ? "Sin fuente" : np.label(src));
            o.put("playing", src != null && np.isPlaying(src));
            o.put("title", tr == null ? "" : tr.title);
            o.put("artist", tr == null ? "" : tr.artist);
            RadioBridge rb = RadioBridge.get(this);
            o.put("radio", rb.ready() ? rb.describe() : "");
            o.put("vehicle", prefs.vehicleName());
            o.put("garageCarId", prefs.garageCarId());
            o.put("odoKm", Odometer.currentKm(this));
            o.put("fuelLiters", Math.round(prefs.liters() * 10f) / 10f);
            o.put("tankCapacity", Math.round(prefs.tankCapacity() * 10f) / 10f);
            o.put("tripKm", Math.round(prefs.trip() * 100f) / 100f);
            o.put("rangeKm", prefs.estimatedRangeKm());
            FuelIntelligence.Stats fi = FuelIntelligence.analyze(this, prefs);
            o.put("fuelKmPerL", Math.round(fi.learnedKmPerL * 100f) / 100.0);
            o.put("fuelConfidence", fi.confidencePct);
            o.put("fuelTrend", fi.trend);
            ObdScanner.Snapshot obd = ObdScanner.snapshot();
            o.put("obdConnected", obd.connected);
            if (obd.connected) {
                o.put("obdRpm", obd.rpm);
                o.put("obdCoolantC", obd.coolantC);
                o.put("obdVoltageV", Math.round(obd.voltageV * 10f) / 10.0);
                o.put("obdLoadPct", obd.engineLoadPct);
                o.put("obdDtcCount", obd.dtcCodes != null ? obd.dtcCodes.size() : 0);
            }
            o.put("speedKmh", Odometer.lastSpeedKmh());
            o.put("themeStyle", prefs.themeStyle());
            o.put("themeMode", prefs.themeMode());
            o.put("deviceId", prefs.deviceId(this));
            if (TripHistoryStore.hasLastValidLocation()) {
                o.put("lat", TripHistoryStore.lastValidLat());
                o.put("lon", TripHistoryStore.lastValidLon());
            }
            NavState ns = NavState.get(this);
            NavState.Place navDest = ns.destination();
            o.put("navActive", navDest != null);
            if (navDest != null) {
                o.put("navDest", navDest.name);
                o.put("navStep", ns.instruction());
                o.put("navEta", ns.etaClock());
                o.put("navSummary", ns.summary());
                o.put("navDestLat", navDest.lat);
                o.put("navDestLon", navDest.lon);
            }
            o.put("version", RemoteManager.currentVersionName(this));
        } catch (Exception e) {
            Log.w(TAG, "Error armando status SPP", e);
        }
        return o;
    }

    private synchronized void sendJsonLine(JSONObject obj) {
        OutputStream out = clientOut;
        if (out == null || obj == null) return;
        try {
            byte[] data = (obj.toString() + "\n").getBytes(StandardCharsets.UTF_8);
            out.write(data);
            out.flush();
        } catch (IOException e) {
            closeClient();
        }
    }

    private void sendBackupAsync() {
        alarmTx.execute(() -> {
            try {
                LauncherPrefs lp = new LauncherPrefs(this);
                JSONObject backup = new JSONObject()
                        .put("type", "backup_data")
                        .put("vehicle", lp.vehicleName())
                        .put("odoKm", Odometer.currentKm(this))
                        .put("fuelLiters", Math.round(lp.liters() * 10f) / 10f)
                        .put("tripKm", Math.round(lp.trip() * 10f) / 10f)
                        .put("tankLiters", lp.tankCapacity())
                        .put("trips", TripHistoryStore.toJsonArray(this))
                        .put("fuelLog", new JSONArray(lp.fuelLogJson()))
                        .put("timestamp", System.currentTimeMillis());
                sendJsonLine(backup);
            } catch (Exception ignored) { }
        });
    }

    private void applyBackupJson(JSONObject obj) {
        try {
            LauncherPrefs lp = new LauncherPrefs(this);
            if (obj.has("odoKm")) {
                Odometer.setCurrentKm(this, (int) obj.optLong("odoKm", Odometer.currentKm(this)));
                lp.setSeenGps(0f);
            }
            if (obj.has("fuelLiters")) lp.setLiters((float) obj.optDouble("fuelLiters", lp.liters()));
            if (obj.has("tripKm")) lp.setTrip((float) obj.optDouble("tripKm", lp.trip()));
            alarmToast("Respaldo restaurado desde el celular");
            sendStatusAsync();
        } catch (Exception ignored) { }
    }

    private void openSharedLocation(double lat, double lon, String label) {
        try {
            LauncherPrefs lp = new LauncherPrefs(this);
            if (LauncherPrefs.NAV_KAZEVEL.equals(lp.navApp())
                    || LauncherPrefs.TARGET_MAP.equals(lp.shortcutTarget(LauncherPrefs.SHORTCUT_NAV))) {
                Intent i = new Intent(this, MapActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                i.putExtra(MapActivity.EXTRA_AUTO_START, true);
                if (!Double.isNaN(lat) && !Double.isNaN(lon)) {
                    i.putExtra(MapActivity.EXTRA_DEST_LAT, lat);
                    i.putExtra(MapActivity.EXTRA_DEST_LON, lon);
                    i.putExtra(MapActivity.EXTRA_DEST_NAME, label);
                } else {
                    i.putExtra(MapActivity.EXTRA_SEARCH_QUERY, label);
                }
                startActivity(i);
                alarmToast("Abriendo ruta en Kazevel Navegador");
                return;
            }
            Intent nav = null;
            if (LauncherPrefs.NAV_WAZE.equals(lp.navApp())) {
                try {
                    getPackageManager().getPackageInfo(LauncherPrefs.PKG_WAZE, 0);
                    String wazeUrl = (!Double.isNaN(lat) && !Double.isNaN(lon))
                            ? ("https://waze.com/ul?ll=" + lat + "," + lon + "&navigate=yes")
                            : ("https://waze.com/ul?q=" + android.net.Uri.encode(label) + "&navigate=yes");
                    nav = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(wazeUrl))
                            .setPackage(LauncherPrefs.PKG_WAZE)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                } catch (Exception ignored) { }
            }
            if (nav == null) {
                android.net.Uri uri;
                if (!Double.isNaN(lat) && !Double.isNaN(lon)) {
                    uri = android.net.Uri.parse("geo:" + lat + "," + lon + "?q=" + lat + "," + lon
                            + "(" + android.net.Uri.encode(label) + ")");
                } else {
                    uri = android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(label));
                }
                nav = new Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            startActivity(nav);
            alarmToast("Destino recibido: " + label);
        } catch (RuntimeException e) {
            alarmToast("No hay app de mapas para abrir: " + label);
        }
    }

    private synchronized void closeClient() {
        alarmReady = false;
        alarmReason = "Sin conexión SPP con celular";
        clientOut = null;
        if (activeClient != null) {
            try {
                activeClient.close();
            } catch (IOException ignored) { }
            activeClient = null;
        }
        PhoneBridgeStore.clearOnDisconnect();
        TripHistoryStore.finishCurrent(this);
        notifyAlarmState();
    }

    private synchronized void closeServer() {
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException ignored) { }
            serverSocket = null;
        }
    }

    private static void sleepQuiet(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) { }
    }
}
