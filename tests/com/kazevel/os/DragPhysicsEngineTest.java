package com.kazevel.os;

import java.util.ArrayList;
import java.util.List;

/** Pruebas unitarias de DragPhysicsEngine (0-100, 1/4 milla, arbol de salida, PB/avg/delta). */
public final class DragPhysicsEngineTest {

    private static void check(boolean c, String msg) {
        if (!c) throw new AssertionError("FALLO DragPhysics: " + msg);
    }

    public static void main(String[] args) {
        // 1. 0-100 km/h simulado (aceleracion constante 10 km/h cada 0.5 s => 100 km/h en 5.0 s)
        DragPhysicsEngine e1 = new DragPhysicsEngine();
        e1.setMode(DragPhysicsEngine.Mode.ZERO_TO_100);
        e1.arm(false, 0L);
        e1.feed(0f, 0L);
        check(e1.getState() == DragPhysicsEngine.State.ARMED, "armed at 0");
        e1.feed(5f, 100L);
        check(e1.getState() == DragPhysicsEngine.State.RUNNING, "launched at 5 km/h");
        long t = 100L;
        for (int s = 10; s <= 105; s += 5) {
            t += 250L;
            e1.feed((float) s, t);
        }
        check(e1.getState() == DragPhysicsEngine.State.FINISHED, "finished 0-100");
        check(e1.getSplit60Ms() > 0 && e1.getSplit100Ms() > e1.getSplit60Ms(), "splits ordered");
        check(e1.getPeakG() > 0.3f, "peakG positive: " + e1.getPeakG());
        System.out.println("PASS [1/3] 0-100 km/h: " + DragPhysicsEngine.formatTime(e1.getElapsedMs()));

        // 2. 1/4 de milla (402.336 m) a velocidad constante 144 km/h (40 m/s => ~10.06 s)
        DragPhysicsEngine e2 = new DragPhysicsEngine();
        e2.setMode(DragPhysicsEngine.Mode.QUARTER_MILE);
        e2.arm(false, 0L);
        e2.feed(144f, 0L); // dispara RUNNING
        for (long ms = 100L; ms <= 12000L && e2.getState() == DragPhysicsEngine.State.RUNNING; ms += 100L) {
            e2.feed(144f, ms);
        }
        check(e2.getState() == DragPhysicsEngine.State.FINISHED, "finished 1/4 mile");
        check(e2.getDistanceM() >= 402.3f, "dist >= 402.3: " + e2.getDistanceM());
        check(e2.getSplitEighthMs() > 0 && e2.getSplitQuarterMs() > e2.getSplitEighthMs(), "1/8 & 1/4 splits");
        check(Math.abs(e2.getElapsedMs() - 10100L) <= 250L, "elapsed ~10.1s got " + e2.getElapsedMs());
        System.out.println("PASS [2/3] 1/4 de milla: " + DragPhysicsEngine.formatTime(e2.getElapsedMs()));

        // 3. Historial PB, promedio y delta
        List<DragPhysicsEngine.RunResult> runs = new ArrayList<DragPhysicsEngine.RunResult>();
        runs.add(new DragPhysicsEngine.RunResult(DragPhysicsEngine.Mode.ZERO_TO_100, 8200, 4000, 8200, -1, -1, 108f, 102f, 120f, -1, 0.55f, 1));
        runs.add(new DragPhysicsEngine.RunResult(DragPhysicsEngine.Mode.ZERO_TO_100, 7900, 3800, 7900, -1, -1, 112f, 104f, 118f, -1, 0.60f, 2));
        DragPhysicsEngine.HistoryStats hs = DragPhysicsEngine.HistoryStats.compute(runs, DragPhysicsEngine.Mode.ZERO_TO_100);
        check(hs.count == 2 && hs.bestMs == 7900 && hs.averageMs == 8050 && hs.deltaVsBestMs == -300, "history stats");
        check(hs.bestTopSpeedKmh == 112f, "best top speed");
        System.out.println("PASS [3/3] Estadisticas PB/Promedio/Delta: " + DragPhysicsEngine.formatDelta(hs.deltaVsBestMs));

        System.out.println("RESULTADO DragPhysicsEngineTest: 3/3 pruebas aprobadas.");
    }
}
