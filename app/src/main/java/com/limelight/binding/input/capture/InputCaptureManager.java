package com.limelight.binding.input.capture;

import android.app.Activity;

import com.limelight.R;

public class InputCaptureManager {
    // PULSAR: minSdk 26 garantiza la captura nativa de Android O+; los proveedores
    // de respaldo (NVIDIA Shield, evdev root, sin captura) se retiraron en la Fase 4.
    public static InputCaptureProvider getInputCaptureProvider(Activity activity) {
        return new AndroidNativePointerCaptureProvider(activity, activity.findViewById(R.id.surfaceView));
    }
}
