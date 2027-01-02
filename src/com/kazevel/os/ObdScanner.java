package com.kazevel.os;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Escáner automotriz OBD-II profesional (ELM327 vía Bluetooth SPP).
 * Lee PIDs en vivo (RPM, velocidad, temp. motor, voltaje, carga, acelerador, admisión, MAP, combustible),
 * escanea códigos de falla DTC (Modo 03) con diccionario en español y permite borrarlos (Modo 04).
 */
final class ObdScanner {

    private static final String TAG = "ObdScanner";
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    static final class Snapshot {
        final boolean connected;
        final boolean ecuReady;
        final String status;
        final String deviceName;
        final String adapterInfo;
        final String protocol;
        final String diagLog;
        final int rpm;
        final int speedKmh;
        final int coolantC;
        final int intakeC;
        final int engineLoadPct;
        final int throttlePct;
        final int mapKpa;
        final int fuelPct;
        final float voltageV;
        final List<String> dtcCodes;

        Snapshot(boolean connected, String status, String deviceName, int rpm, int speedKmh,
                 int coolantC, int intakeC, int engineLoadPct, int throttlePct,
                 int mapKpa, int fuelPct, float voltageV, List<String> dtcCodes) {
            this(connected, connected, status, deviceName, "", "", "",
                    rpm, speedKmh, coolantC, intakeC, engineLoadPct, throttlePct,
                    mapKpa, fuelPct, voltageV, dtcCodes);
        }

        Snapshot(boolean connected, boolean ecuReady, String status, String deviceName,
                 String adapterInfo, String protocol, String diagLog,
                 int rpm, int speedKmh, int coolantC, int intakeC, int engineLoadPct,
                 int throttlePct, int mapKpa, int fuelPct, float voltageV, List<String> dtcCodes) {
            this.connected = connected;
            this.ecuReady = ecuReady;
            this.status = status;
            this.deviceName = deviceName;
            this.adapterInfo = adapterInfo == null ? "" : adapterInfo;
            this.protocol = protocol == null ? "" : protocol;
            this.diagLog = diagLog == null ? "" : diagLog;
            this.rpm = rpm;
            this.speedKmh = speedKmh;
            this.coolantC = coolantC;
            this.intakeC = intakeC;
            this.engineLoadPct = engineLoadPct;
            this.throttlePct = throttlePct;
            this.mapKpa = mapKpa;
            this.fuelPct = fuelPct;
            this.voltageV = voltageV;
            this.dtcCodes = dtcCodes;
        }

        static Snapshot disconnected(String msg) {
            return disconnectedWithLog(msg, "");
        }

        static Snapshot disconnectedWithLog(String msg, String diagLog) {
            return new Snapshot(false, false, msg, "", "", "", diagLog,
                    0, -1, -999, -999, -1, -1, -1, -1, -1f, Collections.emptyList());
        }
    }

    interface Listener {
        void onObdUpdate(Snapshot snap);
    }

    private static final Map<String, String> DTC_DICT = new HashMap<>();
    static {
        DTC_DICT.put("P0100", "Circuito sensor flujo de aire (MAF)");
        DTC_DICT.put("P0101", "Rango/rendimiento sensor MAF");
        DTC_DICT.put("P0105", "Circuito sensor presión absoluta (MAP)");
        DTC_DICT.put("P0106", "Rango/rendimiento sensor MAP");
        DTC_DICT.put("P0110", "Sensor temperatura aire admisión (IAT)");
        DTC_DICT.put("P0113", "Voltaje alto en sensor IAT");
        DTC_DICT.put("P0115", "Circuito sensor temp. refrigerante (ECT)");
        DTC_DICT.put("P0117", "Voltaje bajo en sensor temperatura motor");
        DTC_DICT.put("P0118", "Voltaje alto en sensor temperatura motor");
        DTC_DICT.put("P0120", "Sensor posición acelerador (TPS A)");
        DTC_DICT.put("P0122", "Voltaje bajo en sensor TPS");
        DTC_DICT.put("P0128", "Termostato: motor no alcanza temperatura");
        DTC_DICT.put("P0130", "Sensor de oxígeno (O2) banco 1 sensor 1");
        DTC_DICT.put("P0131", "Sensor O2 B1S1 voltaje bajo");
        DTC_DICT.put("P0133", "Sensor O2 B1S1 respuesta lenta");
        DTC_DICT.put("P0135", "Calefactor sensor O2 B1S1");
        DTC_DICT.put("P0141", "Calefactor sensor O2 B1S2");
        DTC_DICT.put("P0171", "Mezcla demasiado pobre (Banco 1)");
        DTC_DICT.put("P0172", "Mezcla demasiado rica (Banco 1)");
        DTC_DICT.put("P0174", "Mezcla demasiado pobre (Banco 2)");
        DTC_DICT.put("P0175", "Mezcla demasiado rica (Banco 2)");
        DTC_DICT.put("P0201", "Inyector cilindro 1 circuito defectuoso");
        DTC_DICT.put("P0202", "Inyector cilindro 2 circuito defectuoso");
        DTC_DICT.put("P0203", "Inyector cilindro 3 circuito defectuoso");
        DTC_DICT.put("P0204", "Inyector cilindro 4 circuito defectuoso");
        DTC_DICT.put("P0300", "Fallas de encendido múltiples / aleatorias");
        DTC_DICT.put("P0301", "Falla de encendido en cilindro 1");
        DTC_DICT.put("P0302", "Falla de encendido en cilindro 2");
        DTC_DICT.put("P0303", "Falla de encendido en cilindro 3");
        DTC_DICT.put("P0304", "Falla de encendido en cilindro 4");
        DTC_DICT.put("P0305", "Falla de encendido en cilindro 5");
        DTC_DICT.put("P0306", "Falla de encendido en cilindro 6");
        DTC_DICT.put("P0325", "Sensor de detonación (Knock) circuito");
        DTC_DICT.put("P0335", "Sensor de posición del cigüeñal (CKP)");
        DTC_DICT.put("P0340", "Sensor de posición árbol de levas (CMP)");
        DTC_DICT.put("P0351", "Bobina de encendido A primario/secundario");
        DTC_DICT.put("P0352", "Bobina de encendido B primario/secundario");
        DTC_DICT.put("P0401", "Flujo insuficiente sistema EGR");
        DTC_DICT.put("P0420", "Eficiencia baja del catalizador (Banco 1)");
        DTC_DICT.put("P0430", "Eficiencia baja del catalizador (Banco 2)");
        DTC_DICT.put("P0440", "Sistema evaporativo (EVAP) defectuoso");
        DTC_DICT.put("P0442", "Fuga pequeña sistema EVAP");
        DTC_DICT.put("P0443", "Válvula de purga EVAP circuito");
        DTC_DICT.put("P0455", "Fuga grande sistema EVAP (revisar tapa)");
        DTC_DICT.put("P0500", "Sensor de velocidad del vehículo (VSS)");
        DTC_DICT.put("P0505", "Control de ralentí (IAC) defectuoso");
        DTC_DICT.put("P0562", "Voltaje del sistema bajo (alternador/batería)");
        DTC_DICT.put("P0563", "Voltaje del sistema alto");
        DTC_DICT.put("P0606", "Error interno procesador ECM/ECU");
        DTC_DICT.put("P0700", "Solicitud de fallo de transmisión (TCM)");
        DTC_DICT.put("P0715", "Sensor velocidad entrada transmisión");
        DTC_DICT.put("P0720", "Sensor velocidad salida transmisión");
        DTC_DICT.put("U0100", "Pérdida de comunicación con ECM/PCM");
        DTC_DICT.put("U0101", "Pérdida de comunicación con TCM");
        DTC_DICT.put("C0035", "Sensor velocidad rueda delantera izq. (ABS)");
        DTC_DICT.put("C0040", "Sensor velocidad rueda delantera der. (ABS)");
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private static final long ALERT_COOLDOWN_MS = 5 * 60_000L;

    private static volatile Snapshot current = Snapshot.disconnected("Desconectado");
    private static volatile boolean running;
    private static volatile boolean scanDtcRequested;
    private static volatile boolean clearDtcRequested;
    private static volatile boolean reprobeRequested;
    private static volatile Context appCtx;
    private static long lastOverheatAlertMs;
    private static long lastLowVoltAlertMs;
    private static int lastDtcCountAlerted;
    private static BluetoothSocket socket;
    private static Thread worker;

    private ObdScanner() { }

    static void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    static void removeListener(Listener l) {
        listeners.remove(l);
    }

    static Snapshot snapshot() {
        return current;
    }

    static boolean isConnected() {
        return current.connected;
    }

    static String describeDtc(String code) {
        String d = DTC_DICT.get(code.toUpperCase(Locale.ROOT));
        return d != null ? d : "Código específico del fabricante — consulta manual.";
    }

    static List<BluetoothDevice> listPairedAdapters() {
        List<BluetoothDevice> out = new ArrayList<>();
        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            if (ba == null || !ba.isEnabled()) return out;
            Set<BluetoothDevice> bonded = ba.getBondedDevices();
            if (bonded == null) return out;
            for (BluetoothDevice d : bonded) out.add(d);
            Collections.sort(out, (a, b) -> {
                boolean ao = isLikelyObd(a.getName());
                boolean bo = isLikelyObd(b.getName());
                if (ao != bo) return ao ? -1 : 1;
                String an = a.getName() == null ? a.getAddress() : a.getName();
                String bn = b.getName() == null ? b.getAddress() : b.getName();
                return an.compareToIgnoreCase(bn);
            });
        } catch (SecurityException ignored) { }
        return out;
    }

    static boolean isLikelyObd(String name) {
        if (name == null) return false;
        String u = name.toUpperCase(Locale.ROOT);
        return u.contains("OBD") || u.contains("ELM") || u.contains("V-LINK")
                || u.contains("KONNWEI") || u.contains("CARISTA") || u.contains("VGATE") || u.contains("SCAN");
    }

    private static BluetoothSocket openSocket(BluetoothDevice dev) throws Exception {
        Exception lastErr = null;
        try {
            BluetoothSocket s = dev.createRfcommSocketToServiceRecord(SPP_UUID);
            s.connect();
            return s;
        } catch (Exception e) {
            lastErr = e;
            Log.w(TAG, "Fallback a RFCOMM inseguro", e);
        }
        try {
            BluetoothSocket s = dev.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
            s.connect();
            return s;
        } catch (Exception e) {
            lastErr = e;
            Log.w(TAG, "Fallback a createRfcommSocket(1)", e);
        }
        try {
            Method m = dev.getClass().getMethod("createRfcommSocket", int.class);
            BluetoothSocket s = (BluetoothSocket) m.invoke(dev, 1);
            s.connect();
            return s;
        } catch (Exception e) {
            lastErr = e;
        }
        throw lastErr != null ? lastErr : new Exception("No se pudo abrir socket RFCOMM");
    }

    static synchronized void connect(final Context ctx, final String macAddress, final String displayName) {
        disconnect();
        if (ctx != null) appCtx = ctx.getApplicationContext();
        lastDtcCountAlerted = 0;
        reprobeRequested = false;
        running = true;
        publish(new Snapshot(false, false, "Conectando a " + displayName + "…", displayName,
                "", "", "", 0, -1, -999, -999, -1, -1, -1, -1, -1f, Collections.emptyList()));

        worker = new Thread(() -> {
            InputStream in = null;
            OutputStream out = null;
            try {
                BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
                if (ba == null || !ba.isEnabled()) throw new Exception("Bluetooth apagado");
                BluetoothDevice dev = ba.getRemoteDevice(macAddress);
                ba.cancelDiscovery();
                socket = openSocket(dev);
                in = socket.getInputStream();
                out = socket.getOutputStream();

                publish(new Snapshot(false, false, "Inicializando ELM327 y probando protocolos…", displayName,
                        "", "", "Iniciando ATZ / ATI / ATRV y buscando ECU (OBD-II, K-Line, GM/Opel KWP2000)…",
                        0, -1, -999, -999, -1, -1, -1, -1, -1f, Collections.emptyList()));

                ObdProtocol.HandshakeResult hs = ObdProtocol.probeAndInit(out, in, false);
                if (!hs.adapterReady) {
                    running = false;
                    publish(Snapshot.disconnectedWithLog("Sin respuesta ELM327 (revisa emparejamiento)", hs.diagLog));
                    return;
                }

                List<String> dtcs = new ArrayList<>();
                int rpm = 0, spd = hs.ecuReady ? 0 : -1, cool = -999, intake = -999;
                int load = -1, thr = -1, map = -1, fuel = -1;
                float volt = hs.voltageV;
                String liveLog = hs.diagLog;

                while (running) {
                    if (reprobeRequested) {
                        reprobeRequested = false;
                        publish(new Snapshot(true, false, "Re-probando ECU (OBD-II / K-Line / Corsa)…", displayName,
                                hs.adapterVersion, hs.protocolName, liveLog,
                                0, -1, -999, -999, -1, -1, -1, -1, volt, dtcs));
                        hs = ObdProtocol.probeAndInit(out, in, false);
                        if (!hs.adapterReady) {
                            running = false;
                            publish(Snapshot.disconnectedWithLog("Sin respuesta ELM327", hs.diagLog));
                            return;
                        }
                        if (hs.voltageV > 0f) volt = hs.voltageV;
                        spd = hs.ecuReady ? 0 : -1;
                        liveLog = hs.diagLog;
                    }

                    if (ObdProtocol.MODE_OBD2.equals(hs.mode)) {
                        if (clearDtcRequested) {
                            clearDtcRequested = false;
                            ObdProtocol.sendCmd(out, in, "04", 1500);
                            dtcs = new ArrayList<>();
                            publish(new Snapshot(true, true, "Códigos borrados (04)", displayName,
                                    hs.adapterVersion, hs.protocolName, liveLog,
                                    rpm, spd, cool, intake, load, thr, map, fuel, volt, dtcs));
                        }
                        if (scanDtcRequested) {
                            scanDtcRequested = false;
                            String raw = ObdProtocol.sendCmd(out, in, "03", 2000);
                            dtcs = ObdProtocol.parseDtcs(raw);
                        }

                        volt = ObdProtocol.parseVoltage(ObdProtocol.sendCmd(out, in, "ATRV", 500), volt);
                        rpm = ObdProtocol.parseRpm(ObdProtocol.sendCmd(out, in, "010C", 600), rpm);
                        spd = ObdProtocol.parseBytePid(ObdProtocol.sendCmd(out, in, "010D", 600), "410D", spd);
                        cool = ObdProtocol.parseTempPid(ObdProtocol.sendCmd(out, in, "0105", 600), "4105", cool);
                        load = ObdProtocol.parsePctPid(ObdProtocol.sendCmd(out, in, "0104", 600), "4104", load);
                        thr = ObdProtocol.parsePctPid(ObdProtocol.sendCmd(out, in, "0111", 600), "4111", thr);
                        intake = ObdProtocol.parseTempPid(ObdProtocol.sendCmd(out, in, "010F", 600), "410F", intake);
                        map = ObdProtocol.parseBytePid(ObdProtocol.sendCmd(out, in, "010B", 600), "410B", map);
                        fuel = ObdProtocol.parsePctPid(ObdProtocol.sendCmd(out, in, "012F", 600), "412F", fuel);

                        Snapshot snap = new Snapshot(true, true, "OBD-II en vivo · " + hs.protocolName, displayName,
                                hs.adapterVersion, hs.protocolName, liveLog,
                                rpm, spd, cool, intake, load, thr, map, fuel, volt, dtcs);
                        publish(snap);
                        checkPreventiveAlerts(snap);
                        Thread.sleep(250L);
                    } else if (ObdProtocol.MODE_GM_KWP.equals(hs.mode)) {
                        volt = ObdProtocol.parseVoltage(ObdProtocol.sendCmd(out, in, "ATRV", 500), volt);
                        String raw2101 = ObdProtocol.sendCmd(out, in, "2101", 1200);
                        String gmLog = hs.diagLog + "\nÚltima trama 2101: " + (raw2101.isEmpty() ? "(vacía)" : raw2101);
                        Snapshot snap = new Snapshot(true, true, "GM/Opel KWP2000 activo", displayName,
                                hs.adapterVersion, hs.protocolName, gmLog,
                                rpm, -1, cool, intake, load, thr, map, fuel, volt, dtcs);
                        publish(snap);
                        checkPreventiveAlerts(snap);
                        Thread.sleep(800L);
                    } else {
                        volt = ObdProtocol.parseVoltage(ObdProtocol.sendCmd(out, in, "ATRV", 600), volt);
                        Snapshot snap = new Snapshot(true, false,
                                "ELM327 OK (" + hs.adapterVersion + ") · Solo voltaje", displayName,
                                hs.adapterVersion, hs.protocolName, liveLog,
                                0, -1, -999, -999, -1, -1, -1, -1, volt, Collections.emptyList());
                        publish(snap);
                        checkPreventiveAlerts(snap);
                        Thread.sleep(1500L);
                    }
                }
            } catch (Exception e) {
                if (running) {
                    Log.w(TAG, "OBD desconectado", e);
                    publish(Snapshot.disconnectedWithLog(
                            "Error OBD: " + (e.getMessage() != null ? e.getMessage() : "sin conexión"),
                            "Error de conexión Bluetooth SPP: " + (e.getMessage() != null ? e.getMessage() : "desconocido")));
                }
            } finally {
                running = false;
                try { if (in != null) in.close(); } catch (Exception ignored) { }
                try { if (out != null) out.close(); } catch (Exception ignored) { }
                try { if (socket != null) socket.close(); } catch (Exception ignored) { }
                socket = null;
            }
        }, "ObdScannerThread");
        worker.start();
    }

    static void requestScanDtcs() { scanDtcRequested = true; }
    static void requestClearDtcs() { clearDtcRequested = true; }
    static void requestReprobe() { reprobeRequested = true; }

    static synchronized void disconnect() {
        running = false;
        reprobeRequested = false;
        try { if (socket != null) socket.close(); } catch (Exception ignored) { }
        socket = null;
        publish(Snapshot.disconnected("Desconectado"));
    }

    private static void checkPreventiveAlerts(Snapshot s) {
        final Context c = appCtx;
        if (c == null || !s.connected) return;
        long now = System.currentTimeMillis();

        if (s.coolantC >= 102 && now - lastOverheatAlertMs > ALERT_COOLDOWN_MS) {
            lastOverheatAlertMs = now;
            final String title = "Temperatura alta del motor";
            final String msg = "Refrigerante en " + s.coolantC + " °C. Detén el vehículo y revisa.";
            emitAlert(c, title, msg);
        }
        if (s.voltageV > 5f && s.voltageV < 11.8f && now - lastLowVoltAlertMs > ALERT_COOLDOWN_MS) {
            lastLowVoltAlertMs = now;
            final String title = "Batería baja";
            final String msg = String.format(Locale.US, "Voltaje en %.1f V. Revisa batería o alternador.", s.voltageV);
            emitAlert(c, title, msg);
        }
        int dtcCount = s.dtcCodes != null ? s.dtcCodes.size() : 0;
        if (dtcCount > 0 && dtcCount != lastDtcCountAlerted) {
            lastDtcCountAlerted = dtcCount;
            final String first = s.dtcCodes.get(0);
            final String title = "Falla Check Engine (" + dtcCount + ")";
            final String msg = first + ": " + describeDtc(first);
            emitAlert(c, title, msg);
        } else if (dtcCount == 0) {
            lastDtcCountAlerted = 0;
        }
    }

    private static void emitAlert(final Context c, final String title, final String msg) {
        SppRemoteService.sendObdAlert(title, msg);
        MAIN.post(() -> {
            android.widget.Toast.makeText(c, "⚠ " + title + ": " + msg, android.widget.Toast.LENGTH_LONG).show();
            try {
                LauncherPrefs lp = new LauncherPrefs(c);
                new VoiceAnnouncer(c).speak(title + ". " + msg, lp.selectedVoiceId(), lp.voiceSpeed(), null);
            } catch (Throwable ignored) { }
        });
    }

    private static void publish(final Snapshot snap) {
        current = snap;
        MAIN.post(() -> {
            for (Listener l : listeners) {
                try { l.onObdUpdate(snap); } catch (Exception ignored) { }
            }
        });
    }
}
