package dev.anjali.ringctl;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Leica Leitzphone camera ring -> media controls.
 * Outside the camera the ring only reports "moved" (no direction), so:
 *   twist (small steps)          -> next track
 *   flick (one big jump, 0x3c)   -> play / pause
 * While the camera app is in front, the service lets go of the ring so zoom works normally.
 */
public class RingService extends AccessibilityService {
    private static final String TAG = "RingCtl";
    private static final String CAMERA_PKG = "com.android.camera";
    private static final long BURST_END_MS = 400;   // quiet time that ends a twist/flick
    private static final float FLICK_RATIO = 4f;    // flick value is ~10x a normal step

    private final Handler handler = new Handler(Looper.getMainLooper());
    private AudioManager audio;
    private boolean listening = false;
    private boolean burst = false, flick = false;
    private float stepSize = 0f; // smallest positive value seen = one normal click

    private final Runnable fire = () -> {
        if (burst) {
            int key = flick ? KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE : KeyEvent.KEYCODE_MEDIA_NEXT;
            Log.d(TAG, flick ? "flick -> play/pause" : "twist -> next");
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        }
        burst = false;
        flick = false;
    };

    @Override
    protected void onServiceConnected() {
        audio = getSystemService(AudioManager.class);
        setListening(true);
    }

    private void setListening(boolean on) {
        if (on == listening) return;
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        int src = on ? InputDevice.SOURCE_ROTARY_ENCODER : 0;
        info.setMotionEventSources(src);
        // Android 15+: observe instead of swallowing, so the system still sees the ring.
        try {
            AccessibilityServiceInfo.class
                    .getMethod("setObservedMotionEventSources", int.class)
                    .invoke(info, src);
        } catch (Throwable ignored) { }
        setServiceInfo(info);
        listening = on;
        Log.d(TAG, "listening=" + on);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        if (p.equals("com.android.systemui")) return; // shade/volume popups don't change the app
        setListening(!p.equals(CAMERA_PKG));
    }

    @Override
    public void onMotionEvent(MotionEvent e) {
        if (!listening) return;
        float v = e.getAxisValue(MotionEvent.AXIS_SCROLL);
        Log.d(TAG, "scroll=" + v);
        if (v <= 0f) return; // idle mode only sends positive values
        if (stepSize == 0f || v < stepSize) stepSize = v;
        burst = true;
        if (v >= stepSize * FLICK_RATIO) flick = true;
        handler.removeCallbacks(fire);
        handler.postDelayed(fire, BURST_END_MS);
    }

    @Override
    public void onInterrupt() { }
}
