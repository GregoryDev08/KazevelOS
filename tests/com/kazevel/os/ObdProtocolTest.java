package com.kazevel.os;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pruebas unitarias y de protocolo JVM para ObdProtocol simulando chips ELM327 reales
 * mediante tuberías en memoria (PipedInputStream/PipedOutputStream).
 */
public final class ObdProtocolTest {

    private interface Responder {
        String handle(String cmd) throws InterruptedException;
    }

    private static final class FakeElm implements AutoCloseable {
        final PipedOutputStream clientOut = new PipedOutputStream();
        final PipedInputStream elmIn = new PipedInputStream(4096);
        final PipedOutputStream elmOut = new PipedOutputStream();
        final PipedInputStream clientIn = new PipedInputStream(4096);
        final AtomicBoolean alive = new AtomicBoolean(true);
        final Thread thread;

        FakeElm(Responder responder) throws IOException {
            elmIn.connect(clientOut);
            clientIn.connect(elmOut);
            thread = new Thread(() -> {
                StringBuilder buf = new StringBuilder();
                try {
                    while (alive.get()) {
                        while (elmIn.available() > 0) {
                            int c = elmIn.read();
                            if (c < 0) return;
                            if (c == '\r' || c == '\n') {
                                String cmd = buf.toString().trim().toUpperCase(Locale.ROOT);
                                buf.setLength(0);
                                if (!cmd.isEmpty()) {
                                    String resp = responder.handle(cmd);
                                    if (resp != null) {
                                        elmOut.write((resp + "\r>").getBytes(StandardCharsets.US_ASCII));
                                        elmOut.flush();
                                    }
                                }
                            } else {
                                buf.append((char) c);
                            }
                        }
                        Thread.sleep(5L);
                    }
                } catch (InterruptedException ignored) {
                } catch (IOException ignored) {
                }
            }, "FakeElmThread");
            thread.start();
        }

        void injectGarbage(String raw) throws IOException {
            elmOut.write(raw.getBytes(StandardCharsets.US_ASCII));
            elmOut.flush();
        }

        OutputStream out() { return clientOut; }
        InputStream in() { return clientIn; }

        @Override
        public void close() {
            alive.set(false);
            thread.interrupt();
            try { clientOut.close(); } catch (IOException ignored) { }
            try { clientIn.close(); } catch (IOException ignored) { }
            try { elmOut.close(); } catch (IOException ignored) { }
            try { elmIn.close(); } catch (IOException ignored) { }
        }
    }

    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FALLO: " + msg);
    }

    public static void main(String[] args) throws Exception {
        int passed = 0;

        // Escenario 1: OBD-II estándar con retraso realista SEARCHING... + PIDs + DTCs
        try (FakeElm elm = new FakeElm(cmd -> {
            switch (cmd) {
                case "ATZ": return "\r\nELM327 v1.5";
                case "ATI": return "ELM327 v1.5";
                case "ATRV": return "14.1V";
                case "ATDP": return "ISO 14230-4 (KWP FAST)";
                case "0100":
                    Thread.sleep(200L);
                    return "SEARCHING...\r4100BE3EB813";
                case "010C": return "410C2648";   // ((0x26*256)+0x48)/4 = (9728+72)/4 = 2450 RPM
                case "010D": return "410D44";     // 0x44 = 68 km/h
                case "0105": return "410581";     // 0x81 - 40 = 89 C
                case "0104": return "41046B";     // round(107*100/255) = 42 %
                case "0111": return "411140";     // round(64*100/255) = 25 %
                case "010F": return "410F47";     // 0x47 - 40 = 31 C
                case "010B": return "410B41";     // 0x41 = 65 kPa
                case "012F": return "412F99";     // round(153*100/255) = 60 %
                case "03": return "43013304200000";
                default: return "OK";
            }
        })) {
            ObdProtocol.HandshakeResult hs = ObdProtocol.probeAndInit(elm.out(), elm.in(), true);
            check(hs.adapterReady, "Escenario 1: adapterReady");
            check(hs.ecuReady, "Escenario 1: ecuReady");
            check(!hs.suspiciousClone, "Escenario 1: no debe ser clon sospechoso");
            check(ObdProtocol.MODE_OBD2.equals(hs.mode), "Escenario 1: mode OBD2");
            check(Math.abs(hs.voltageV - 14.1f) < 0.05f, "Escenario 1: voltaje 14.1V");
            check(hs.protocolName.contains("ISO 14230-4"), "Escenario 1: protocolo ATDP");

            int rpm = ObdProtocol.parseRpm(ObdProtocol.sendCmd(elm.out(), elm.in(), "010C", 250), -1);
            int spd = ObdProtocol.parseBytePid(ObdProtocol.sendCmd(elm.out(), elm.in(), "010D", 250), "410D", -1);
            int cool = ObdProtocol.parseTempPid(ObdProtocol.sendCmd(elm.out(), elm.in(), "0105", 250), "4105", -999);
            int load = ObdProtocol.parsePctPid(ObdProtocol.sendCmd(elm.out(), elm.in(), "0104", 250), "4104", -1);
            int thr = ObdProtocol.parsePctPid(ObdProtocol.sendCmd(elm.out(), elm.in(), "0111", 250), "4111", -1);
            int intake = ObdProtocol.parseTempPid(ObdProtocol.sendCmd(elm.out(), elm.in(), "010F", 250), "410F", -999);
            int map = ObdProtocol.parseBytePid(ObdProtocol.sendCmd(elm.out(), elm.in(), "010B", 250), "410B", -1);
            int fuel = ObdProtocol.parsePctPid(ObdProtocol.sendCmd(elm.out(), elm.in(), "012F", 250), "412F", -1);
            List<String> dtcs = ObdProtocol.parseDtcs(ObdProtocol.sendCmd(elm.out(), elm.in(), "03", 250));
            List<String> extraDtcs = ObdProtocol.parseDtcs("43 40 35 C0 10 00 00");

            check(rpm == 2450, "RPM esperado 2450, got " + rpm);
            check(spd == 68, "Velocidad esperada 68, got " + spd);
            check(cool == 89, "Temp esperada 89, got " + cool);
            check(load == 42, "Carga esperada 42, got " + load);
            check(thr == 25, "Acelerador esperado 25, got " + thr);
            check(intake == 31, "Admisión esperada 31, got " + intake);
            check(map == 65, "MAP esperado 65, got " + map);
            check(fuel == 60, "Combustible esperado 60, got " + fuel);
            check(dtcs.size() == 2 && dtcs.contains("P0133") && dtcs.contains("P0420"), "DTCs P0133/P0420 got " + dtcs);
            check(extraDtcs.size() == 2 && extraDtcs.contains("C0035") && extraDtcs.contains("U0010"), "DTCs C0035/U0010 got " + extraDtcs);
            System.out.println("PASS [1/6] OBD-II estándar con SEARCHING..., 8 PIDs y DTCs (P/C/U)");
            passed++;
        }

        // Escenario 2: Fallback legado K-Line (ATSP0 falla, ATSP3 ISO 9141-2 responde)
        final String[] activeProto2 = {""};
        try (FakeElm elm = new FakeElm(cmd -> {
            if (cmd.startsWith("ATSP")) {
                activeProto2[0] = cmd;
                return "OK";
            }
            switch (cmd) {
                case "ATZ": return "ELM327 v1.5";
                case "ATI": return "ELM327 v1.5";
                case "ATRV": return "13.8V";
                case "ATDP": return "ISO 9141-2";
                case "0100":
                    return "ATSP3".equals(activeProto2[0]) ? "4100983B8011" : "UNABLE TO CONNECT";
                default: return "OK";
            }
        })) {
            ObdProtocol.HandshakeResult hs = ObdProtocol.probeAndInit(elm.out(), elm.in(), true);
            check(hs.adapterReady && hs.ecuReady, "Escenario 2: debe conectar en ATSP3");
            check(ObdProtocol.MODE_OBD2.equals(hs.mode), "Escenario 2: mode OBD2");
            check(hs.protocolName.contains("ISO 9141-2"), "Escenario 2: protocolo ISO 9141-2");
            System.out.println("PASS [2/6] Fallback automático a protocolo legado K-Line (ATSP3 ISO 9141-2)");
            passed++;
        }

        // Escenario 3: Corsa Wind 2002 GM/Opel Multec KWP2000 (ATSH8111F1 + 81 + 2101)
        final boolean[] gmHeaderSet = {false};
        try (FakeElm elm = new FakeElm(cmd -> {
            if ("ATSH8111F1".equals(cmd)) {
                gmHeaderSet[0] = true;
                return "OK";
            }
            switch (cmd) {
                case "ATZ": return "ELM327 v1.5";
                case "ATI": return "ELM327 v1.5";
                case "ATRV": return "12.8V";
                case "0100": return "NO DATA";
                case "81": return gmHeaderSet[0] ? "C1EF8F" : "ERROR";
                case "2101": return gmHeaderSet[0] ? "6101001A7E228100" : "NO DATA";
                default: return "OK";
            }
        })) {
            ObdProtocol.HandshakeResult hs = ObdProtocol.probeAndInit(elm.out(), elm.in(), true);
            check(hs.adapterReady && hs.ecuReady, "Escenario 3: ecuReady GM_KWP");
            check(ObdProtocol.MODE_GM_KWP.equals(hs.mode), "Escenario 3: mode GM_KWP");
            check(hs.gmRaw2101.contains("6101001A7E228100"), "Escenario 3: trama cruda 2101 capturada");
            System.out.println("PASS [3/6] Sonda Corsa Wind 2002 GM/Opel Multec KWP2000 (81 11 F1 / 2101)");
            passed++;
        }

        // Escenario 4: Corsa Wind 2002 ALDL-only (ELM327 v1.5 sano, sin respuesta ECU)
        try (FakeElm elm = new FakeElm(cmd -> {
            switch (cmd) {
                case "ATZ": return "ELM327 v1.5";
                case "ATI": return "ELM327 v1.5";
                case "ATRV": return "12.6V";
                case "0100":
                case "81":
                case "2101":
                    return "UNABLE TO CONNECT";
                default: return "OK";
            }
        })) {
            ObdProtocol.HandshakeResult hs = ObdProtocol.probeAndInit(elm.out(), elm.in(), true);
            check(hs.adapterReady, "Escenario 4: adapterReady");
            check(!hs.ecuReady, "Escenario 4: ecuReady debe ser false");
            check(!hs.suspiciousClone, "Escenario 4: no es clon v2.1");
            check(ObdProtocol.MODE_VOLT_ONLY.equals(hs.mode), "Escenario 4: mode VOLT_ONLY");
            check(Math.abs(hs.voltageV - 12.6f) < 0.05f, "Escenario 4: voltaje 12.6V");
            check(hs.verdict.contains("ALDL") || hs.verdict.contains("ignición"), "Escenario 4: veredicto menciona ALDL/ignición");
            System.out.println("PASS [4/6] Corsa Wind 2002 ALDL-only (ELM327 v1.5 OK + modo solo voltaje 12.6V)");
            passed++;
        }

        // Escenario 5: Clon barato ELM327 v2.1 defectuoso
        try (FakeElm elm = new FakeElm(cmd -> {
            switch (cmd) {
                case "ATZ": return "ELM327 v2.1";
                case "ATI": return "ELM327 v2.1";
                case "ATRV": return "12.3V";
                case "ATSH8111F1":
                case "ATAL":
                    return "?";
                case "0100":
                    return "UNABLE TO CONNECT";
                default: return "OK";
            }
        })) {
            ObdProtocol.HandshakeResult hs = ObdProtocol.probeAndInit(elm.out(), elm.in(), true);
            check(hs.adapterReady && !hs.ecuReady, "Escenario 5: solo voltaje");
            check(hs.suspiciousClone, "Escenario 5: suspiciousClone debe ser true");
            check(ObdProtocol.MODE_VOLT_ONLY.equals(hs.mode), "Escenario 5: mode VOLT_ONLY");
            check(hs.verdict.contains("v2.1"), "Escenario 5: veredicto advierte v2.1");
            System.out.println("PASS [5/6] Detección de clon barato ELM327 v2.1 (rechaza ATSH/ATAL)");
            passed++;
        }

        // Escenario 6: Drenaje de basura rezagada + ruido en voltaje + NO DATA en DTCs
        try (FakeElm elm = new FakeElm(cmd -> {
            if ("010C".equals(cmd)) return "410C1068"; // ((0x10*256)+0x68)/4 = (4096+104)/4 = 1050 RPM
            return "OK";
        })) {
            elm.injectGarbage("STOPPED\r\nOLD_GARBAGE 410CFF\r>");
            Thread.sleep(30L);
            String cleanRpmRaw = ObdProtocol.sendCmd(elm.out(), elm.in(), "010C", 250);
            int rpm = ObdProtocol.parseRpm(cleanRpmRaw, -1);
            check(rpm == 1050, "Escenario 6: esperaba 1050 tras drenar buffer, got " + rpm + " raw=" + cleanRpmRaw);

            float vClean = ObdProtocol.parseVoltage("NOISE 12.4V OK", -1f);
            float vBad = ObdProtocol.parseVoltage("ERROR 99.9V 1.2V", -1f);
            List<String> noDtcs = ObdProtocol.parseDtcs("NO DATA");
            List<String> errDtcs = ObdProtocol.parseDtcs("UNABLE TO CONNECT 430133");

            check(Math.abs(vClean - 12.4f) < 0.05f, "Escenario 6: parseVoltage con ruido");
            check(vBad == -1f, "Escenario 6: parseVoltage fuera de rango debe devolver fallback");
            check(noDtcs.isEmpty(), "Escenario 6: NO DATA debe devolver lista vacía");
            check(errDtcs.isEmpty(), "Escenario 6: UNABLE TO CONNECT debe ignorar payload");
            System.out.println("PASS [6/6] Drenaje de buffer sucio, parseVoltage con ruido y parseDtcs NO DATA");
            passed++;
        }

        System.out.println("RESULTADO: " + passed + "/6 pruebas OBD-II / ELM327 / Corsa Wind 2002 aprobadas.");
    }
}
