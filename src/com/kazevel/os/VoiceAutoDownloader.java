package com.kazevel.os;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

/**
 * Descarga automáticamente la voz neural activa en segundo plano cuando el launcher detecta
 * conexión a internet (útil porque las voces ya no se empaquetan dentro del APK).
 * Incluye control de reintentos y estado visible para Ajustes / Banner.
 */
final class VoiceAutoDownloader {

    private static final String TAG = "VoiceAutoDL";
    private static final long RETRY_COOLDOWN_MS = 10L * 60_000L; // 10 min tras un fallo

    private static volatile boolean downloading;
    private static volatile int progressPct;
    private static volatile String statusText = "";
    private static volatile long lastFailAtMs;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private VoiceAutoDownloader() { }

    static boolean isDownloading() { return downloading; }
    static int progress() { return progressPct; }
    static String status() { return statusText; }

    static void ensureIfNeeded(final Context c, final boolean force) {
        final Context app = c.getApplicationContext();
        final LauncherPrefs prefs = new LauncherPrefs(app);
        // En el APK ultraligero (sin Sherpa-ONNX integrado) no descargamos modelos de 20 MB sin consentimiento.
        if (!VoiceManager.isNeuralEngineAvailable(app)) return;
        if (!force && !prefs.neuralVoiceOptIn()) return;
        final String voiceId = prefs.selectedVoiceId();
        if (VoiceManager.isInstalled(app, voiceId)) return;
        if (!RemoteManager.isOnline(app)) return;
        if (downloading) return;
        long now = System.currentTimeMillis();
        if (!force && lastFailAtMs > 0L && now - lastFailAtMs < RETRY_COOLDOWN_MS) return;

        final VoiceManager.VoiceInfo info = VoiceManager.findCatalogInfo(voiceId);
        if (info == null) return;

        downloading = true;
        progressPct = 0;
        statusText = "Preparando voz " + info.title + "…";
        Log.i(TAG, "Iniciando descarga automática de voz: " + info.id);

        VoiceManager.downloadVoice(app, info, new VoiceManager.DownloadListener() {
            @Override
            public void onProgress(int percent, String status) {
                progressPct = percent;
                statusText = status;
            }

            @Override
            public void onFinished(boolean ok, String message) {
                downloading = false;
                if (ok) {
                    lastFailAtMs = 0L;
                    progressPct = 100;
                    statusText = "Voz lista";
                    VoiceAnnouncer.resetCache(app);
                    TtsClient.get(app).resetGuard();
                    main.post(() -> Toast.makeText(app, "Voz descargada y lista: " + info.title, Toast.LENGTH_SHORT).show());
                } else {
                    lastFailAtMs = System.currentTimeMillis();
                    statusText = message;
                    Log.w(TAG, "Descarga automática falló: " + message);
                }
            }
        });
    }
}
