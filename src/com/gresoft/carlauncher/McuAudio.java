package com.gresoft.carlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.media.AudioManager;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.provider.Settings;
import android.util.Log;

/**
 * Controlador compartido del volumen real del amplificador/MCU (Jancar IAudio + mcu_system_volume)
 * con respaldo en AudioManager.STREAM_MUSIC. Lo comparten SpeedVolume (SCV) y SppRemoteService.
 */
final class McuAudio {

    private static final String TAG = "McuAudio";
    private static final String KEY_MCU_VOL = "mcu_system_volume";
    private static final String KEY_MCU_MAX = "mcu_max_volume";
    private static final String ACTION_AUDIO = "com.jancar.services.action.audio";
    private static final String PKG_SERVICES = "com.jancar.services";
    private static final String DESC_IAUDIO = "com.jancar.services.audio.IAudio";
    private static final int TX_GET_PARAM = 8;
    private static final int TX_SET_PARAM = 9;
    private static final int TX_GET_ACTIVE_VOLUME_ID = 0x2b;
    private static final int TX_GET_MASTER_MAX = 0x2d;
    private static final int PARAM_VOLUME_MASTER = 10;

    private static McuAudio instance;

    static synchronized McuAudio get(Context c) {
        if (instance == null) instance = new McuAudio(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final AudioManager am;
    private IBinder audioBinder;
    private boolean audioBound;
    private int lastNonZeroVol = -1;

    private McuAudio(Context c) {
        ctx = c;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        bindAudioService();
    }

    synchronized void bindIfNeeded() {
        if (audioBinder == null || !audioBinder.isBinderAlive()) {
            audioBound = false;
            bindAudioService();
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

    private final ServiceConnection audioConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            audioBinder = service;
            Log.i(TAG, "IAudio conectado: vol=" + getIAudioVolume() + " max=" + readMaxVolume());
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            audioBinder = null;
            audioBound = false;
        }
    };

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
        setIAudioVolume(clamped);
        try {
            Settings.System.putInt(ctx.getContentResolver(), KEY_MCU_VOL, clamped);
        } catch (Exception ignored) { }
        int after = readMcuVolume();
        return after >= 0 ? after : clamped;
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
            if (clamped > 0) lastNonZeroVol = clamped;
            return writeMcuVolume(clamped);
        }
        if (am != null) {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int clamped = Math.max(0, Math.min(max, target));
            if (clamped > 0) lastNonZeroVol = clamped;
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0);
            } catch (Exception ignored) { }
            return am.getStreamVolume(AudioManager.STREAM_MUSIC);
        }
        return 0;
    }

    synchronized int stepVolume(int delta) {
        int cur = getVolume();
        if (cur <= 0 && delta > 0 && lastNonZeroVol > 0) {
            // Si estaba silenciado con mute y suben 1 paso, restaurar suavemente o subir desde 0
            return setVolume(Math.min(getMaxVolume(), cur + delta));
        }
        return setVolume(cur + delta);
    }

    synchronized boolean isMuted() {
        return getVolume() <= 0;
    }

    synchronized int toggleMute() {
        return setMute(!isMuted());
    }

    synchronized int setMute(boolean mute) {
        int cur = getVolume();
        if (mute) {
            if (cur > 0) lastNonZeroVol = cur;
            return setVolume(0);
        }
        int restore = lastNonZeroVol > 0 ? lastNonZeroVol : Math.max(1, getMaxVolume() / 3);
        return cur == 0 ? setVolume(restore) : cur;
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

    private int getIAudioVolume() {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return -1;
        int volId = getActiveVolumeId();
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_IAUDIO);
            data.writeInt(volId);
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

    private void setIAudioVolume(int value) {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return;
        int activeId = getActiveVolumeId();
        int[] ids = activeId == PARAM_VOLUME_MASTER
                ? new int[]{PARAM_VOLUME_MASTER}
                : new int[]{activeId, PARAM_VOLUME_MASTER};
        for (int id : ids) {
            Parcel data = Parcel.obtain(), reply = Parcel.obtain();
            try {
                data.writeInterfaceToken(DESC_IAUDIO);
                data.writeInt(id);
                data.writeInt(value);
                s.transact(TX_SET_PARAM, data, reply, 0);
                reply.readException();
            } catch (RemoteException ignored) {
            } finally {
                data.recycle();
                reply.recycle();
            }
        }
    }
}
