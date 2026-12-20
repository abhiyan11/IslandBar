package com.islandbar;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;

import java.util.List;

/**
 * Everything AQUA reacts to, purely event driven: no polling and no signal-strength listening
 * (those keep the radio and CPU awake). Shared by the overlay and the settings screen.
 */
final class StatusMonitor {
    private static StatusMonitor inst;
    private static int refs;

    static void acquire(Context c) {
        if (refs++ == 0) { inst = new StatusMonitor(c.getApplicationContext()); inst.start(); }
    }

    static void release() {
        if (refs > 0 && --refs == 0 && inst != null) { inst.stop(); inst = null; }
    }

    private static final String VOL_ACTION = "android.media.VOLUME_CHANGED_ACTION";
    private static final String VOL_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE";
    private static final String VOL_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE";

    private final Context ctx;
    private final SharedPreferences prefs;
    private AudioManager audio;
    private TelephonyManager tm;
    private PhoneStateListener phoneListener;
    private int lastLevel = -1;
    private boolean lowWarned;
    private final int[] lastVol = {-1, -1, -1, -1, -1, -1};

    private StatusMonitor(Context c) {
        ctx = c;
        prefs = Prefs.get(c);
    }

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            switch (a) {
                case Intent.ACTION_BATTERY_CHANGED: onBattery(i); return;
                case Intent.ACTION_SCREEN_ON: IslandState.screenOn = true; break;
                case Intent.ACTION_SCREEN_OFF: IslandState.screenOn = false; break;
                case PowerManager.ACTION_POWER_SAVE_MODE_CHANGED: readPowerSave(); break;
                case VOL_ACTION: onVolume(i); return;
                case AudioManager.RINGER_MODE_CHANGED_ACTION: onRinger(); return;
                default: break;
            }
            IslandState.changed();
        }
    };

    private int lastRinger = -1;
    private boolean ready;

    private void onRinger() {
        if (audio == null) return;
        int m = audio.getRingerMode();
        int prev = lastRinger;
        lastRinger = m;
        if (!ready || prev == -1 || prev == m || !prefs.getBoolean(Prefs.RINGER, true)) return;
        IslandState.alert(m == AudioManager.RINGER_MODE_SILENT ? 16 : m == AudioManager.RINGER_MODE_VIBRATE ? 32 : 64, 2200);
    }

    private android.hardware.camera2.CameraManager cams;
    private final android.hardware.camera2.CameraManager.TorchCallback torchCb = new android.hardware.camera2.CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean enabled) {
            if (enabled || id.equals(IslandState.torchId)) { IslandState.torch = enabled; IslandState.torchId = id; IslandState.changed(); }
        }
    };

    private void onVolume(Intent i) {
        int st = i.getIntExtra(VOL_STREAM, -1), v = i.getIntExtra(VOL_VALUE, -1);
        if (st < 0 || st >= lastVol.length || v < 0) return;
        int prev = lastVol[st];
        lastVol[st] = v;
        if (prev == v || prev == -1 && st != AudioManager.STREAM_MUSIC) return;
        if (st != AudioManager.STREAM_MUSIC && st != AudioManager.STREAM_RING && st != AudioManager.STREAM_VOICE_CALL) return;
        if (!IslandState.screenOn || !prefs.getBoolean(Prefs.VOLUME, true)) return;
        IslandState.volume(st, v, audio != null ? audio.getStreamMaxVolume(st) : 15);
    }

    private void onBattery(Intent i) {
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean ch = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
        int pct = level < 0 ? -1 : Math.round(level * 100f / Math.max(1, scale));
        boolean was = IslandState.charging, first = lastLevel == -1;
        if (pct == lastLevel && ch == was) return; // temperature/voltage-only updates: ignore
        IslandState.battery = pct;
        IslandState.charging = ch;
        BatteryManager bm = ctx.getSystemService(BatteryManager.class);
        IslandState.chargeLeftMs = ch && bm != null ? bm.computeChargeTimeRemaining() : -1;
        boolean on = prefs.getBoolean(Prefs.CHARGING, true);
        if (!first && on && ch && !was) IslandState.alert(1, 4000);
        else if (!first && on && !ch && was) IslandState.alert(4, 2200);
        if (ch || pct > 20) lowWarned = false;
        if (!first && on && !ch && pct >= 0 && pct <= 15 && !lowWarned) {
            lowWarned = true;
            IslandState.alert(2, 4500);
        }
        lastLevel = pct;
        IslandState.changed();
    }

    private void readPowerSave() {
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        IslandState.powerSave = pm != null && pm.isPowerSaveMode();
    }

    // ---- audio output, mic, app calls

    private final AudioDeviceCallback deviceCb = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] d) { readOutput(); }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] d) { readOutput(); }
    };

    private void readOutput() {
        String name = null;
        boolean head = false;
        for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == 26 /* BLE headset */) {
                head = true;
                CharSequence pn = d.getProductName();
                name = pn != null && pn.length() > 0 ? pn.toString() : "Bluetooth";
                break;
            }
            if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_USB_HEADSET) {
                head = true;
                name = "Headphones";
            }
        }
        boolean was = IslandState.headset;
        IslandState.headset = head;
        IslandState.outputName = name != null ? name : "Phone speaker";
        if (ready && head && !was && prefs.getBoolean(Prefs.DEVICE_ALERT, true)) IslandState.alert(8, 2600);
        IslandState.changed();
    }

    private final AudioManager.AudioRecordingCallback micCb = new AudioManager.AudioRecordingCallback() {
        @Override public void onRecordingConfigChanged(List<AudioRecordingConfiguration> configs) {
            boolean m = configs != null && !configs.isEmpty();
            boolean v = m && audio.getMode() == AudioManager.MODE_IN_COMMUNICATION;
            if (v && !IslandState.voip) IslandState.callStart = IslandState.now();
            if (m != IslandState.mic || v != IslandState.voip) { IslandState.mic = m; IslandState.voip = v; IslandState.changed(); }
        }
    };

    // ---- phone calls (call state only)

    private void startCalls() {
        tm = ctx.getSystemService(TelephonyManager.class);
        if (tm == null) return;
        // Android 12+ requires the phone permission for call state; earlier versions do not.
        if (Build.VERSION.SDK_INT >= 31 && ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return;
        try {
            phoneListener = new PhoneStateListener() {
                @Override public void onCallStateChanged(int state, String number) {
                    int s2 = state == TelephonyManager.CALL_STATE_RINGING ? 1 : state == TelephonyManager.CALL_STATE_OFFHOOK ? 2 : 0;
                    if (s2 == IslandState.callState) return;
                    if (s2 == 2) IslandState.callStart = IslandState.now();
                    if (s2 == 0) { IslandState.callName = null; IslandState.callIntent = null; }
                    IslandState.callState = s2;
                    IslandState.changed();
                }
            };
            tm.listen(phoneListener, PhoneStateListener.LISTEN_CALL_STATE);
        } catch (Exception e) { phoneListener = null; }
    }

    private void start() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        f.addAction(VOL_ACTION);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        Intent sticky = Build.VERSION.SDK_INT >= 33 ? ctx.registerReceiver(rx, f, Context.RECEIVER_EXPORTED) : ctx.registerReceiver(rx, f);
        if (sticky != null && Intent.ACTION_BATTERY_CHANGED.equals(sticky.getAction())) onBattery(sticky);
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        IslandState.screenOn = pm == null || pm.isInteractive();
        readPowerSave();

        audio = ctx.getSystemService(AudioManager.class);
        if (audio != null) {
            for (int s : new int[]{AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_VOICE_CALL})
                lastVol[s] = audio.getStreamVolume(s);
            audio.registerAudioDeviceCallback(deviceCb, IslandState.H);
            readOutput();
            try {
                audio.registerAudioRecordingCallback(micCb, IslandState.H);
                micCb.onRecordingConfigChanged(audio.getActiveRecordingConfigurations());
            } catch (Exception ignored) { }
        }
        startCalls();
        if (audio != null) lastRinger = audio.getRingerMode();
        try {
            cams = ctx.getSystemService(android.hardware.camera2.CameraManager.class);
            if (cams != null) cams.registerTorchCallback(torchCb, IslandState.H);
        } catch (Exception e) { cams = null; }
        ready = true;
        IslandState.changed();
    }

    private void stop() {
        try { ctx.unregisterReceiver(rx); } catch (Exception ignored) { }
        try { if (cams != null) cams.unregisterTorchCallback(torchCb); } catch (Exception ignored) { }
        ready = false;
        try { audio.unregisterAudioDeviceCallback(deviceCb); audio.unregisterAudioRecordingCallback(micCb); } catch (Exception ignored) { }
        try { if (phoneListener != null) tm.listen(phoneListener, PhoneStateListener.LISTEN_NONE); } catch (Exception ignored) { }
    }
}
