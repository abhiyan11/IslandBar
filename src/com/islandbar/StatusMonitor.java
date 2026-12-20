package com.islandbar;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraManager;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.TrafficStats;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.telephony.PhoneStateListener;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Collects everything the status bar shows. Every source is event driven (broadcasts and
 * callbacks); the only poll is the optional network speed meter, every 2 s while the screen is on.
 * Shared by the overlay service and the settings screen through acquire/release.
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

    private final Context ctx;
    private final SharedPreferences prefs;
    private ConnectivityManager cm;
    private TelephonyManager tm;
    private AudioManager audio;
    private CameraManager camera;
    private final Set<String> camsInUse = new HashSet<>();
    private int lastLevel = -1;
    private boolean lowWarned;
    private long lastRx = -1, lastAt;

    private StatusMonitor(Context c) {
        ctx = c;
        prefs = Prefs.get(c);
    }

    // ------------------------------------------------------------- broadcasts

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            switch (a) {
                case Intent.ACTION_BATTERY_CHANGED: onBattery(i); return;
                case Intent.ACTION_SCREEN_ON: IslandState.screenOn = true; lastRx = -1; scheduleSpeed(); break;
                case Intent.ACTION_SCREEN_OFF: IslandState.screenOn = false; break;
                case Intent.ACTION_AIRPLANE_MODE_CHANGED: readAirplane(); break;
                case BluetoothAdapter.ACTION_STATE_CHANGED: readBt(); break;
                case BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED:
                    IslandState.btConnected = i.getIntExtra(BluetoothAdapter.EXTRA_CONNECTION_STATE, 0) == BluetoothAdapter.STATE_CONNECTED;
                    break;
                case AudioManager.RINGER_MODE_CHANGED_ACTION: IslandState.ringer = audio.getRingerMode(); break;
                case NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED: readDnd(); break;
                case AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED: readAlarm(); break;
                case PowerManager.ACTION_POWER_SAVE_MODE_CHANGED: readPowerSave(); break;
                default: break;
            }
            IslandState.changed();
        }
    };

    private void onBattery(Intent i) {
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean ch = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
        int pct = level < 0 ? -1 : Math.round(level * 100f / Math.max(1, scale));
        IslandState.tempC = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
        boolean was = IslandState.charging, first = lastLevel == -1;
        IslandState.battery = pct;
        IslandState.charging = ch;
        BatteryManager bm = ctx.getSystemService(BatteryManager.class);
        IslandState.chargeLeftMs = ch && bm != null ? bm.computeChargeTimeRemaining() : -1;
        boolean anim = prefs.getBoolean(Prefs.CHARGING, true);
        if (!first && anim && ch && !was) IslandState.alert(1, "Charging", null, 3500);
        else if (!first && anim && !ch && was) IslandState.alert(4, "Unplugged", pct + "%", 2000);
        if (ch || pct > 20) lowWarned = false;
        if (!first && !ch && pct >= 0 && pct <= 15 && !lowWarned) {
            lowWarned = true;
            IslandState.alert(2, "Battery low", null, 4500);
        }
        if (pct != lastLevel || ch != was) IslandState.changed();
        lastLevel = pct;
    }

    private void readAirplane() {
        IslandState.airplane = Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
    }

    private void readBt() {
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            IslandState.bt = a != null && a.isEnabled();
            if (!IslandState.bt) IslandState.btConnected = false;
        } catch (Exception e) { IslandState.bt = false; }
    }

    private void readDnd() {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        int f = nm == null ? NotificationManager.INTERRUPTION_FILTER_ALL : nm.getCurrentInterruptionFilter();
        IslandState.dnd = f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
    }

    private void readAlarm() {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        IslandState.alarm = am != null && am.getNextAlarmClock() != null;
    }

    private void readPowerSave() {
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        IslandState.powerSave = pm != null && pm.isPowerSaveMode();
    }

    // ------------------------------------------------------------- network

    private final ConnectivityManager.NetworkCallback wifiCb = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities caps) {
            IslandState.wifi = true;
            IslandState.wifiValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            int lvl = 4;
            if (Build.VERSION.SDK_INT >= 29) {
                int rssi = caps.getSignalStrength();
                if (rssi != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED && rssi < 0) lvl = WifiManager.calculateSignalLevel(rssi, 5);
            }
            IslandState.wifiLevel = Math.max(0, Math.min(4, lvl));
            IslandState.changed();
        }
        @Override public void onLost(Network n) { IslandState.wifi = false; IslandState.changed(); }
    };

    private final ConnectivityManager.NetworkCallback defaultCb = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities caps) {
            IslandState.vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
            IslandState.cellData = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                    && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            readNetLabel();
            IslandState.changed();
        }
        @Override public void onLost(Network n) { IslandState.vpn = false; IslandState.cellData = false; IslandState.changed(); }
    };

    private PhoneStateListener phoneListener;

    private void startTelephony() {
        tm = ctx.getSystemService(TelephonyManager.class);
        if (tm == null) return;
        try {
            phoneListener = new PhoneStateListener() {
                @Override public void onSignalStrengthsChanged(SignalStrength s) {
                    IslandState.cellLevel = Math.max(0, Math.min(4, s.getLevel()));
                    IslandState.cellSim = tm.getSimState() == TelephonyManager.SIM_STATE_READY;
                    readNetLabel();
                    IslandState.changed();
                }
            };
            tm.listen(phoneListener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS);
        } catch (Exception ignored) { phoneListener = null; }
        IslandState.cellSim = tm.getSimState() == TelephonyManager.SIM_STATE_READY;
    }

    private void readNetLabel() {
        if (tm == null || ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            IslandState.netLabel = null;
            return;
        }
        try {
            int t = tm.getDataNetworkType();
            String l;
            switch (t) {
                case 20: l = "5G"; break; // NETWORK_TYPE_NR
                case TelephonyManager.NETWORK_TYPE_LTE: case 19: l = "4G"; break; // 19 = LTE_CA
                case TelephonyManager.NETWORK_TYPE_HSPAP: l = "H+"; break;
                case TelephonyManager.NETWORK_TYPE_HSDPA: case TelephonyManager.NETWORK_TYPE_HSUPA:
                case TelephonyManager.NETWORK_TYPE_HSPA: l = "H"; break;
                case TelephonyManager.NETWORK_TYPE_UMTS: case TelephonyManager.NETWORK_TYPE_EVDO_0:
                case TelephonyManager.NETWORK_TYPE_EVDO_A: case TelephonyManager.NETWORK_TYPE_EVDO_B:
                case TelephonyManager.NETWORK_TYPE_TD_SCDMA: l = "3G"; break;
                case TelephonyManager.NETWORK_TYPE_EDGE: l = "E"; break;
                case TelephonyManager.NETWORK_TYPE_GPRS: l = "G"; break;
                default: l = null;
            }
            IslandState.netLabel = l;
        } catch (Exception e) { IslandState.netLabel = null; }
    }

    // ------------------------------------------------------------- audio / camera

    private final AudioDeviceCallback deviceCb = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] d) { readHeadset(); }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] d) { readHeadset(); }
    };

    private void readHeadset() {
        boolean h = false;
        for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_USB_HEADSET
                    || t == 26 /* TYPE_BLE_HEADSET */) { h = true; break; }
        }
        if (h != IslandState.headset) { IslandState.headset = h; IslandState.changed(); }
    }

    private final AudioManager.AudioRecordingCallback micCb = new AudioManager.AudioRecordingCallback() {
        @Override public void onRecordingConfigChanged(List<AudioRecordingConfiguration> configs) {
            boolean m = configs != null && !configs.isEmpty();
            if (m != IslandState.mic) { IslandState.mic = m; IslandState.changed(); }
        }
    };

    private final CameraManager.AvailabilityCallback camCb = new CameraManager.AvailabilityCallback() {
        @Override public void onCameraAvailable(String id) { camsInUse.remove(id); setCam(); }
        @Override public void onCameraUnavailable(String id) { camsInUse.add(id); setCam(); }
    };

    private final CameraManager.TorchCallback torchCb = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) {
            if (IslandState.torch != on) { IslandState.torch = on; setCam(); IslandState.changed(); }
        }
    };

    private void setCam() {
        boolean c = !camsInUse.isEmpty() && !IslandState.torch;
        if (c != IslandState.camera) { IslandState.camera = c; IslandState.changed(); }
    }

    // ------------------------------------------------------------- speed meter

    private final Runnable speedTick = this::speedTick;

    private void scheduleSpeed() {
        IslandState.H.removeCallbacks(speedTick);
        if (prefs.getBoolean(Prefs.NET_SPEED, false) && IslandState.screenOn) IslandState.H.postDelayed(speedTick, 1000);
        else if (IslandState.netSpeed != -1) { IslandState.netSpeed = -1; IslandState.changed(); }
    }

    private void speedTick() {
        long rx = TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes();
        long now = SystemClock.elapsedRealtime();
        if (lastRx >= 0 && now > lastAt && rx >= lastRx) {
            long sp = (rx - lastRx) * 1000 / (now - lastAt);
            if (sp != IslandState.netSpeed) { IslandState.netSpeed = sp; IslandState.changed(); }
        }
        lastRx = rx; lastAt = now;
        if (prefs.getBoolean(Prefs.NET_SPEED, false) && IslandState.screenOn) IslandState.H.postDelayed(speedTick, 2000);
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener prefCb = (s, k) -> {
        if (Prefs.NET_SPEED.equals(k)) { lastRx = -1; scheduleSpeed(); }
        if (Prefs.NET_LABEL.equals(k)) { readNetLabel(); IslandState.changed(); }
    };

    // ------------------------------------------------------------- lifecycle

    private void start() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        f.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        Intent sticky;
        if (Build.VERSION.SDK_INT >= 33) sticky = ctx.registerReceiver(rx, f, Context.RECEIVER_EXPORTED);
        else sticky = ctx.registerReceiver(rx, f);
        if (sticky != null && Intent.ACTION_BATTERY_CHANGED.equals(sticky.getAction())) onBattery(sticky);

        PowerManager pm = ctx.getSystemService(PowerManager.class);
        IslandState.screenOn = pm == null || pm.isInteractive();
        readAirplane(); readBt(); readDnd(); readAlarm(); readPowerSave();

        audio = ctx.getSystemService(AudioManager.class);
        if (audio != null) {
            IslandState.ringer = audio.getRingerMode();
            audio.registerAudioDeviceCallback(deviceCb, IslandState.H);
            readHeadset();
            try {
                audio.registerAudioRecordingCallback(micCb, IslandState.H);
                micCb.onRecordingConfigChanged(audio.getActiveRecordingConfigurations());
            } catch (Exception ignored) { }
        }

        camera = ctx.getSystemService(CameraManager.class);
        try {
            camera.registerAvailabilityCallback(camCb, IslandState.H);
            camera.registerTorchCallback(torchCb, IslandState.H);
        } catch (Exception ignored) { }

        cm = ctx.getSystemService(ConnectivityManager.class);
        try {
            cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), wifiCb, IslandState.H);
            cm.registerDefaultNetworkCallback(defaultCb, IslandState.H);
        } catch (Exception ignored) { }

        startTelephony();
        prefs.registerOnSharedPreferenceChangeListener(prefCb);
        scheduleSpeed();
        IslandState.changed();
    }

    private void stop() {
        try { ctx.unregisterReceiver(rx); } catch (Exception ignored) { }
        try { audio.unregisterAudioDeviceCallback(deviceCb); audio.unregisterAudioRecordingCallback(micCb); } catch (Exception ignored) { }
        try { camera.unregisterAvailabilityCallback(camCb); camera.unregisterTorchCallback(torchCb); } catch (Exception ignored) { }
        try { cm.unregisterNetworkCallback(wifiCb); } catch (Exception ignored) { }
        try { cm.unregisterNetworkCallback(defaultCb); } catch (Exception ignored) { }
        try { if (phoneListener != null) tm.listen(phoneListener, PhoneStateListener.LISTEN_NONE); } catch (Exception ignored) { }
        prefs.unregisterOnSharedPreferenceChangeListener(prefCb);
        IslandState.H.removeCallbacks(speedTick);
    }
}
