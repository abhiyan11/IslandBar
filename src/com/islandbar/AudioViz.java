package com.islandbar;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;
import android.util.Log;

/**
 * Live levels of the music that is playing (output mix), split into 5 bands for the pill's dots.
 * Runs only while music plays with the screen on; needs the optional microphone permission
 * (Android requires it for any audio visualiser). Falls back to a synthetic wave otherwise.
 */
final class AudioViz {
    static final int BANDS = 5;
    /** Smoothed 0..1 band levels; written on the capture thread, read on the UI thread. */
    static final float[] levels = new float[BANDS];
    static volatile boolean live;
    private static Visualizer viz;
    private static volatile long lastSignal;

    /** True while real audio data is arriving (some phones return silence; then a synthetic wave is used). */
    static boolean hasSignal() { return live && android.os.SystemClock.uptimeMillis() - lastSignal < 1500; }

    static synchronized void sync(Context ctx, boolean want) {
        if (want && viz == null) {
            if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
            try {
                Visualizer v = new Visualizer(0);
                v.setEnabled(false);
                v.setCaptureSize(Math.min(256, Visualizer.getCaptureSizeRange()[1]));
                int rate = Math.min(Visualizer.getMaxCaptureRate(), 20000); // 20 Hz: smooth but light
                v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                    @Override public void onWaveFormDataCapture(Visualizer vz, byte[] w, int sr) { }
                    @Override public void onFftDataCapture(Visualizer vz, byte[] fft, int sr) { onFft(fft); }
                }, rate, false, true);
                v.setEnabled(true);
                viz = v;
                live = true;
            } catch (Throwable t) {
                Log.w("IslandBar", "visualizer unavailable", t);
                live = false;
            }
        } else if (!want && viz != null) {
            try { viz.setEnabled(false); viz.release(); } catch (Throwable ignored) { }
            viz = null;
            live = false;
            for (int i = 0; i < BANDS; i++) levels[i] = 0;
        }
    }

    // Log-spaced FFT bin edges for 5 bands (bass → treble) with a 256-sample capture.
    private static final int[] EDGES = {1, 3, 6, 12, 28, 64};

    private static void onFft(byte[] fft) {
        int n = fft.length / 2;
        boolean any = false;
        for (int k = 2; k < Math.min(fft.length, 130); k++) if (fft[k] > 1 || fft[k] < -1) { any = true; break; }
        if (any) lastSignal = android.os.SystemClock.uptimeMillis();
        for (int b = 0; b < BANDS; b++) {
            float sum = 0;
            int a = EDGES[b], e = Math.min(EDGES[b + 1], n);
            for (int k = a; k < e; k++) {
                float re = fft[2 * k], im = fft[2 * k + 1];
                sum += (float) Math.hypot(re, im);
            }
            float avg = sum / Math.max(1, e - a);
            float db = (float) (Math.log10(1 + avg) / 2.1); // ~0..1
            float t = Math.max(0, Math.min(1, db * (1 + b * 0.18f)));
            float cur = levels[b];
            levels[b] = t > cur ? cur + (t - cur) * 0.7f : cur + (t - cur) * 0.25f; // fast attack, soft release
        }
    }
}
