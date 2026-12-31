package com.kazevel.air.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class FuelFillEntry(
    val fecha: String,
    val mes: String,
    val dollars: Float,
    val liters: Float,
    val km: Int,
    val fullTank: Boolean = true,
    val ts: Long = System.currentTimeMillis()
)

data class FuelAnalysis(
    val learnedKmPerL: Float,
    val learnedKmPerGal: Float,
    val litersPer100Km: Float,
    val avgUsdPerKm: Float,
    val confidencePct: Int,
    val sampleCount: Int,
    val trend: String,
    val monthUsd: Float,
    val monthLiters: Float,
    val monthFills: Int,
    val avgPricePerGal: Float,
    val modeLabel: String,
    val recentSamplesKmPerGal: List<Float> = emptyList()
) {
    fun predictKmForUsd(dollars: Float, pricePerGal: Float = avgPricePerGal): Int {
        val p = if (pricePerGal > 0.1f) pricePerGal else avgPricePerGal
        if (dollars <= 0f || p <= 0.1f) return 0
        val gallons = dollars / p
        return (gallons * learnedKmPerGal).roundToInt().coerceAtLeast(0)
    }

    fun predictKmForLiters(liters: Float): Int {
        if (liters <= 0f) return 0
        return (liters * learnedKmPerL).roundToInt().coerceAtLeast(0)
    }
}

/**
 * Motor adaptativo de rendimiento real de combustible.
 * Aprende dinámicamente de cada tanqueada (tanque lleno -> lleno con EMA,
 * o ventana móvil para recargas parciales) y descarta valores atípicos.
 */
object FuelIntelligence {
    const val LITERS_PER_GALLON = 3.7854118f
    private const val MIN_VALID_KML = 3.0f
    private const val MAX_VALID_KML = 38.0f

    fun currentMonthKey(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM", Locale.US).format(Date(nowMs))

    fun currentDateKey(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

    fun parseJson(json: String, tankCapacity: Float = 45f): List<FuelFillEntry> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val lit = o.optDouble("litros", o.optDouble("liters", 0.0)).toFloat()
                    if (lit <= 0f) continue
                    val usd = o.optDouble("dolares", o.optDouble("dollars", 0.0)).toFloat()
                    val km = o.optInt("km", o.optInt("odoKm", 0))
                    val full = if (o.has("fullTank")) {
                        o.optBoolean("fullTank", true)
                    } else {
                        lit >= tankCapacity.coerceAtLeast(10f) * 0.45f
                    }
                    val fecha = o.optString("fecha", "")
                    val mes = o.optString("mes", "").ifBlank {
                        if (fecha.length >= 7) fecha.substring(0, 7) else ""
                    }
                    val ts = o.optLong("ts", i.toLong())
                    add(FuelFillEntry(fecha, mes, usd, lit, km, full, ts))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun toJson(entries: List<FuelFillEntry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("fecha", e.fecha)
                    .put("mes", e.mes)
                    .put("dolares", (e.dollars * 100f).roundToInt() / 100.0)
                    .put("litros", (e.liters * 100f).roundToInt() / 100.0)
                    .put("km", e.km)
                    .put("fullTank", e.fullTank)
                    .put("ts", e.ts)
            )
        }
        return arr.toString()
    }

    fun analyze(
        fills: List<FuelFillEntry>,
        fallbackKmPerL: Float = 11.5f,
        defaultPricePerGal: Float = 3.12f,
        monthKey: String = currentMonthKey()
    ): FuelAnalysis {
        val safeFallback = clampKml(fallbackKmPerL)
        val safePrice = if (defaultPricePerGal > 0.1f) defaultPricePerGal else 3.12f

        var monthUsd = 0f
        var monthLiters = 0f
        var monthFills = 0
        var totalUsdWithLit = 0f
        var totalLitWithUsd = 0f

        for (e in fills) {
            if (e.mes == monthKey) {
                monthUsd += e.dollars
                monthLiters += e.liters
                monthFills++
            }
            if (e.dollars > 0f && e.liters > 0.05f) {
                totalUsdWithLit += e.dollars
                totalLitWithUsd += e.liters
            }
        }
        val avgPricePerGal = if (totalLitWithUsd > 0.1f) {
            totalUsdWithLit / (totalLitWithUsd / LITERS_PER_GALLON)
        } else {
            safePrice
        }

        if (fills.size < 2) {
            val usdPerKm = (avgPricePerGal / LITERS_PER_GALLON) / safeFallback
            return FuelAnalysis(
                learnedKmPerL = safeFallback,
                learnedKmPerGal = safeFallback * LITERS_PER_GALLON,
                litersPer100Km = 100f / safeFallback,
                avgUsdPerKm = usdPerKm,
                confidencePct = 0,
                sampleCount = 0,
                trend = "Aprendiendo",
                monthUsd = monthUsd,
                monthLiters = monthLiters,
                monthFills = monthFills,
                avgPricePerGal = avgPricePerGal,
                modeLabel = "Estimación inicial"
            )
        }

        val sorted = fills.sortedWith(compareBy<FuelFillEntry> { it.km }.thenBy { it.ts })

        // 1) Intervalos tanque lleno -> lleno (acumulando cargas parciales intermedias)
        val fullSamples = mutableListOf<Float>()
        var lastFullKm = -1
        var accLiters = 0f
        for (e in sorted) {
            if (e.km <= 0 || e.liters <= 0.05f) continue
            if (lastFullKm >= 0) {
                accLiters += e.liters
                if (e.fullTank) {
                    val deltaKm = e.km - lastFullKm
                    if (deltaKm >= 20 && accLiters >= 0.5f) {
                        val kml = deltaKm / accLiters
                        if (kml in MIN_VALID_KML..MAX_VALID_KML) fullSamples.add(kml)
                    }
                    lastFullKm = e.km
                    accLiters = 0f
                }
            } else if (e.fullTank) {
                lastFullKm = e.km
                accLiters = 0f
            }
        }

        val samples: List<Float>
        val alpha: Float
        val usedFull: Boolean
        if (fullSamples.isNotEmpty()) {
            samples = fullSamples
            alpha = 0.35f
            usedFull = true
        } else {
            // 2) Ventana móvil de cargas parciales (últimas 4 cargas con odómetro creciente)
            val valid = mutableListOf<FuelFillEntry>()
            for (e in sorted) {
                if (e.km > 0 && e.liters > 0.05f && (valid.isEmpty() || e.km > valid.last().km)) {
                    valid.add(e)
                }
            }
            val partialSamples = mutableListOf<Float>()
            if (valid.size >= 3) {
                for (end in 2 until valid.size) {
                    val start = (end - 3).coerceAtLeast(0)
                    val dKm = valid[end].km - valid[start].km
                    var sumL = 0f
                    for (j in start until end) sumL += valid[j].liters
                    if (dKm >= 30 && sumL >= 1.5f) {
                        val kml = dKm / sumL
                        if (kml in MIN_VALID_KML..MAX_VALID_KML) partialSamples.add(kml)
                    }
                }
            }
            samples = partialSamples
            alpha = 0.22f
            usedFull = false
        }

        if (samples.isEmpty()) {
            val usdPerKm = (avgPricePerGal / LITERS_PER_GALLON) / safeFallback
            return FuelAnalysis(
                learnedKmPerL = safeFallback,
                learnedKmPerGal = safeFallback * LITERS_PER_GALLON,
                litersPer100Km = 100f / safeFallback,
                avgUsdPerKm = usdPerKm,
                confidencePct = 0,
                sampleCount = 0,
                trend = "Aprendiendo",
                monthUsd = monthUsd,
                monthLiters = monthLiters,
                monthFills = monthFills,
                avgPricePerGal = avgPricePerGal,
                modeLabel = "Faltan datos válidos"
            )
        }

        // EMA cronológica
        var ema = samples[0]
        for (i in 1 until samples.size) {
            ema = alpha * samples[i] + (1f - alpha) * ema
        }
        val mean = samples.average().toFloat()
        val variance = samples.map { (it - mean) * (it - mean) }.average().toFloat()
        val stdDev = sqrt(variance)
        val learned = clampKml(ema)

        val baseConf = if (usedFull) {
            (28 + samples.size * 14).coerceAtMost(90)
        } else {
            (18 + samples.size * 11).coerceAtMost(72)
        }
        val relStd = if (mean > 0.1f) stdDev / mean else 0.3f
        val bonus = when {
            relStd < 0.08f -> 8
            relStd < 0.16f -> 3
            else -> -8
        }
        val confidence = (baseConf + bonus).coerceIn(15, 98)

        val trend = if (samples.size < 2) {
            "Aprendiendo"
        } else {
            val split = samples.size / 2
            val prevAvg = samples.subList(0, split).average().toFloat()
            val curAvg = samples.subList(split, samples.size).average().toFloat()
            val diffPct = if (prevAvg > 0.1f) (curAvg - prevAvg) / prevAvg else 0f
            when {
                diffPct >= 0.04f -> "Mejorando"
                diffPct <= -0.04f -> "Bajando"
                else -> "Estable"
            }
        }

        val usdPerKm = (avgPricePerGal / LITERS_PER_GALLON) / learned
        return FuelAnalysis(
            learnedKmPerL = learned,
            learnedKmPerGal = learned * LITERS_PER_GALLON,
            litersPer100Km = 100f / learned,
            avgUsdPerKm = usdPerKm,
            confidencePct = confidence,
            sampleCount = samples.size,
            trend = trend,
            monthUsd = monthUsd,
            monthLiters = monthLiters,
            monthFills = monthFills,
            avgPricePerGal = avgPricePerGal,
            modeLabel = if (usedFull) "Tanque lleno real" else "Ventana parcial",
            recentSamplesKmPerGal = samples.takeLast(8).map { it * LITERS_PER_GALLON }
        )
    }

    fun buildMonthlyReportText(
        vehicleName: String,
        odoKm: Long,
        analysis: FuelAnalysis,
        recentTripsCount: Int,
        recentTripsKm: Double
    ): String {
        val monthGal = analysis.monthLiters / LITERS_PER_GALLON
        val name = vehicleName.ifBlank { "Mi Vehículo" }
        return buildString {
            appendLine("📋 Reporte Mensual · Kazevel Air")
            appendLine("Vehículo: $name")
            if (odoKm > 0) appendLine("Odómetro actual: %,d km".format(Locale.US, odoKm))
            appendLine()
            appendLine("⛽ Combustible (${currentMonthKey()}):")
            appendLine("• Gasto total: $%.2f (%d cargas)".format(Locale.US, analysis.monthUsd, analysis.monthFills))
            appendLine("• Volumen: %.2f gal (%.1f L)".format(Locale.US, monthGal, analysis.monthLiters))
            appendLine("• Rendimiento real: %.1f km/gal (%.1f km/L)".format(Locale.US, analysis.learnedKmPerGal, analysis.learnedKmPerL))
            appendLine("• Costo estimado: $%.2f / km · %s (%d%%)".format(Locale.US, analysis.avgUsdPerKm, analysis.trend, analysis.confidencePct))
            appendLine()
            appendLine("🛣 Viajes sincronizados: %d (%.2f km)".format(Locale.US, recentTripsCount, recentTripsKm))
        }.trim()
    }

    private fun clampKml(v: Float): Float {
        if (v.isNaN() || v.isInfinite() || v <= 0f) return 11.5f
        return v.coerceIn(MIN_VALID_KML, MAX_VALID_KML)
    }
}
