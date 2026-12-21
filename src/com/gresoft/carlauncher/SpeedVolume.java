package com.gresoft.carlauncher;

import android.content.Context;
import android.location.Location;
import android.media.AudioManager;
import android.os.SystemClock;
import android.util.Log;

import java.util.Locale;

/**
 * SCV: volumen automatico por velocidad conectado al amplificador real de Jancar (via {@link McuAudio}):
 * - >= 60 km/h durante 2.5 s -> sube +3 niveles
 * - >= 85 km/h durante 2.5 s -> sube +5 niveles
 * - <= 45 km/h durante 3.5 s -> restaura el volumen original exacto
 */
final class SpeedVolume {

    static final String TAG = "SCV";
    static final long UP_HOLD_MS = 2500;
    static final long DOWN_HOLD_MS = 3500;

    private static SpeedVolume instance;

    static synchronized SpeedVolume get(Context c) {
        if (instance == null) instance = new SpeedVolume(c.getApplicationContext());
        return instance;
    }

    private final McuAudio mcu;
    private final AudioManager am;
    private final LauncherPrefs prefs;

    private int boostStage;      // 0 = normal, 1 = +3, 2 = +5
    private int baseMcuVol = -1;
    private int lastAppliedMcu = -1;
    private int baseStreamVol = -1;
    private boolean usedStreamFallback;
    private long stage1Since;
    private long stage2Since;
    private long underSince;

    private SpeedVolume(Context c) {
        mcu = McuAudio.get(c);
        am = mcu.audioManager();
        prefs = new LauncherPrefs(c);
    }

    static float speedKmh(Location l, Location prev) {
        float fromGps = l.hasSpeed() ? l.getSpeed() * 3.6f : -1f;
        float calc = -1f;
        if (prev != null) {
            float dt = (l.getElapsedRealtimeNanos() - prev.getElapsedRealtimeNanos()) / 1e9f;
            if (dt <= 0.2f) dt = (l.getTime() - prev.getTime()) / 1000f;
            if (dt > 0.2f && dt < 10f) {
                float d = prev.distanceTo(l);
                if (!l.hasAccuracy() || l.getAccuracy() <= 25f) calc = d / dt * 3.6f;
            }
        }
        float v;
        if (fromGps > 0.5f) v = fromGps;
        else if (fromGps >= 0f && calc < 8f) v = fromGps;
        else v = calc >= 0f ? calc : Math.max(fromGps, 0f);
        return v < 0f || v > 160f ? 0f : v;
    }

    synchronized void onSpeed(float kmh) {
        mcu.bindIfNeeded();
        long now = SystemClock.elapsedRealtime();

        if (!prefs.scvEnabled()) {
            stage1Since = stage2Since = underSince = 0;
            if (boostStage > 0) restore(kmh, "SCV desactivado");
            return;
        }

        // Si el usuario giro la perilla manualmente mientras estaba activo, actualizar la base
        int steps1 = prefs.scvBoost1();
        int steps2 = prefs.scvBoost2();
        float up1 = prefs.scvSpeed1();
        float up2 = prefs.scvSpeed2();
        float down = prefs.scvRestoreSpeed();

        if (boostStage > 0 && !usedStreamFallback && lastAppliedMcu >= 0) {
            int curMcu = mcu.readMcuVolume();
            if (curMcu >= 0 && curMcu != lastAppliedMcu) {
                int stepOffset = boostStage == 2 ? steps2 : steps1;
                baseMcuVol = Math.max(0, curMcu - stepOffset);
                lastAppliedMcu = curMcu;
            }
        }

        if (kmh >= up2) {
            underSince = 0;
            if (stage2Since == 0) stage2Since = now;
            if (boostStage < 2 && now - stage2Since >= UP_HOLD_MS) {
                applyBoostStage(2, kmh);
            }
        } else if (kmh >= up1) {
            underSince = 0;
            stage2Since = 0;
            if (stage1Since == 0) stage1Since = now;
            if (boostStage == 0 && now - stage1Since >= UP_HOLD_MS) {
                applyBoostStage(1, kmh);
            }
        } else {
            stage1Since = 0;
            stage2Since = 0;
            if (boostStage > 0 && kmh <= down) {
                if (underSince == 0) underSince = now;
                else if (now - underSince >= DOWN_HOLD_MS) restore(kmh, "velocidad baja");
            } else {
                underSince = 0;
            }
        }
    }

    synchronized void onSettingChanged() {
        if (!prefs.scvEnabled() && boostStage > 0) restore(0f, "SCV desactivado en Ajustes");
    }

    private void applyBoostStage(int stage, float kmh) {
        int steps = stage == 2 ? prefs.scvBoost2() : prefs.scvBoost1();
        int curMcu = mcu.readMcuVolume();

        if (curMcu >= 0) {
            if (boostStage == 0) {
                baseMcuVol = curMcu;
                usedStreamFallback = false;
            }
            int base = baseMcuVol >= 0 ? baseMcuVol : curMcu;
            int max = Math.max(mcu.readMaxVolume(), base);
            int target = Math.max(base, Math.min(max, base + steps));
            int applied = mcu.writeMcuVolume(target);
            boostStage = stage;
            lastAppliedMcu = applied;
            Log.i(TAG, String.format(Locale.US,
                    "BOOST MCU etapa %d vel=%.1f km/h  base=%d  pedido=%d  actual=%d (max %d)",
                    stage, kmh, base, target, applied, max));
            return;
        }

        // Respaldo solo si IAudio no esta disponible
        if (am != null) {
            int curStream = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            int maxStream = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (boostStage == 0) {
                baseStreamVol = curStream;
                usedStreamFallback = true;
            }
            int base = baseStreamVol >= 0 ? baseStreamVol : curStream;
            int streamSteps = Math.max(1, Math.round(steps / 2f));
            int target = Math.max(base, Math.min(maxStream, base + streamSteps));
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
            } catch (Exception ignored) { }
            boostStage = stage;
            Log.i(TAG, String.format(Locale.US,
                    "BOOST STREAM etapa %d vel=%.1f km/h  base=%d  pedido=%d (max %d)",
                    stage, kmh, base, target, maxStream));
        }
    }

    private void restore(float kmh, String why) {
        int targetMcu = baseMcuVol;
        int targetStream = baseStreamVol;
        boolean wasFallback = usedStreamFallback;

        boostStage = 0;
        stage1Since = stage2Since = underSince = 0;
        lastAppliedMcu = -1;
        usedStreamFallback = false;

        if (!wasFallback && targetMcu >= 0) {
            int applied = mcu.writeMcuVolume(targetMcu);
            Log.i(TAG, String.format(Locale.US,
                    "RESTORE MCU (%s) vel=%.1f km/h  base=%d  actual=%d",
                    why, kmh, targetMcu, applied));
        } else if (wasFallback && am != null && targetStream >= 0) {
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStream, 0);
                Log.i(TAG, String.format(Locale.US,
                        "RESTORE STREAM (%s) vel=%.1f km/h  base=%d",
                        why, kmh, targetStream));
            } catch (Exception ignored) { }
        }
    }
}
