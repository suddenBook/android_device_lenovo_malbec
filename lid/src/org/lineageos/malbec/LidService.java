// SPDX-License-Identifier: Apache-2.0
package org.lineageos.malbec;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Slog;

import com.android.server.LocalServices;
import com.android.server.SystemService;
import com.android.server.policy.WindowManagerPolicy;

/** Adapts the sensor-DSP-owned folio switch to Android's ordinary lid policy. */
public final class LidService extends SystemService implements SensorEventListener {
    private static final String TAG = "MalbecLidService";
    private static final String SENSOR_TYPE = "qti.sensor.hall_effect";
    private static final String SENSOR_NAME = "bu52053nvx Hall Effect Sensor Wakeup";

    private WindowManagerPolicy mPolicy;
    private Boolean mLidOpen;

    public LidService(Context context) {
        super(context);
    }

    @Override
    public void onStart() {
        // No exported binder API. Only this device's wakeup Hall sensor drives the lid.
    }

    @Override
    public void onBootPhase(int phase) {
        if (phase != PHASE_BOOT_COMPLETED) {
            return;
        }
        mPolicy = LocalServices.getService(WindowManagerPolicy.class);
        SensorManager manager = getContext().getSystemService(SensorManager.class);
        if (mPolicy == null || manager == null) {
            Slog.e(TAG, "Lid policy or sensor service unavailable");
            return;
        }
        for (Sensor sensor : manager.getSensorList(Sensor.TYPE_ALL)) {
            if (SENSOR_TYPE.equals(sensor.getStringType())
                    && SENSOR_NAME.equals(sensor.getName()) && sensor.isWakeUpSensor()) {
                boolean registered = manager.registerListener(this, sensor,
                        SensorManager.SENSOR_DELAY_NORMAL, new Handler(Looper.getMainLooper()));
                if (registered) {
                    Slog.i(TAG, "Registered wakeup folio sensor");
                } else {
                    Slog.e(TAG, "Failed to register wakeup folio sensor");
                }
                return;
            }
        }
        Slog.e(TAG, "Wakeup folio sensor not found");
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.values.length == 0 || !Float.isFinite(event.values[0])) {
            return;
        }
        // Factory polarity: magnet near = 0 (closed); far = 1 (open).
        boolean lidOpen = event.values[0] >= 0.5f;
        if (mLidOpen != null && mLidOpen == lidOpen) {
            return;
        }
        mLidOpen = lidOpen;
        // Sensor timestamps use elapsed realtime. Policy expects uptime, which
        // excludes suspend, so do not forward event.timestamp across clock domains.
        mPolicy.notifyLidSwitchChanged(SystemClock.uptimeMillis() * 1_000_000L, lidOpen);
        Slog.i(TAG, lidOpen ? "Folio opened" : "Folio closed");
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
