package com.kazevel.os;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Protocolo de inicialización, sondeo automático y decodificación ELM327 (Java 8 puro, sin Android).
 * Incluye respaldo para protocolos K-Line antiguos (1998–2005) y sonda GM/Opel Multec KWP2000
 * (Chevrolet Corsa Wind 2002), además de detección de clones v2.1 y modo solo voltaje (ATRV).
 */
final class ObdProtocol {

    static final String MODE_OBD2 = "OBD2";
    static final String MODE_GM_KWP = "GM_KWP";
    static final String MODE_VOLT_ONLY = "VOLT_ONLY";
    static final String MODE_NO_ADAPTER = "NO_ADAPTER";

    private static final Pattern VOLTAGE_PATTERN = Pattern.compile("(\\d{1,2}\\.\\d+)");

    static final class HandshakeResult {
        final boolean adapterReady;
        final boolean suspiciousClone;
        final boolean ecuReady;
        final String mode;
        final String adapterVersion;
        final String protocolName;
        final String gmRaw2101;
        final String verdict;
        final String diagLog;
        final float voltageV;

        HandshakeResult(boolean adapterReady, boolean suspiciousClone, boolean ecuReady,
                        String mode, String adapterVersion, String protocolName,
                        String gmRaw2101, String verdict, String diagLog, float voltageV) {
            this.adapterReady = adapterReady;
            this.suspiciousClone = suspiciousClone;
            this.ecuReady = ecuReady;
            this.mode = mode;
            this.adapterVersion = adapterVersion;
            this.protocolName = protocolName;
            this.gmRaw2101 = gmRaw2101;
            this.verdict = verdict;
            this.diagLog = diagLog;
            this.voltageV = voltageV;
        }
    }

    private ObdProtocol() { }

    static String sendCmd(OutputStream out, InputStream in, String cmd, long waitMs) throws Exception {
        // Drenar bytes rezagados de respuestas anteriores antes de emitir el nuevo comando
        while (in.available() > 0) {
            if (in.read() < 0) break;
        }
        out.write((cmd + "\r").getBytes(StandardCharsets.US_ASCII));
        out.flush();

        long end = System.currentTimeMillis() + waitMs;
        StringBuilder sb = new StringBuilder();
        while (System.currentTimeMillis() < end) {
            while (in.available() > 0) {
                int c = in.read();
                if (c < 0) {
                    return cleanResponse(sb.toString());
                }
                if (c == '>') {
                    return cleanResponse(sb.toString());
                }
                sb.append((char) c);
            }
            Thread.sleep(15L);
        }
        return cleanResponse(sb.toString());
    }

    private static String cleanResponse(String raw) {
        if (raw == null) return "";
        return raw.replace('\r', ' ').replace('\n', ' ').replaceAll("\\s+", " ").trim().toUpperCase(Locale.ROOT);
    }

    static boolean isErrorResponse(String raw) {
        if (raw == null) return true;
        String u = raw.trim().toUpperCase(Locale.ROOT);
        if (u.isEmpty()) return true;
        return u.contains("NO DATA")
                || u.contains("UNABLE TO CONNECT")
                || u.contains("BUS INIT")
                || u.contains("ERROR")
                || u.contains("STOPPED")
                || u.contains("?")
                || u.contains("BUFFER FULL");
    }

    static HandshakeResult probeAndInit(OutputStream out, InputStream in, boolean fastTestMode) throws Exception {
        long tReset = fastTestMode ? 180L : 1500L;
        long tAt = fastTestMode ? 120L : 550L;
        long tSearch = fastTestMode ? 450L : 6500L;
        long tLegacy = fastTestMode ? 350L : 4500L;

        StringBuilder log = new StringBuilder();
        log.append("=== Diagnóstico ELM327 ===\n");

        String rAtz = sendCmd(out, in, "ATZ", tReset);
        log.append("ATZ → ").append(shortResp(rAtz)).append('\n');

        String rAti = sendCmd(out, in, "ATI", tAt);
        log.append("ATI → ").append(shortResp(rAti)).append('\n');

        sendCmd(out, in, "ATE0", tAt);
        sendCmd(out, in, "ATL0", tAt);
        sendCmd(out, in, "ATS0", tAt);
        sendCmd(out, in, "ATH0", tAt);

        String rRv = sendCmd(out, in, "ATRV", tAt);
        log.append("ATRV → ").append(shortResp(rRv)).append('\n');

        String adapterVersion = extractVersion(rAti, rAtz);
        float voltageV = parseVoltage(rRv, -1f);
        boolean suspiciousClone = adapterVersion.contains("V2.1");

        if (adapterVersion.isEmpty() && voltageV < 0f) {
            String verdict = "El dispositivo Bluetooth no respondió como un adaptador ELM327. Verifica que esté bien emparejado y energizado.";
            log.append("✗ ").append(verdict);
            return new HandshakeResult(false, false, false, MODE_NO_ADAPTER, "",
                    "Sin adaptador", "", verdict, log.toString(), -1f);
        }

        if (suspiciousClone) {
            log.append("⚠ Versión detectada v2.1: muchos clones v2.1 omiten ISO 9141 / KWP antiguos.\n");
        }

        // Prueba 1: OBD-II Auto (ATSP0 + 0100)
        sendCmd(out, in, "ATSP0", tAt);
        String r0100Auto = sendCmd(out, in, "0100", tSearch);
        log.append("ATSP0 / 0100 → ").append(shortResp(r0100Auto)).append('\n');
        if (hasPid4100(r0100Auto)) {
            String proto = readProtocolName(out, in, tAt, "Auto (OBD-II)");
            String verdict = "ECU OBD-II conectada en modo automático (" + proto + ").";
            log.append("✓ ").append(verdict);
            return new HandshakeResult(true, suspiciousClone, true, MODE_OBD2,
                    displayVersion(adapterVersion), proto, "", verdict, log.toString(), voltageV);
        }

        // Prueba 2: Protocolos K-Line antiguos (1998–2005)
        String[][] legacyProtos = {
                {"ATSP5", "ISO 14230-4 KWP Fast"},
                {"ATSP4", "ISO 14230-4 KWP 5-baud"},
                {"ATSP3", "ISO 9141-2 5-baud"}
        };
        for (String[] p : legacyProtos) {
            sendCmd(out, in, p[0], tAt);
            String rLegacy = sendCmd(out, in, "0100", tLegacy);
            log.append(p[0]).append(" / 0100 → ").append(shortResp(rLegacy)).append('\n');
            if (hasPid4100(rLegacy)) {
                String proto = readProtocolName(out, in, tAt, p[1]);
                String verdict = "ECU OBD-II conectada por protocolo legado (" + proto + ").";
                log.append("✓ ").append(verdict);
                return new HandshakeResult(true, suspiciousClone, true, MODE_OBD2,
                        displayVersion(adapterVersion), proto, "", verdict, log.toString(), voltageV);
            }
        }

        // Prueba 3: Sonda GM/Opel Corsa Multec KWP2000 (ATSP5 + ATSH 81 11 F1 + 81 / 2101)
        log.append("--- Sonda Corsa / GM Multec KWP2000 ---\n");
        sendCmd(out, in, "ATSP5", tAt);
        String rAtal = sendCmd(out, in, "ATAL", tAt);
        String rAtsh = sendCmd(out, in, "ATSH8111F1", tAt);
        sendCmd(out, in, "ATIIA11", tAt);
        sendCmd(out, in, "ATSW00", tAt);
        log.append("ATAL → ").append(shortResp(rAtal)).append(" | ATSH8111F1 → ").append(shortResp(rAtsh)).append('\n');

        boolean headerRejected = rAtsh.contains("?") || rAtal.contains("?");
        if (headerRejected) {
            suspiciousClone = true;
            log.append("⚠ El clon ELM327 rechaza cabeceras personalizadas (ATSH/ATAL).\n");
        } else {
            String rStart = sendCmd(out, in, "81", tLegacy);
            log.append("GM 81 (StartComm) → ").append(shortResp(rStart)).append('\n');
            String r2101 = sendCmd(out, in, "2101", tLegacy);
            log.append("GM 2101 → ").append(shortResp(r2101)).append('\n');

            String hex2101 = r2101.replaceAll("[^0-9A-F]", "");
            String hexStart = rStart.replaceAll("[^0-9A-F]", "");
            boolean ok2101 = !isErrorResponse(r2101) && hex2101.contains("6101");
            boolean okStart = !isErrorResponse(rStart) && hexStart.contains("C1");

            if (ok2101 || okStart) {
                String verdict = "La ECU GM/Opel Multec respondió por KWP2000 (81 11 F1). Trama 2101 capturada para mapear sensores.";
                log.append("✓ ").append(verdict);
                return new HandshakeResult(true, suspiciousClone, true, MODE_GM_KWP,
                        displayVersion(adapterVersion), "GM/Opel KWP2000 (81 11 F1)",
                        r2101, verdict, log.toString(), voltageV);
            }
        }

        // Fallback: volver a ATSP0 y operar en modo solo voltaje (ATRV)
        sendCmd(out, in, "ATSP0", tAt);
        String verdict;
        if (suspiciousClone) {
            verdict = "Tu adaptador responde (" + displayVersion(adapterVersion)
                    + ") y lee batería, pero parece un clon v2.1 que rechaza comandos/protocolos antiguos ISO/KWP de Corsa. Prueba un ELM327 v1.5 real.";
        } else {
            String vStr = voltageV > 0f ? String.format(Locale.US, " (%.1f V)", voltageV) : "";
            verdict = "ELM327 operativo" + vStr
                    + ", pero la ECU del Corsa Wind 2002 no respondió a OBD-II/KWP. Verifica que el switch/ignición esté en ON o el motor encendido. Muchos Corsa Wind 2002 usan GM ALDL (8192 baud), no soportado por ELM327; igual funciona como voltímetro en vivo.";
        }
        log.append("ℹ ").append(verdict);
        return new HandshakeResult(true, suspiciousClone, false, MODE_VOLT_ONLY,
                displayVersion(adapterVersion), "Solo voltaje (sin ECU OBD-II)",
                "", verdict, log.toString(), voltageV);
    }

    private static String extractVersion(String rAti, String rAtz) {
        if (rAti != null && !rAti.isEmpty() && !rAti.contains("?")) {
            String v = rAti.replace("OK", "").trim();
            if (!v.isEmpty()) return v;
        }
        if (rAtz != null && !rAtz.isEmpty() && !rAtz.contains("?")) {
            return rAtz.replace("OK", "").trim();
        }
        return "";
    }

    private static String displayVersion(String v) {
        return (v == null || v.isEmpty()) ? "ELM327" : v;
    }

    private static String shortResp(String r) {
        if (r == null || r.isEmpty()) return "(sin respuesta)";
        return r.length() > 80 ? r.substring(0, 80) + "…" : r;
    }

    private static boolean hasPid4100(String raw) {
        if (isErrorResponse(raw)) return false;
        String hex = raw.replaceAll("[^0-9A-F]", "");
        return hex.contains("4100");
    }

    private static String readProtocolName(OutputStream out, InputStream in, long waitMs, String fallback) {
        try {
            String dp = sendCmd(out, in, "ATDP", waitMs);
            if (!isErrorResponse(dp) && !dp.isEmpty()) {
                return dp.replace("AUTO,", "").replace("AUTO", "").trim();
            }
        } catch (Exception ignored) { }
        return fallback;
    }

    static float parseVoltage(String raw, float fallback) {
        if (raw == null || raw.isEmpty()) return fallback;
        Matcher m = VOLTAGE_PATTERN.matcher(raw);
        while (m.find()) {
            try {
                float v = Float.parseFloat(m.group(1));
                if (v > 5.0f && v < 25.0f) return v;
            } catch (NumberFormatException ignored) { }
        }
        return fallback;
    }

    static int parseRpm(String raw, int fallback) {
        if (isErrorResponse(raw)) return fallback;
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

    static int parseBytePid(String raw, String prefix, int fallback) {
        if (isErrorResponse(raw)) return fallback;
        String hex = raw.replaceAll("[^0-9A-F]", "");
        int idx = hex.indexOf(prefix);
        if (idx >= 0 && hex.length() >= idx + 6) {
            try {
                return Integer.parseInt(hex.substring(idx + 4, idx + 6), 16);
            } catch (Exception ignored) { }
        }
        return fallback;
    }

    static int parseTempPid(String raw, String prefix, int fallback) {
        int b = parseBytePid(raw, prefix, -1);
        return b >= 0 ? (b - 40) : fallback;
    }

    static int parsePctPid(String raw, String prefix, int fallback) {
        int b = parseBytePid(raw, prefix, -1);
        return b >= 0 ? Math.round((b * 100f) / 255f) : fallback;
    }

    static List<String> parseDtcs(String raw) {
        List<String> out = new ArrayList<>();
        if (isErrorResponse(raw)) return out;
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
}
