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

/** DIAGNOSTIC BUILD: always listens (even in camera) and logs everything. */
public class RingService extends AccessibilityService {
    private static final String TAG = "RingCtl";
    private static final long BURST_END_MS = 400;
    private static final float FLICK_RATIO = 4f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private AudioManager audio;
    private boolean burst = false, flick = false;
    private float stepSize = 0f;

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
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) { Log.d(TAG, "serviceInfo null"); return; }
        info.setMotionEventSources(InputDevice.SOURCE_ROTARY_ENCODER);
        try {
            AccessibilityServiceInfo.class
                    .getMethod("setObservedMotionEventSources", int.class)
                    .invoke(info, InputDevice.SOURCE_ROTARY_ENCODER);
            Log.d(TAG, "observed sources set");
        } catch (Throwable t) {
            Log.d(TAG, "observed sources FAILED: " + t + " / " + t.getCause());
        }
        setServiceInfo(info);
        AccessibilityServiceInfo after = getServiceInfo();
        Log.d(TAG, "motionEventSources now = " + (after == null ? "null" : after.getMotionEventSources()));
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && event.getPackageName() != null)
            Log.d(TAG, "foreground = " + event.getPackageName());
    }

    @Override
    public void onMotionEvent(MotionEvent e) {
        float v = e.getAxisValue(MotionEvent.AXIS_SCROLL);
        Log.d(TAG, "scroll=" + v + " source=0x" + Integer.toHexString(e.getSource()));
        if (v <= 0f) return;
        if (stepSize == 0f || v < stepSize) stepSize = v;
        burst = true;
        if (v >= stepSize * FLICK_RATIO) flick = true;
        handler.removeCallbacks(fire);
        handler.postDelayed(fire, BURST_END_MS);
    }

    @Override
    public void onInterrupt() { }
}
