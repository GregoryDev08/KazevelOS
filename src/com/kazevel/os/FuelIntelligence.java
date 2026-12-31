package com.kazevel.os;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Motor adaptativo de rendimiento real de combustible (aprendizaje estadístico sobre recargas).
 * Combina intervalos tanque-lleno a tanque-lleno (con EMA) y ventana móvil de cargas parciales
 * (ej. recargas de $10/$15 en Ecuador), filtrando valores atípicos automáticamente.
 */
final class FuelIntelligence {

    static final float LITERS_PER_GALLON = 3.7854118f;
    static final float MIN_VALID_KML = 3.0f;
    static final float MAX_VALID_KML = 38.0f;

    static final class FillEntry {
        final String fecha;
        final String mes;
        final float dollars;
        final float liters;
        final int km;
        final boolean fullTank;
        final long ts;

        FillEntry(String fecha, String mes, float dollars, float liters, int km, boolean fullTank, long ts) {
            this.fecha = fecha;
            this.mes = mes;
            this.dollars = dollars;
            this.liters = liters;
            this.km = km;
            this.fullTank = fullTank;
            this.ts = ts;
        }
    }

    static final class Stats {
        final float learnedKmPerL;
        final float learnedKmPerGal;
        final float litersPer100Km;
        final float avgUsdPerKm;
        final int confidencePct;
        final int sampleCount;
        final String trend;
        final float monthUsd;
        final float monthLiters;
        final int monthFills;
        final float avgPricePerGal;

        Stats(float learnedKmPerL, float avgUsdPerKm, int confidencePct, int sampleCount,
              String trend, float monthUsd, float monthLiters, int monthFills, float avgPricePerGal) {
            this.learnedKmPerL = learnedKmPerL;
            this.learnedKmPerGal = learnedKmPerL * LITERS_PER_GALLON;
            this.litersPer100Km = learnedKmPerL > 0.1f ? (100f / learnedKmPerL) : 0f;
            this.avgUsdPerKm = avgUsdPerKm;
            this.confidencePct = confidencePct;
            this.sampleCount = sampleCount;
            this.trend = trend;
            this.monthUsd = monthUsd;
            this.monthLiters = monthLiters;
            this.monthFills = monthFills;
            this.avgPricePerGal = avgPricePerGal;
        }

        int predictKmForDollars(float dollars, float pricePerGal) {
            float p = pricePerGal > 0.1f ? pricePerGal : avgPricePerGal;
            if (dollars <= 0f || p <= 0.1f) return 0;
            float gal = dollars / p;
            return Math.max(0, Math.round(gal * learnedKmPerGal));
        }

        int predictKmForLiters(float liters) {
            if (liters <= 0f) return 0;
            return Math.max(0, Math.round(liters * learnedKmPerL));
        }
    }

    private FuelIntelligence() { }

    static Stats analyze(Context c, LauncherPrefs prefs) {
        return analyzeJson(
                prefs.fuelLogJson(),
                prefs.kmPerLiter(),
                prefs.price(),
                prefs.tankCapacity(),
                LauncherPrefs.currentMonthKey()
        );
    }

    static Stats analyzeJson(String json, float fallbackKmPerL, float fallbackPricePerGal,
                             float tankCapacity, String monthKey) {
        float safeFallback = clampKml(fallbackKmPerL);
        float safePrice = fallbackPricePerGal > 0.1f ? fallbackPricePerGal : LauncherPrefs.DEFAULT_PRICE;
        List<FillEntry> entries = parse(json, tankCapacity);

        float monthUsd = 0f;
        float monthLiters = 0f;
        int monthFills = 0;
        float totalUsdWithLit = 0f;
        float totalLitWithUsd = 0f;

        for (FillEntry e : entries) {
            if (monthKey != null && monthKey.equals(e.mes)) {
                monthUsd += e.dollars;
                monthLiters += e.liters;
                monthFills++;
            }
            if (e.dollars > 0f && e.liters > 0.05f) {
                totalUsdWithLit += e.dollars;
                totalLitWithUsd += e.liters;
            }
        }
        float avgPricePerGal = totalLitWithUsd > 0.1f
                ? (totalUsdWithLit / (totalLitWithUsd / LITERS_PER_GALLON))
                : safePrice;

        if (entries.size() < 2) {
            float usdPerKm = (avgPricePerGal / LITERS_PER_GALLON) / safeFallback;
            return new Stats(safeFallback, usdPerKm, 0, 0, "Aprendiendo",
                    monthUsd, monthLiters, monthFills, avgPricePerGal);
        }

        // Ordenar por odómetro ascendente (y luego por timestamp si empata)
        Collections.sort(entries, Comparator.comparingInt((FillEntry e) -> e.km)
                .thenComparingLong(e -> e.ts));

        // 1) Intervalos tanque-lleno a tanque-lleno (acumulando cargas parciales intermedias)
        List<Float> fullSamples = new ArrayList<>();
        int lastFullKm = -1;
        float accLiters = 0f;
        for (FillEntry e : entries) {
            if (e.km <= 0 || e.liters <= 0.05f) continue;
            if (lastFullKm >= 0) {
                accLiters += e.liters;
                if (e.fullTank) {
                    int deltaKm = e.km - lastFullKm;
                    if (deltaKm >= 20 && accLiters >= 0.5f) {
                        float kml = deltaKm / accLiters;
                        if (kml >= MIN_VALID_KML && kml <= MAX_VALID_KML) {
                            fullSamples.add(kml);
                        }
                    }
                    lastFullKm = e.km;
                    accLiters = 0f;
                }
            } else if (e.fullTank) {
                lastFullKm = e.km;
                accLiters = 0f;
            }
        }

        List<Float> samples;
        float alpha;
        boolean usedFull;
        if (!fullSamples.isEmpty()) {
            samples = fullSamples;
            alpha = 0.35f;
            usedFull = true;
        } else {
            // 2) Respaldo: ventanas móviles de cargas parciales (últimas 4 cargas crecientes)
            List<Float> partialSamples = new ArrayList<>();
            List<FillEntry> valid = new ArrayList<>();
            for (FillEntry e : entries) {
                if (e.km > 0 && e.liters > 0.05f) {
                    if (valid.isEmpty() || e.km > valid.get(valid.size() - 1).km) {
                        valid.add(e);
                    }
                }
            }
            if (valid.size() >= 3) {
                for (int end = 2; end < valid.size(); end++) {
                    int start = Math.max(0, end - 3);
                    int dKm = valid.get(end).km - valid.get(start).km;
                    float sumL = 0f;
                    for (int j = start; j < end; j++) sumL += valid.get(j).liters;
                    if (dKm >= 30 && sumL >= 1.5f) {
                        float kml = dKm / sumL;
                        if (kml >= MIN_VALID_KML && kml <= MAX_VALID_KML) {
                            partialSamples.add(kml);
                        }
                    }
                }
            }
            samples = partialSamples;
            alpha = 0.22f;
            usedFull = false;
        }

        if (samples.isEmpty()) {
            float usdPerKm = (avgPricePerGal / LITERS_PER_GALLON) / safeFallback;
            return new Stats(safeFallback, usdPerKm, 0, 0, "Aprendiendo",
                    monthUsd, monthLiters, monthFills, avgPricePerGal);
        }

        // Media Móvil Exponencial (EMA) cronológica
        float ema = samples.get(0);
        float sum = ema;
        for (int i = 1; i < samples.size(); i++) {
            float s = samples.get(i);
            ema = alpha * s + (1f - alpha) * ema;
            sum += s;
        }
        float mean = sum / samples.size();
        float var = 0f;
        for (float s : samples) {
            float d = s - mean;
            var += d * d;
        }
        float stdDev = (float) Math.sqrt(var / samples.size());
        float learned = clampKml(ema);

        // Confianza 0..98% según cantidad de muestras y estabilidad
        int baseConf = usedFull
                ? Math.min(90, 28 + samples.size() * 14)
                : Math.min(72, 18 + samples.size() * 11);
        float relStd = mean > 0.1f ? (stdDev / mean) : 0.3f;
        int stabilityBonus = relStd < 0.08f ? 8 : (relStd < 0.16f ? 3 : -8);
        int confidence = Math.max(15, Math.min(98, baseConf + stabilityBonus));

        // Tendencia comparando últimas muestras vs anteriores
        String trend;
        if (samples.size() < 2) {
            trend = "Aprendiendo";
        } else {
            int split = samples.size() / 2;
            float prevAvg = 0f, curAvg = 0f;
            for (int i = 0; i < split; i++) prevAvg += samples.get(i);
            prevAvg /= split;
            for (int i = split; i < samples.size(); i++) curAvg += samples.get(i);
            curAvg /= (samples.size() - split);
            float diffPct = prevAvg > 0.1f ? (curAvg - prevAvg) / prevAvg : 0f;
            if (diffPct >= 0.04f) trend = "Mejorando";
            else if (diffPct <= -0.04f) trend = "Bajando";
            else trend = "Estable";
        }

        float usdPerKm = (avgPricePerGal / LITERS_PER_GALLON) / learned;
        return new Stats(learned, usdPerKm, confidence, samples.size(), trend,
                monthUsd, monthLiters, monthFills, avgPricePerGal);
    }

    /** Registra la carga en fuel_log, recalcula rendimiento real y actualiza prefs.kmPerLiter(). */
    static Stats recordFillAndLearn(Context c, LauncherPrefs prefs, float usd, float liters,
                                    int odoKm, boolean fullTank) {
        prefs.addFuelLog(usd, liters, odoKm, fullTank);
        Stats stats = analyze(c, prefs);
        if (stats.confidencePct >= 30 && stats.sampleCount >= 1) {
            prefs.setKmPerLiter(stats.learnedKmPerL);
        }
        return stats;
    }

    private static List<FillEntry> parse(String json, float tankCapacity) {
        List<FillEntry> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return out;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                float lit = (float) o.optDouble("litros", 0.0);
                float usd = (float) o.optDouble("dolares", 0.0);
                int km = o.optInt("km", 0);
                if (lit <= 0f) continue;
                boolean full = o.has("fullTank")
                        ? o.optBoolean("fullTank", true)
                        : (lit >= Math.max(10f, tankCapacity) * 0.45f);
                String fecha = o.optString("fecha", "");
                String mes = o.optString("mes", "");
                if (mes.isEmpty() && fecha.length() >= 7) mes = fecha.substring(0, 7);
                long ts = o.optLong("ts", i);
                out.add(new FillEntry(fecha, mes, usd, lit, km, full, ts));
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static float clampKml(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v) || v <= 0f) return LauncherPrefs.KM_PER_LITER;
        return Math.max(MIN_VALID_KML, Math.min(MAX_VALID_KML, v));
    }

    static String formatSummary(Stats s) {
        return String.format(Locale.US, "%.1f km/gal (%.1f km/L) · %s (%d%%)",
                s.learnedKmPerGal, s.learnedKmPerL, s.trend, s.confidencePct);
    }
}
