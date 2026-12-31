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
import java.nio.charset.StandardCharsets;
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
        final String status;
        final String deviceName;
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
            this.connected = connected;
            this.status = status;
            this.deviceName = deviceName;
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
            return new Snapshot(false, msg, "", 0, 0, -999, -999, -1, -1, -1, -1, -1f, Collections.emptyList());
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

    static synchronized void connect(final Context ctx, final String macAddress, final String displayName) {
        disconnect();
        if (ctx != null) appCtx = ctx.getApplicationContext();
        lastDtcCountAlerted = 0;
        running = true;
        publish(new Snapshot(false, "Conectando a " + displayName + "…", displayName,
                0, 0, -999, -999, -1, -1, -1, -1, -1f, Collections.emptyList()));

        worker = new Thread(() -> {
            InputStream in = null;
            OutputStream out = null;
            try {
                BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
                if (ba == null || !ba.isEnabled()) throw new Exception("Bluetooth apagado");
                BluetoothDevice dev = ba.getRemoteDevice(macAddress);
                ba.cancelDiscovery();
                socket = dev.createRfcommSocketToServiceRecord(SPP_UUID);
                socket.connect();
                in = socket.getInputStream();
                out = socket.getOutputStream();

                // Inicializar ELM327
                sendCmd(out, in, "ATZ", 1200);
                sendCmd(out, in, "ATE0", 400);
                sendCmd(out, in, "ATL0", 400);
                sendCmd(out, in, "ATS0", 400);
                sendCmd(out, in, "ATSP0", 700);

                List<String> dtcs = new ArrayList<>();
                int rpm = 0, spd = 0, cool = -999, intake = -999, load = -1, thr = -1, map = -1, fuel = -1;
                float volt = -1f;

                while (running) {
                    if (clearDtcRequested) {
                        clearDtcRequested = false;
                        sendCmd(out, in, "04", 1200);
                        dtcs = new ArrayList<>();
                        publish(new Snapshot(true, "Códigos borrados (04)", displayName,
                                rpm, spd, cool, intake, load, thr, map, fuel, volt, dtcs));
                    }
                    if (scanDtcRequested) {
                        scanDtcRequested = false;
                        String raw = sendCmd(out, in, "03", 1500);
                        dtcs = parseDtcs(raw);
                    }

                    volt = parseVoltage(sendCmd(out, in, "ATRV", 350), volt);
                    rpm = parseRpm(sendCmd(out, in, "010C", 350), rpm);
                    spd = parseBytePid(sendCmd(out, in, "010D", 350), "410D", spd);
                    cool = parseTempPid(sendCmd(out, in, "0105", 350), "4105", cool);
                    load = parsePctPid(sendCmd(out, in, "0104", 350), "4104", load);
                    thr = parsePctPid(sendCmd(out, in, "0111", 350), "4111", thr);
                    intake = parseTempPid(sendCmd(out, in, "010F", 350), "410F", intake);
                    map = parseBytePid(sendCmd(out, in, "010B", 350), "410B", map);
                    fuel = parsePctPid(sendCmd(out, in, "012F", 350), "412F", fuel);

                    Snapshot snap = new Snapshot(true, "OBD-II en vivo", displayName,
                            rpm, spd, cool, intake, load, thr, map, fuel, volt, dtcs);
                    publish(snap);
                    checkPreventiveAlerts(snap);
                    Thread.sleep(250L);
                }
            } catch (Exception e) {
                if (running) {
                    Log.w(TAG, "OBD desconectado", e);
                    publish(Snapshot.disconnected("Error OBD: " + (e.getMessage() != null ? e.getMessage() : "sin conexión")));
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

    static synchronized void disconnect() {
        running = false;
        try { if (socket != null) socket.close(); } catch (Exception ignored) { }
        socket = null;
        publish(Snapshot.disconnected("Desconectado"));
    }

    private static String sendCmd(OutputStream out, InputStream in, String cmd, long waitMs) throws Exception {
        out.write((cmd + "\r").getBytes(StandardCharsets.US_ASCII));
        out.flush();
        long end = System.currentTimeMillis() + waitMs;
        StringBuilder sb = new StringBuilder();
        while (System.currentTimeMillis() < end) {
            while (in.available() > 0) {
                int c = in.read();
                if (c < 0 || c == '>') return sb.toString().toUpperCase(Locale.ROOT);
                sb.append((char) c);
            }
            Thread.sleep(20L);
        }
        return sb.toString().toUpperCase(Locale.ROOT);
    }

    private static float parseVoltage(String raw, float fallback) {
        if (raw == null) return fallback;
        String cleaned = raw.replaceAll("[^0-9.]", "");
        try {
            float v = Float.parseFloat(cleaned);
            return (v > 5f && v < 25f) ? v : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static int parseRpm(String raw, int fallback) {
        String hex = raw.replaceAll("[^0-9A-F]", "");
        int idx = hex.indexOf("410C");
        if (idx >= 0 && hex.length() >= idx + 8) {
            try {
                int a = Integer.parseInt(hex.substring(idx + 4, idx + 6), 16);
                int b = Integer.parseInt(hex.substring(idx + 6, idx + 8), 16);
                return ((a * 256) + b) / 4;
            } catch (Exception ignored) { }
        }
        return fallback;
    }

    private static int parseBytePid(String raw, String prefix, int fallback) {
        String hex = raw.replaceAll("[^0-9A-F]", "");
        int idx = hex.indexOf(prefix);
        if (idx >= 0 && hex.length() >= idx + 6) {
            try { return Integer.parseInt(hex.substring(idx + 4, idx + 6), 16); } catch (Exception ignored) { }
        }
        return fallback;
    }

    private static int parseTempPid(String raw, String prefix, int fallback) {
        int b = parseBytePid(raw, prefix, -1);
        return b >= 0 ? (b - 40) : fallback;
    }

    private static int parsePctPid(String raw, String prefix, int fallback) {
        int b = parseBytePid(raw, prefix, -1);
        return b >= 0 ? Math.round((b * 100f) / 255f) : fallback;
    }

    private static List<String> parseDtcs(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        String hex = raw.replaceAll("[^0-9A-F]", "");
        int idx = hex.indexOf("43");
        if (idx < 0) return out;
        String data = hex.substring(idx + 2);
        char[] types = {'P', 'C', 'B', 'U'};
        for (int i = 0; i + 4 <= data.length(); i += 4) {
            String chunk = data.substring(i, i + 4);
            if ("0000".equals(chunk)) continue;
            int first = Integer.parseInt(chunk.substring(0, 1), 16);
            char prefix = types[(first >> 2) & 0x3];
            int second = first & 0x3;
            String code = "" + prefix + second + chunk.substring(1);
            if (!out.contains(code)) out.add(code);
        }
        return out;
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
