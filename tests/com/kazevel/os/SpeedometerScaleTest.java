package com.kazevel.os;

/** Pruebas unitarias de VehicleProfile (escala, unidades km/h <-> mph, calibracion, redline). */
public final class SpeedometerScaleTest {

    private static void check(boolean c, String msg) {
        if (!c) throw new AssertionError("FALLO SpeedometerScale: " + msg);
    }

    public static void main(String[] args) {
        for (int scale : VehicleProfile.SPEED_SCALES) {
            VehicleProfile vp = new VehicleProfile("car_" + scale, scale, false, 8000, 6500, "AUTO", 0f, 0f);
            check(vp.maxSpeed == scale, "scale mismatch " + scale);
            check(Math.abs(vp.speedFraction(scale / 2f) - 0.5f) < 0.001f, "half fraction");
            check(vp.speedFraction(scale + 50f) == 1.0f, "clamp upper");
            check(vp.speedFraction(-10f) == 0.0f, "clamp lower");
        }
        VehicleProfile mph = new VehicleProfile("civic", 160, true, 7500, 6800, "GPS", 5f, 2f);
        check("mph".equals(mph.unitLabel()), "mph label");
        float cal = mph.applyCalibrationKmh(100f); // 100 * 1.05 + 2 = 107 km/h
        check(Math.abs(cal - 107f) < 0.05f, "cal expected 107 got " + cal);
        float dispMph = mph.toDisplayUnit(100f);
        check(Math.abs(dispMph - 62.1371f) < 0.05f, "mph conversion");
        check(mph.isRedline(7000) && !mph.isRedline(6000), "redline detection");
        check(Math.abs(mph.pickRawSpeedKmh(80f, 95f, true) - 80f) < 0.01f, "GPS source pick");

        VehicleProfile obd = new VehicleProfile("dmax", 220, false, 5000, 4200, "OBD", 0f, 0f);
        check(Math.abs(obd.pickRawSpeedKmh(80f, 92f, true) - 92f) < 0.01f, "OBD connected pick");
        check(obd.pickRawSpeedKmh(80f, 92f, false) == 0f, "OBD disconnected returns 0");

        System.out.println("RESULTADO SpeedometerScaleTest: TODAS las pruebas aprobadas.");
    }
}
