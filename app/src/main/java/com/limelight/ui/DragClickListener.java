package com.limelight.ui;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Arrastrar y pulsar para controles flotantes: si el dedo se mueve más del umbral, arrastra {@code target}
 * (sin salir de su contenedor); si no, al soltar ejecuta {@code onClick}.
 */
public class DragClickListener implements View.OnTouchListener {
    private static final float CLICK_THRESHOLD_PX = 5;

    private final View target;
    private final Runnable onClick;
    private float startX, startY, dx, dy;
    private boolean moving;

    /** @param target vista que se mueve (el propio botón o su contenedor); @param onClick puede ser null */
    public DragClickListener(View target, Runnable onClick) {
        this.target = target;
        this.onClick = onClick;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouch(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = event.getRawX();
                startY = event.getRawY();
                dx = target.getX() - startX;
                dy = target.getY() - startY;
                moving = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(event.getRawX() - startX) > CLICK_THRESHOLD_PX ||
                        Math.abs(event.getRawY() - startY) > CLICK_THRESHOLD_PX) {
                    moving = true;
                }
                View parent = (View) target.getParent();
                float maxX = parent != null ? parent.getWidth() - target.getWidth() : Float.MAX_VALUE;
                float maxY = parent != null ? parent.getHeight() - target.getHeight() : Float.MAX_VALUE;
                target.setX(clamp(event.getRawX() + dx, maxX));
                target.setY(clamp(event.getRawY() + dy, maxY));
                return true;
            case MotionEvent.ACTION_UP:
                if (!moving && onClick != null) {
                    onClick.run();
                }
                moving = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                moving = false;
                return true;
            default:
                return false;
        }
    }

    private static float clamp(float v, float max) {
        return Math.max(0, Math.min(v, Math.max(0, max)));
    }
}
