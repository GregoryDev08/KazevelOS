package com.kazevel.os;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.media.AudioManager;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.provider.Settings;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Controlador compartido del hardware de audio Jancar:
 * - Volumen maestro real del amplificador MCU (IAudio / mcu_system_volume) con respaldo STREAM_MUSIC.
 * - Mute/Unmute real por hardware (AudioParam$Id.MUTE = 1) para evitar que el dial vuelva a silencio.
 * - Eventos en tiempo real (IAudioCallback: onVolumeBar / onVolumeChanged / onMuteChanged).
 * - Interruptor real del amplificador de potencia externo (ISystem.setExternalPowerAmplifier + external_amp_switch).
 */
final class McuAudio {

    interface VolumeListener {
        void onVolumeEvent(int vol, int max, boolean muted, boolean fromExternal);
    }

    private static final String TAG = "McuAudio";
    private static final String KEY_MCU_VOL = "mcu_system_volume";
    private static final String KEY_MCU_MAX = "mcu_max_volume";
    private static final String KEY_EXTERNAL_AMP = "external_amp_switch";

    private static final String PKG_SERVICES = "com.jancar.services";
    private static final String ACTION_AUDIO = "com.jancar.services.action.audio";
    private static final String DESC_IAUDIO = "com.jancar.services.audio.IAudio";
    private static final String DESC_IAUDIO_CB = "com.jancar.services.audio.IAudioCallback";
    private static final int TX_REGISTER_CB = 2;
    private static final int TX_GET_PARAM = 8;
    private static final int TX_SET_PARAM = 9;
    private static final int TX_HIDE_VOLUME_BAR = 40;
    private static final int TX_GET_ACTIVE_VOLUME_ID = 0x2b;
    private static final int TX_GET_MASTER_MAX = 0x2d;

    // AudioParam$Id confirmados desde ivi-settings.apk
    private static final int PARAM_MUTE = 1;
    private static final int PARAM_MUTE_SECONDARY = 2;
    private static final int PARAM_VOLUME_MASTER = 10;
    private static final int PARAM_CAR_AMP_MUTE = 108;

    private static final int CB_VOLUME_CHANGED = 1;
    private static final int CB_MUTE_CHANGED = 2;
    private static final int CB_VOLUME_BAR = 3;

    private static final String ACTION_SYSTEM = "com.jancar.services.action.system";
    private static final String DESC_ISYSTEM = "com.jancar.services.system.ISystem";
    private static final int TX_SET_EXTERNAL_AMP = 36;

    private static McuAudio instance;

    static synchronized McuAudio get(Context c) {
        if (instance == null) instance = new McuAudio(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final AudioManager am;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<VolumeListener> listeners = new ArrayList<>();

    private IBinder audioBinder;
    private boolean audioBound;
    private IBinder systemBinder;
    private boolean systemBound;
    private int lastNonZeroVol = 10;
    private volatile boolean hardwareMuted;
    private volatile Boolean localAmpState;
    private volatile Boolean pendingAmpWrite;
    private int lastGlobalAmpVal = -1;
    private volatile long lastLocalWriteMs;
    private volatile long lastHideBarMs;
    private volatile int lastLocalVol = -1;

    private McuAudio(Context c) {
        ctx = c;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        bindAudioService();
        bindSystemService();
    }

    void addVolumeListener(VolumeListener l) {
        synchronized (listeners) {
            if (!listeners.contains(l)) listeners.add(l);
        }
        bindIfNeeded();
    }

    void removeVolumeListener(VolumeListener l) {
        synchronized (listeners) {
            listeners.remove(l);
        }
    }

    private void notifyVolume(final int vol, final int max, final boolean muted, final boolean fromExternal) {
        main.post(() -> {
            List<VolumeListener> snap;
            synchronized (listeners) {
                snap = new ArrayList<>(listeners);
            }
            for (VolumeListener l : snap) l.onVolumeEvent(vol, max, muted, fromExternal);
        });
    }

    synchronized void bindIfNeeded() {
        if (audioBinder == null || !audioBinder.isBinderAlive()) {
            audioBound = false;
            bindAudioService();
        }
        if (systemBinder == null || !systemBinder.isBinderAlive()) {
            systemBound = false;
            bindSystemService();
        }
    }

    private void bindAudioService() {
        if (audioBound) return;
        try {
            Intent i = new Intent(ACTION_AUDIO).setPackage(PKG_SERVICES);
            audioBound = ctx.bindService(i, audioConn, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            Log.w(TAG, "No se pudo enlazar IAudio", e);
        }
    }

    private void bindSystemService() {
        if (systemBound) return;
        try {
            Intent i = new Intent(ACTION_SYSTEM).setPackage(PKG_SERVICES);
            systemBound = ctx.bindService(i, systemConn, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            Log.w(TAG, "No se pudo enlazar ISystem", e);
        }
    }

    private final ServiceConnection audioConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            audioBinder = service;
            registerAudioCallback();
            int cur = getIAudioVolume();
            int muteState = getIAudioParam(PARAM_MUTE);
            if (cur > 0) lastNonZeroVol = cur;
            hardwareMuted = muteState == 1;
            Log.i(TAG, "IAudio conectado: vol=" + cur + " max=" + readMaxVolume() + " mute=" + muteState);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            audioBinder = null;
            audioBound = false;
        }
    };

    private final ServiceConnection systemConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            systemBinder = service;
            Boolean pending = pendingAmpWrite;
            if (pending != null) {
                pendingAmpWrite = null;
                boolean ok = transactExternalAmp(service, pending);
                Log.i(TAG, "ISystem conectado: aplicado pendiente amp=" + (pending ? "ON" : "OFF") + " ok=" + ok);
            } else {
                Log.i(TAG, "ISystem conectado: amp=" + isExternalAmpOn());
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            systemBinder = null;
            systemBound = false;
        }
    };

    private void registerAudioCallback() {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_IAUDIO);
            data.writeStrongBinder(audioCallback);
            s.transact(TX_REGISTER_CB, data, reply, 0);
            reply.readException();
        } catch (Exception e) {
            Log.w(TAG, "registerCallback fallo", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private final Binder audioCallback = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code >= 1 && code <= 5) {
                try {
                    data.enforceInterface(DESC_IAUDIO_CB);
                    long now = System.currentTimeMillis();
                    boolean isSelfEcho = (now - lastLocalWriteMs) < 450L;

                    if (code == CB_VOLUME_CHANGED) {
                        int paramId = data.readInt();
                        int val = data.readInt();
                        int activeId = getActiveVolumeId();
                        if (paramId == PARAM_VOLUME_MASTER || paramId == activeId) {
                            if (val > 0) lastNonZeroVol = val;
                            if (!isSelfEcho) {
                                int max = Math.max(1, readMaxVolume());
                                notifyVolume(val, max, hardwareMuted || val <= 0, true);
                            }
                        }
                    } else if (code == CB_MUTE_CHANGED) {
                        boolean muted = data.readInt() != 0;
                        int paramId = data.readInt();
                        if (paramId != PARAM_MUTE_SECONDARY) {
                            if (isSelfEcho && muted && lastLocalVol > 0) {
                                // Ignorar eco de silencio transitorio justo despues de subir volumen desde el dial
                            } else {
                                hardwareMuted = muted;
                                if (!isSelfEcho) {
                                    notifyVolume(getVolume(), getMaxVolume(), muted, true);
                                }
                            }
                        }
                    } else if (code == CB_VOLUME_BAR) {
                        int paramId = data.readInt();
                        int val = data.readInt();
                        int max = data.readInt();
                        // Jancar envia onVolumeBar(NONE=0, 0, 0) en bucle cuando la barra esta oculta: ignorar siempre
                        if (paramId > 0 && max > 0) {
                            if (val > 0) lastNonZeroVol = val;
                            if (new LauncherPrefs(ctx).volumeHudEnabled() && (now - lastHideBarMs) > 300L) {
                                lastHideBarMs = now;
                                main.post(McuAudio.this::hideSystemVolumeBar);
                            }
                            if (!isSelfEcho) {
                                notifyVolume(val, max, hardwareMuted || val <= 0, true);
                            }
                        }
                    }
                } catch (RuntimeException e) {
                    Log.w(TAG, "callback audio " + code + " ilegible", e);
                }
                if (reply != null && (flags & IBinder.FLAG_ONEWAY) == 0) reply.writeNoException();
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    };

    void hideSystemVolumeBar() {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_IAUDIO);
            s.transact(TX_HIDE_VOLUME_BAR, data, reply, 0);
            reply.readException();
        } catch (Exception ignored) {
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    // ---------- Amplificador de potencia externo ----------

    synchronized boolean isExternalAmpOn() {
        int val = -1;
        try {
            val = Settings.Global.getInt(ctx.getContentResolver(), KEY_EXTERNAL_AMP, -1);
        } catch (Exception ignored) { }

        if (localAmpState == null) {
            boolean init = (val >= 0) ? (val == 1) : new LauncherPrefs(ctx).externalAmpCached();
            localAmpState = init;
            lastGlobalAmpVal = val;
            return init;
        }
        // Si otra app (p. ej. Configuraciones -> Configuracion del coche) cambio external_amp_switch, sincroniza
        if (val >= 0 && val != lastGlobalAmpVal) {
            lastGlobalAmpVal = val;
            localAmpState = (val == 1);
            new LauncherPrefs(ctx).setExternalAmpCached(localAmpState);
        }
        return localAmpState;
    }

    private boolean transactExternalAmp(IBinder sys, boolean on) {
        if (sys == null || !sys.isBinderAlive()) return false;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_ISYSTEM);
            data.writeInt(on ? 1 : 0);
            sys.transact(TX_SET_EXTERNAL_AMP, data, reply, 0);
            reply.readException();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "setExternalPowerAmplifier(" + on + ") fallo", e);
            return false;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    synchronized boolean setExternalAmp(boolean on) {
        // Actualiza estado local primero para que pulsaciones consecutivas no lean un valor viejo de Settings.Global
        localAmpState = on;
        new LauncherPrefs(ctx).setExternalAmpCached(on);

        bindIfNeeded();
        boolean binderOk = transactExternalAmp(systemBinder, on);
        if (!binderOk) {
            pendingAmpWrite = on;
        } else {
            pendingAmpWrite = null;
        }

        // Al encender, asegura limpiar CAR_AMP_MUTE(108) en el DSP/MCU por si quedo silenciado al apagar
        if (on && audioBinder != null && audioBinder.isBinderAlive()) {
            setIAudioParam(PARAM_CAR_AMP_MUTE, 0);
        }

        boolean globalOk = false;
        try {
            globalOk = Settings.Global.putInt(ctx.getContentResolver(), KEY_EXTERNAL_AMP, on ? 1 : 0);
            if (globalOk) lastGlobalAmpVal = on ? 1 : 0;
        } catch (Exception e) {
            Log.d(TAG, "Settings.Global external_amp_switch requiere WRITE_SECURE_SETTINGS");
        }
        Log.i(TAG, "Amplificador externo -> " + (on ? "ON" : "OFF")
                + " (binderOk=" + binderOk + ", globalOk=" + globalOk + ")");
        return binderOk || globalOk;
    }

    synchronized boolean toggleExternalAmp() {
        boolean next = !isExternalAmpOn();
        setExternalAmp(next);
        return next;
    }

    // ---------- Volumen MCU / Stream ----------

    synchronized boolean isMcuAvailable() {
        bindIfNeeded();
        if (getIAudioVolume() >= 0) return true;
        return Settings.System.getInt(ctx.getContentResolver(), KEY_MCU_VOL, -1) >= 0;
    }

    synchronized int readMaxVolume() {
        int mcuMax = Settings.System.getInt(ctx.getContentResolver(), KEY_MCU_MAX, -1);
        if (mcuMax > 0) return mcuMax;
        int masterMax = getIAudioMasterMax();
        if (masterMax > 0) return masterMax;
        return 40;
    }

    synchronized int readMcuVolume() {
        bindIfNeeded();
        int iaudio = getIAudioVolume();
        if (iaudio >= 0) return iaudio;
        return Settings.System.getInt(ctx.getContentResolver(), KEY_MCU_VOL, -1);
    }

    synchronized int writeMcuVolume(int target) {
        int clamped = Math.max(0, Math.min(readMaxVolume(), target));
        lastLocalWriteMs = System.currentTimeMillis();
        lastLocalVol = clamped;
        if (clamped > 0) {
            hardwareMuted = false;
            setIAudioParam(PARAM_MUTE, 0);
            setIAudioParam(PARAM_CAR_AMP_MUTE, 0);
        }
        setIAudioVolume(clamped);
        try {
            Settings.System.putInt(ctx.getContentResolver(), KEY_MCU_VOL, clamped);
        } catch (Exception ignored) { }
        return clamped;
    }

    synchronized int getMaxVolume() {
        if (isMcuAvailable()) return readMaxVolume();
        return am != null ? Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) : 15;
    }

    synchronized int getVolume() {
        int mcu = readMcuVolume();
        if (mcu >= 0) return mcu;
        return am != null ? am.getStreamVolume(AudioManager.STREAM_MUSIC) : 0;
    }

    synchronized int setVolume(int target) {
        if (isMcuAvailable()) {
            int max = readMaxVolume();
            int clamped = Math.max(0, Math.min(max, target));
            if (clamped > 0) {
                lastNonZeroVol = clamped;
                hardwareMuted = false;
            }
            int applied = writeMcuVolume(clamped);
            notifyVolume(applied, max, applied <= 0, false);
            return applied;
        }
        if (am != null) {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int clamped = Math.max(0, Math.min(max, target));
            lastLocalWriteMs = System.currentTimeMillis();
            lastLocalVol = clamped;
            if (clamped > 0) {
                lastNonZeroVol = clamped;
                hardwareMuted = false;
            }
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0);
            } catch (Exception ignored) { }
            int applied = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            notifyVolume(applied, max, applied <= 0, false);
            return applied;
        }
        return 0;
    }

    synchronized int stepVolume(int delta) {
        int cur = hardwareMuted ? 0 : getVolume();
        if (hardwareMuted && delta > 0) {
            int target = Math.max(1, lastNonZeroVol > 0 ? lastNonZeroVol : delta);
            setMute(false);
            return setVolume(Math.min(getMaxVolume(), target));
        }
        return setVolume(cur + delta);
    }

    synchronized boolean isMuted() {
        return hardwareMuted || getVolume() <= 0;
    }

    synchronized int toggleMute() {
        return setMute(!isMuted());
    }

    synchronized int setMute(boolean mute) {
        int cur = getVolume();
        lastLocalWriteMs = System.currentTimeMillis();
        if (mute) {
            if (cur > 0) lastNonZeroVol = cur;
            hardwareMuted = true;
            lastLocalVol = 0;
            if (isMcuAvailable()) {
                setIAudioParam(PARAM_MUTE, 1);
            } else if (am != null) {
                try { am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0); } catch (Exception ignored) { }
            }
            notifyVolume(0, getMaxVolume(), true, false);
            return 0;
        }
        hardwareMuted = false;
        int restore = lastNonZeroVol > 0 ? lastNonZeroVol : Math.max(1, getMaxVolume() / 3);
        lastLocalVol = restore;
        if (isMcuAvailable()) {
            setIAudioParam(PARAM_MUTE, 0);
            setIAudioParam(PARAM_CAR_AMP_MUTE, 0);
            setIAudioVolume(restore);
        } else if (am != null) {
            try { am.setStreamVolume(AudioManager.STREAM_MUSIC, restore, 0); } catch (Exception ignored) { }
        }
        notifyVolume(restore, getMaxVolume(), false, false);
        return restore;
    }

    synchronized AudioManager audioManager() {
        return am;
    }

    private int getActiveVolumeId() {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return PARAM_VOLUME_MASTER;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_IAUDIO);
            s.transact(TX_GET_ACTIVE_VOLUME_ID, data, reply, 0);
            reply.readException();
            int id = reply.readInt();
            return id > 0 ? id : PARAM_VOLUME_MASTER;
        } catch (Exception e) {
            return PARAM_VOLUME_MASTER;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private int getIAudioMasterMax() {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return -1;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_IAUDIO);
            s.transact(TX_GET_MASTER_MAX, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (Exception e) {
            return -1;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private int getIAudioParam(int paramId) {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return -1;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_IAUDIO);
            data.writeInt(paramId);
            s.transact(TX_GET_PARAM, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (Exception e) {
            return -1;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private int getIAudioVolume() {
        return getIAudioParam(getActiveVolumeId());
    }

    private void setIAudioParam(int paramId, int value) {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_IAUDIO);
            data.writeInt(paramId);
            data.writeInt(value);
            s.transact(TX_SET_PARAM, data, reply, 0);
            reply.readException();
        } catch (RemoteException ignored) {
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void setIAudioVolume(int value) {
        int activeId = getActiveVolumeId();
        if (activeId != PARAM_VOLUME_MASTER) {
            setIAudioParam(activeId, value);
        }
        setIAudioParam(PARAM_VOLUME_MASTER, value);
    }
}
