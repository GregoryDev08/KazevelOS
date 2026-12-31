package com.kazevel.air.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FuelIntelligenceTest {

    @Test
    fun coldStartReturnsFallbackAndZeroConfidence() {
        val fills = listOf(
            FuelFillEntry("2026-12-01", "2026-12", 15f, 18.2f, 100000, fullTank = true, ts = 1L)
        )
        val res = FuelIntelligence.analyze(fills, fallbackKmPerL = 11.5f, defaultPricePerGal = 3.12f, monthKey = "2026-12")
        assertEquals(11.5f, res.learnedKmPerL, 0.01f)
        assertEquals(0, res.confidencePct)
        assertEquals(0, res.sampleCount)
        assertEquals("Aprendiendo", res.trend)
        assertEquals(15f, res.monthUsd, 0.01f)
        assertEquals(1, res.monthFills)
    }

    @Test
    fun fullToFullAccumulatesIntermediatePartialFill() {
        // Inicio lleno en 10000 km; carga parcial de 10 L en 10200; lleno con 20 L en 10360 -> 360 / 30 = 12.0 km/L
        val fills = listOf(
            FuelFillEntry("2026-12-01", "2026-12", 30f, 35f, 10000, fullTank = true, ts = 1L),
            FuelFillEntry("2026-12-05", "2026-12", 8.2f, 10f, 10200, fullTank = false, ts = 2L),
            FuelFillEntry("2026-12-10", "2026-12", 16.4f, 20f, 10360, fullTank = true, ts = 3L)
        )
        val res = FuelIntelligence.analyze(fills, fallbackKmPerL = 9.0f, monthKey = "2026-12")
        assertEquals(12.0f, res.learnedKmPerL, 0.05f)
        assertEquals(1, res.sampleCount)
        assertTrue(res.confidencePct >= 30)
        assertEquals("Tanque lleno real", res.modeLabel)
    }

    @Test
    fun partialOnlyRollingWindowEstimatesRealEfficiency() {
        // Solo cargas parciales: 12L -> 150km, 12L -> 150km, 12L -> 150km => ~12.5 km/L
        val fills = listOf(
            FuelFillEntry("2026-12-01", "2026-12", 10f, 12f, 50000, fullTank = false, ts = 1L),
            FuelFillEntry("2026-12-04", "2026-12", 10f, 12f, 50150, fullTank = false, ts = 2L),
            FuelFillEntry("2026-12-07", "2026-12", 10f, 12f, 50300, fullTank = false, ts = 3L),
            FuelFillEntry("2026-12-10", "2026-12", 10f, 12f, 50450, fullTank = false, ts = 4L)
        )
        val res = FuelIntelligence.analyze(fills, fallbackKmPerL = 10.0f, monthKey = "2026-12")
        assertEquals(12.5f, res.learnedKmPerL, 0.1f)
        assertEquals("Ventana parcial", res.modeLabel)
        assertTrue(res.confidencePct >= 25)
    }

    @Test
    fun rejectsAbsurdOutliers() {
        val fills = listOf(
            FuelFillEntry("2026-12-01", "2026-12", 30f, 35f, 10000, fullTank = true, ts = 1L),
            // Salto absurdo de odómetro (10000 km con 10 L = 1000 km/L)
            FuelFillEntry("2026-12-02", "2026-12", 8f, 10f, 20000, fullTank = true, ts = 2L),
            // Intervalo real después: 240 km / 20 L = 12 km/L
            FuelFillEntry("2026-12-08", "2026-12", 16f, 20f, 20240, fullTank = true, ts = 3L)
        )
        val res = FuelIntelligence.analyze(fills, fallbackKmPerL = 10.0f, monthKey = "2026-12")
        assertEquals(12.0f, res.learnedKmPerL, 0.05f)
        assertEquals(1, res.sampleCount)
    }

    @Test
    fun detectsImprovingTrendAndPredictsUsdRange() {
        val fills = listOf(
            FuelFillEntry("2026-11-01", "2026-11", 30f, 36f, 10000, fullTank = true, ts = 1L),
            FuelFillEntry("2026-11-10", "2026-11", 25f, 30f, 10300, fullTank = true, ts = 2L), // 10.0 km/L
            FuelFillEntry("2026-11-20", "2026-11", 25f, 30f, 10600, fullTank = true, ts = 3L), // 10.0 km/L
            FuelFillEntry("2026-12-01", "2026-12", 25f, 30f, 10990, fullTank = true, ts = 4L), // 13.0 km/L
            FuelFillEntry("2026-12-10", "2026-12", 25f, 30f, 11380, fullTank = true, ts = 5L)  // 13.0 km/L
        )
        val res = FuelIntelligence.analyze(fills, fallbackKmPerL = 10.0f, defaultPricePerGal = 3.15f, monthKey = "2026-12")
        assertEquals("Mejorando", res.trend)
        val predKm10 = res.predictKmForUsd(10f, 3.15f)
        assertTrue("Expected > 110 km for $10, got $predKm10", predKm10 > 110)
    }

    @Test
    fun exposesRecentSamplesAndBuildsMonthlyReport() {
        val fills = listOf(
            FuelFillEntry("2026-12-01", "2026-12", 25f, 30f, 10000, fullTank = true, ts = 1L),
            FuelFillEntry("2026-12-08", "2026-12", 25f, 30f, 10330, fullTank = true, ts = 2L),
            FuelFillEntry("2026-12-15", "2026-12", 25f, 30f, 10690, fullTank = true, ts = 3L)
        )
        val res = FuelIntelligence.analyze(fills, fallbackKmPerL = 10.0f, monthKey = "2026-12")
        assertEquals(2, res.recentSamplesKmPerGal.size)
        val report = FuelIntelligence.buildMonthlyReportText("Mi Civic", 10690L, res, 4, 142.5)
        assertTrue(report.contains("Mi Civic"))
        assertTrue(report.contains("km/gal"))
        assertTrue(report.contains("142.50 km"))
    }
}
