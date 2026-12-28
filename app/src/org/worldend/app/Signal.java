package org.worldend.app;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.SystemClock;

/** The torch and the whistle. Nothing here runs unless the person has started it. */
final class Signal {
    static final int RATE = 22050;
    private final CameraManager cams;
    private String cam;
    private int strengths = 1;
    private volatile Thread running;

    private final boolean flash;
    private boolean looked;

    Signal(Context c) {
        cams = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
        flash = c.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_FLASH);
    }

    /** Asks the camera service once, the first time a light is wanted. */
    private void look() {
        if (looked) return;
        looked = true;
        try {
            for (String id : cams.getCameraIdList()) {
                CameraCharacteristics q = cams.getCameraCharacteristics(id);
                Boolean f = q.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (f == null || !f) continue;
                cam = id;
                if (Build.VERSION.SDK_INT >= 33) {
                    try {
                        Object key = CameraCharacteristics.class.getField("FLASH_INFO_STRENGTH_MAXIMUM_LEVEL").get(null);
                        Object max = q.get((CameraCharacteristics.Key<?>) key);
                        if (max instanceof Integer) strengths = (Integer) max;
                    } catch (Exception ignored) { /* one brightness only */ }
                }
                Integer facing = q.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) break;
            }
        } catch (Exception ignored) { /* no usable camera: hasLight() is false */ }
    }

    boolean hasLight() { return flash && !(looked && cam == null); }
    boolean used() { return cam != null; }
    boolean canDim() { look(); return strengths > 1; }
    String camera() { return cam; }
    CameraManager manager() { return cams; }

    /** Returns false if another app is using the camera. */
    boolean light(boolean on, boolean low) {
        look();
        if (cam == null) return false;
        try {
            if (on && strengths > 1) {
                CameraManager.class.getMethod("turnOnTorchWithStrengthLevel", String.class, int.class)
                        .invoke(cams, cam, low ? 1 : strengths);
            } else cams.setTorchMode(cam, on);
            return true;
        } catch (Exception e) { return false; }
    }

    /** Repeats a pattern of units (positive on, negative off) until stop(). */
    void play(final int[] units, final int unitMs, final long restMs, final boolean light, final boolean sound) {
        stop();
        Thread t = new Thread("signal") {
            @Override public void run() {
                AudioTrack shortTone = null, longTone = null;
                try {
                    if (sound) { shortTone = tone(3000, unitMs); longTone = tone(3000, unitMs * 3); }
                    while (running == this) {
                        long next = SystemClock.uptimeMillis();
                        for (int n : units) {
                            if (running != this) break;
                            if (n > 0) {
                                if (light) light(true, false);
                                if (sound) beep(n > 1 ? longTone : shortTone);
                            }
                            next += (long) Math.abs(n) * unitMs;
                            hold(next - SystemClock.uptimeMillis());
                            if (n > 0 && light) light(false, false);
                        }
                        hold(restMs);
                    }
                } finally {
                    if (light) light(false, false);
                    if (shortTone != null) shortTone.release();
                    if (longTone != null) longTone.release();
                }
            }
            private void hold(long ms) {
                if (ms <= 0 || running != this) return;
                try { Thread.sleep(ms); } catch (InterruptedException e) { /* stop() was called */ }
            }
        };
        running = t;
        t.start();
    }

    void stop() {
        Thread t = running;
        running = null;
        if (t == null) return;
        t.interrupt();
        try { t.join(500); } catch (InterruptedException ignored) { }
    }

    /** 3 kHz is where hearing is sharpest and phone speakers are loudest. */
    @SuppressWarnings("deprecation")
    static AudioTrack tone(int hz, int ms) {
        int n = RATE * ms / 1000, edge = RATE / 250;
        short[] s = new short[n];
        for (int i = 0; i < n; i++) {
            double fade = Math.min(1, Math.min(i, n - i) / (double) edge);
            s[i] = (short) (32000 * fade * Math.sin(2 * Math.PI * hz * i / RATE));
        }
        AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT, n * 2, AudioTrack.MODE_STATIC);
        t.write(s, 0, n);
        return t;
    }

    static void beep(AudioTrack t) {
        if (t == null || t.getState() != AudioTrack.STATE_INITIALIZED) return;
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.stop();
            t.reloadStaticData();
            t.play();
        } catch (IllegalStateException ignored) { /* sound is a bonus, never crash for it */ }
    }
}
