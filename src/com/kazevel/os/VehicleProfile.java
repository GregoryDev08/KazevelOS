package com.kazevel.os;

/**
 * Perfil calibrable por vehiculo (pure Java, 100% testeable en JVM).
 * Controla la escala real de todos los velocimetros, unidades km/h <-> mph,
 * zona roja de RPM, fuente de velocidad y offset de calibracion.
 */
public final class VehicleProfile {

    public static final int[] SPEED_SCALES = {160, 180, 200, 220, 240, 260, 300, 320};
    public static final String SOURCE_AUTO = "AUTO";
    public static final String SOURCE_GPS = "GPS";
    public static final String SOURCE_OBD = "OBD";
    public static final float KMH_TO_MPH = 0.621371f;

    public final String vehicleId;
    public final int maxSpeed;
    public final boolean useMph;
    public final int maxRpm;
    public final int redlineRpm;
    public final String speedSource;
    public final float calibPct;
    public final float calibOffset;

    public VehicleProfile(String vehicleId, int maxSpeed, boolean useMph,
                          int maxRpm, int redlineRpm, String speedSource,
                          float calibPct, float calibOffset) {
        this.vehicleId = (vehicleId == null || vehicleId.trim().isEmpty()) ? "default" : vehicleId.trim();
        this.maxSpeed = normalizeScale(maxSpeed);
        this.useMph = useMph;
        int mr = Math.max(4000, Math.min(12000, maxRpm));
        this.maxRpm = mr;
        this.redlineRpm = Math.max(3000, Math.min(mr, redlineRpm));
        this.speedSource = normalizeSource(speedSource);
        this.calibPct = Math.max(-20f, Math.min(20f, calibPct));
        this.calibOffset = Math.max(-25f, Math.min(25f, calibOffset));
    }

    public static VehicleProfile defaultFor(String vehicleId) {
        return new VehicleProfile(vehicleId, 200, false, 7000, 6200, SOURCE_AUTO, 0f, 0f);
    }

    public static int normalizeScale(int raw) {
        for (int s : SPEED_SCALES) {
            if (s == raw) return s;
        }
        int best = 200;
        int diff = Integer.MAX_VALUE;
        for (int s : SPEED_SCALES) {
            int d = Math.abs(s - raw);
            if (d < diff) {
                diff = d;
                best = s;
            }
        }
        return best;
    }

    public static String normalizeSource(String src) {
        if (SOURCE_GPS.equalsIgnoreCase(src)) return SOURCE_GPS;
        if (SOURCE_OBD.equalsIgnoreCase(src)) return SOURCE_OBD;
        return SOURCE_AUTO;
    }

    /** Aplica calibracion porcentual y desplazamiento lineal a la velocidad cruda en km/h. */
    public float applyCalibrationKmh(float rawKmh) {
        if (rawKmh <= 0.1f) return 0f;
        float adj = rawKmh * (1f + calibPct / 100f) + calibOffset;
        return Math.max(0f, adj);
    }

    /** Convierte una velocidad calibrada en km/h a la unidad configurada (km/h o mph). */
    public float toDisplayUnit(float calibratedKmh) {
        if (calibratedKmh <= 0f) return 0f;
        return useMph ? calibratedKmh * KMH_TO_MPH : calibratedKmh;
    }

    /** Atajo: calibra y convierte a la unidad visible. */
    public float formatSpeedValue(float rawKmh) {
        return toDisplayUnit(applyCalibrationKmh(rawKmh));
    }

    /** Fraccion normalizada [0..1] para arcos, barras y agujas de velocimetro. */
    public float speedFraction(float displaySpeed) {
        if (maxSpeed <= 0 || displaySpeed <= 0f) return 0f;
        return Math.max(0f, Math.min(1f, displaySpeed / (float) maxSpeed));
    }

    /** Paso recomendado entre marcas principales de la escala. */
    public int majorTickStep() {
        if (maxSpeed <= 180) return 20;
        if (maxSpeed <= 260) return 20;
        return 40;
    }

    public float redlineFraction() {
        if (maxRpm <= 0) return 0.85f;
        return Math.max(0.5f, Math.min(1f, redlineRpm / (float) maxRpm));
    }

    public boolean isRedline(int rpm) {
        return rpm >= redlineRpm && rpm > 0;
    }

    public String unitLabel() {
        return useMph ? "mph" : "km/h";
    }

    /** Elige la velocidad cruda en km/h segun la fuente configurada del vehiculo. */
    public float pickRawSpeedKmh(float gpsKmh, float obdKmh, boolean obdConnected) {
        if (SOURCE_GPS.equals(speedSource)) return Math.max(0f, gpsKmh);
        if (SOURCE_OBD.equals(speedSource)) return obdConnected ? Math.max(0f, obdKmh) : 0f;
        // AUTO: prioriza OBD si esta conectado y reporta valor valido; si no, GPS.
        if (obdConnected && obdKmh >= 0f) return obdKmh;
        return Math.max(0f, gpsKmh);
    }
}
