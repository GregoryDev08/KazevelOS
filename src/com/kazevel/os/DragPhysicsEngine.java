package com.kazevel.os;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Motor puro de telemetria para Modo Racing / Cronometro 1/4 de milla y 0-100 km/h.
 * Integracion trapezoidal de distancia, parciales, trap speed, fuerza G longitudinal y
 * estadisticas persistentes por vehiculo (Ultima, PB, Promedio, Top Speed, Delta).
 */
public final class DragPhysicsEngine {

    public enum Mode {
        ZERO_TO_100("0–100 km/h", 0f, 100f, 0f),
        ZERO_TO_60_MPH("0–60 mph", 0f, 96.5606f, 0f),
        QUARTER_MILE("1/4 de milla", 0f, 0f, 402.336f),
        EIGHTH_MILE("1/8 de milla", 0f, 0f, 201.168f),
        ZERO_TO_200M("0–200 m", 0f, 0f, 200.0f),
        HUNDRED_TO_200("100–200 km/h", 100f, 200f, 0f),
        FREE_LAP("Crono libre", 0f, 0f, 0f);

        public final String label;
        public final float startKmh;
        public final float targetKmh;
        public final float targetMeters;

        Mode(String label, float startKmh, float targetKmh, float targetMeters) {
            this.label = label;
            this.startKmh = startKmh;
            this.targetKmh = targetKmh;
            this.targetMeters = targetMeters;
        }
    }

    public enum State {
        IDLE,
        ARMED,
        COUNTDOWN,
        RUNNING,
        FINISHED
    }

    public static final class Sample {
        public final long elapsedMs;
        public final float speedKmh;
        public final float distanceM;

        public Sample(long elapsedMs, float speedKmh, float distanceM) {
            this.elapsedMs = elapsedMs;
            this.speedKmh = speedKmh;
            this.distanceM = distanceM;
        }
    }

    public static final class RunResult {
        public final Mode mode;
        public final long totalMs;
        public final long split60Ms;
        public final long split100Ms;
        public final long splitEighthMs;
        public final long splitQuarterMs;
        public final float topSpeedKmh;
        public final float trapSpeedKmh;
        public final float distanceM;
        public final long reactionMs;
        public final float peakG;
        public final long timestampMs;

        public RunResult(Mode mode, long totalMs, long split60Ms, long split100Ms,
                         long splitEighthMs, long splitQuarterMs,
                         float topSpeedKmh, float trapSpeedKmh, float distanceM,
                         long reactionMs, float peakG, long timestampMs) {
            this.mode = mode;
            this.totalMs = totalMs;
            this.split60Ms = split60Ms;
            this.split100Ms = split100Ms;
            this.splitEighthMs = splitEighthMs;
            this.splitQuarterMs = splitQuarterMs;
            this.topSpeedKmh = topSpeedKmh;
            this.trapSpeedKmh = trapSpeedKmh;
            this.distanceM = distanceM;
            this.reactionMs = reactionMs;
            this.peakG = peakG;
            this.timestampMs = timestampMs;
        }
    }

    public static final class HistoryStats {
        public final int count;
        public final long lastMs;
        public final long bestMs;
        public final long averageMs;
        public final float bestTopSpeedKmh;
        public final long deltaVsBestMs;

        public HistoryStats(int count, long lastMs, long bestMs, long averageMs,
                            float bestTopSpeedKmh, long deltaVsBestMs) {
            this.count = count;
            this.lastMs = lastMs;
            this.bestMs = bestMs;
            this.averageMs = averageMs;
            this.bestTopSpeedKmh = bestTopSpeedKmh;
            this.deltaVsBestMs = deltaVsBestMs;
        }

        public static HistoryStats compute(List<RunResult> runs, Mode mode) {
            List<RunResult> matching = new ArrayList<RunResult>();
            for (RunResult r : runs) {
                if (r != null && r.mode == mode && r.totalMs > 0) {
                    matching.add(r);
                }
            }
            if (matching.isEmpty()) {
                return new HistoryStats(0, -1, -1, -1, 0f, 0);
            }
            long sum = 0;
            long best = Long.MAX_VALUE;
            float bestTop = 0f;
            for (RunResult r : matching) {
                sum += r.totalMs;
                if (r.totalMs < best) best = r.totalMs;
                if (r.topSpeedKmh > bestTop) bestTop = r.topSpeedKmh;
            }
            long last = matching.get(matching.size() - 1).totalMs;
            long prevBest = best;
            if (matching.size() >= 2) {
                long prevMin = Long.MAX_VALUE;
                for (int i = 0; i < matching.size() - 1; i++) {
                    if (matching.get(i).totalMs < prevMin) prevMin = matching.get(i).totalMs;
                }
                prevBest = prevMin;
            }
            long delta = matching.size() >= 2 ? (last - prevBest) : 0L;
            return new HistoryStats(matching.size(), last, best, sum / matching.size(), bestTop, delta);
        }
    }

    private Mode mode = Mode.ZERO_TO_100;
    private State state = State.IDLE;
    private float launchThresholdKmh = 3.5f;
    private long greenLightMs = -1;
    private long startMs = -1;
    private long lastSampleMs = -1;
    private float lastSpeedKmh = 0f;
    private long elapsedMs = 0;
    private float distanceM = 0f;
    private float topSpeedKmh = 0f;
    private float trapSpeedKmh = 0f;
    private float currentG = 0f;
    private float peakG = 0f;
    private long reactionMs = -1;
    private long split60Ms = -1;
    private long split100Ms = -1;
    private long splitEighthMs = -1;
    private long splitQuarterMs = -1;
    private RunResult lastResult;
    private final List<Sample> samples = new ArrayList<Sample>();

    public Mode getMode() { return mode; }
    public State getState() { return state; }
    public long getElapsedMs() { return elapsedMs; }
    public float getDistanceM() { return distanceM; }
    public float getTopSpeedKmh() { return topSpeedKmh; }
    public float getTrapSpeedKmh() { return trapSpeedKmh; }
    public float getCurrentG() { return currentG; }
    public float getPeakG() { return peakG; }
    public long getReactionMs() { return reactionMs; }
    public long getSplit60Ms() { return split60Ms; }
    public long getSplit100Ms() { return split100Ms; }
    public long getSplitEighthMs() { return splitEighthMs; }
    public long getSplitQuarterMs() { return splitQuarterMs; }
    public RunResult getLastResult() { return lastResult; }
    public List<Sample> getSamples() { return Collections.unmodifiableList(samples); }

    public void setMode(Mode mode) {
        if (mode != null) this.mode = mode;
        reset();
    }

    public void setLaunchThresholdKmh(float kmh) {
        this.launchThresholdKmh = Math.max(1.5f, Math.min(12f, kmh));
    }

    public void reset() {
        state = State.IDLE;
        greenLightMs = -1;
        startMs = -1;
        lastSampleMs = -1;
        lastSpeedKmh = 0f;
        elapsedMs = 0;
        distanceM = 0f;
        topSpeedKmh = 0f;
        trapSpeedKmh = 0f;
        currentG = 0f;
        peakG = 0f;
        reactionMs = -1;
        split60Ms = -1;
        split100Ms = -1;
        splitEighthMs = -1;
        splitQuarterMs = -1;
        lastResult = null;
        samples.clear();
    }

    public void arm(boolean withDragTree, long nowMs) {
        reset();
        state = withDragTree ? State.COUNTDOWN : State.ARMED;
        if (withDragTree) {
            greenLightMs = nowMs + 2100L; // 3 x 700ms arbol de salida
        }
        lastSampleMs = nowMs;
    }

    public void startManual(long nowMs) {
        if (state == State.IDLE || state == State.ARMED || state == State.COUNTDOWN) {
            beginRun(nowMs, 0f);
        }
    }

    public void stopManual(long nowMs) {
        if (state == State.RUNNING) {
            finishRun(nowMs);
        }
    }

    /** Alimenta una muestra de velocidad real (km/h) en tiempo monotonico (ms). */
    public void feed(float rawKmh, long nowMs) {
        float kmh = Math.max(0f, rawKmh);
        if (lastSampleMs < 0) lastSampleMs = nowMs;
        float dtS = Math.max(0f, (nowMs - lastSampleMs) / 1000f);

        if (state == State.COUNTDOWN) {
            if (nowMs >= greenLightMs) {
                state = State.ARMED;
            } else {
                lastSpeedKmh = kmh;
                lastSampleMs = nowMs;
                return;
            }
        }

        if (state == State.ARMED) {
            if (mode == Mode.HUNDRED_TO_200) {
                if (kmh >= mode.startKmh) {
                    beginRun(nowMs, kmh);
                }
            } else if (kmh >= launchThresholdKmh) {
                if (greenLightMs > 0) {
                    reactionMs = Math.max(0L, nowMs - greenLightMs);
                }
                beginRun(nowMs, kmh);
            }
            lastSpeedKmh = kmh;
            lastSampleMs = nowMs;
            return;
        }

        if (state == State.RUNNING) {
            elapsedMs = Math.max(0L, nowMs - startMs);
            if (dtS > 0.001f && dtS <= 5.0f) {
                // Integracion trapezoidal de distancia
                float avgMps = ((lastSpeedKmh + kmh) * 0.5f) / 3.6f;
                distanceM += avgMps * dtS;
                float instG = ((kmh - lastSpeedKmh) / 3.6f) / (9.80665f * dtS);
                currentG = currentG * 0.55f + instG * 0.45f;
                if (currentG > peakG) peakG = currentG;
            }
            if (kmh > topSpeedKmh) topSpeedKmh = kmh;
            if (split60Ms < 0 && kmh >= 60f) split60Ms = elapsedMs;
            if (split100Ms < 0 && kmh >= 100f) split100Ms = elapsedMs;
            if (splitEighthMs < 0 && distanceM >= 201.168f) splitEighthMs = elapsedMs;
            if (splitQuarterMs < 0 && distanceM >= 402.336f) splitQuarterMs = elapsedMs;

            if (samples.size() < 600) {
                samples.add(new Sample(elapsedMs, kmh, distanceM));
            }

            if (mode.targetKmh > 0f && kmh >= mode.targetKmh) {
                trapSpeedKmh = kmh;
                finishRun(nowMs);
            } else if (mode.targetMeters > 0f && distanceM >= mode.targetMeters) {
                trapSpeedKmh = kmh;
                finishRun(nowMs);
            }
        }

        lastSpeedKmh = kmh;
        lastSampleMs = nowMs;
    }

    private void beginRun(long nowMs, float initialKmh) {
        state = State.RUNNING;
        startMs = nowMs;
        lastSampleMs = nowMs;
        elapsedMs = 0L;
        distanceM = 0f;
        topSpeedKmh = initialKmh;
        samples.clear();
        samples.add(new Sample(0L, initialKmh, 0f));
    }

    private void finishRun(long nowMs) {
        state = State.FINISHED;
        elapsedMs = Math.max(0L, nowMs - startMs);
        if (trapSpeedKmh <= 0f) trapSpeedKmh = lastSpeedKmh;
        lastResult = new RunResult(mode, elapsedMs, split60Ms, split100Ms,
                splitEighthMs, splitQuarterMs, topSpeedKmh, trapSpeedKmh,
                distanceM, reactionMs, peakG, System.currentTimeMillis());
    }

    public static String formatTime(long ms) {
        if (ms < 0) return "--.--- s";
        long sec = ms / 1000L;
        long rem = ms % 1000L;
        return String.format(java.util.Locale.US, "%d.%03d s", sec, rem);
    }

    public static String formatDelta(long deltaMs) {
        if (deltaMs == 0) return "0.00 s";
        String sign = deltaMs < 0 ? "-" : "+";
        long abs = Math.abs(deltaMs);
        return String.format(java.util.Locale.US, "%s%.2f s", sign, abs / 1000.0);
    }
}
