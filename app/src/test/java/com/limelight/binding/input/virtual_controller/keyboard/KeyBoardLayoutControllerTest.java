package com.limelight.binding.input.virtual_controller.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.appcompat.view.ContextThemeWrapper;

import com.limelight.R;
import com.limelight.TestLogSuppressor;
import com.limelight.preferences.PreferenceConfiguration;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** PULSAR: teclado de PC completo (abrir/cerrar, combinaciones y que no queden teclas pulsadas en el PC). */
@Config(sdk = {33})
@RunWith(RobolectricTestRunner.class)
public class KeyBoardLayoutControllerTest {
    private static final int CTRL = KeyEvent.KEYCODE_CTRL_LEFT;
    private static final int A = KeyEvent.KEYCODE_A;

    private final List<String> sent = new ArrayList<>();
    private final List<Boolean> visibilityChanges = new ArrayList<>();
    private FrameLayout root;

    @BeforeClass
    public static void suppressInvalidIdLogs() {
        TestLogSuppressor.install();
    }

    private KeyBoardLayoutController create(boolean stickyModifiers) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ContextThemeWrapper context = new ContextThemeWrapper(activity, R.style.AppTheme);
        root = new FrameLayout(context);
        activity.setContentView(root);

        PreferenceConfiguration prefs = new PreferenceConfiguration();
        prefs.stickyModifierKey = stickyModifiers;
        prefs.onscreenKeyboardAlignMode = "center";
        prefs.oscKeyboardOpacity = 100;

        KeyBoardLayoutController controller = new KeyBoardLayoutController(root, context, prefs) {
            @Override
            public void sendKeyEvent(KeyEvent keyEvent) {
                sent.add((keyEvent.getAction() == KeyEvent.ACTION_DOWN ? "DOWN " : "UP ") + keyEvent.getKeyCode());
            }
        };
        controller.setViewCallbacks(visibilityChanges::add);
        controller.refreshLayout();
        controller.show();
        return controller;
    }

    private void touch(int keyCode, int action) {
        View key = root.findViewWithTag(String.valueOf(keyCode));
        MotionEvent event = MotionEvent.obtain(0, 0, action, 1, 1, 0);
        key.dispatchTouchEvent(event);
        event.recycle();
    }

    @Test
    public void opensAndClosesAndNotifies() {
        KeyBoardLayoutController controller = create(false);
        assertTrue(controller.isKeyboardVisible());

        controller.toggleVisibility();
        assertFalse(controller.isKeyboardVisible());
        controller.toggleVisibility();
        assertTrue(controller.isKeyboardVisible());

        assertEquals(List.of(true, false, true), visibilityChanges);
        assertTrue(sent.isEmpty());
    }

    @Test
    public void comboKeepsModifierHeldUntilReleased() {
        create(false);
        touch(CTRL, MotionEvent.ACTION_DOWN);
        touch(A, MotionEvent.ACTION_DOWN);
        touch(A, MotionEvent.ACTION_UP);
        touch(CTRL, MotionEvent.ACTION_UP);

        assertEquals(List.of("DOWN " + CTRL, "DOWN " + A, "UP " + A, "UP " + CTRL), sent);
    }

    @Test
    public void hidingReleasesKeysStillHeld() {
        KeyBoardLayoutController controller = create(false);
        touch(CTRL, MotionEvent.ACTION_DOWN);
        touch(A, MotionEvent.ACTION_DOWN);
        touch(A, MotionEvent.ACTION_UP);

        controller.hide();
        assertEquals(List.of("DOWN " + CTRL, "DOWN " + A, "UP " + A, "UP " + CTRL), sent);

        // Nada pendiente: un segundo cierre no reenvía nada
        controller.show();
        controller.hide();
        assertEquals(4, sent.size());
    }

    @Test
    public void lockedStickyModifierIsReleasedOnHide() {
        KeyBoardLayoutController controller = create(true);
        touch(CTRL, MotionEvent.ACTION_DOWN);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)); // pulsación larga: bloquea Ctrl
        touch(CTRL, MotionEvent.ACTION_UP);
        touch(A, MotionEvent.ACTION_DOWN);
        touch(A, MotionEvent.ACTION_UP);
        assertTrue(controller.isModifierKeyPressed(CTRL));
        assertEquals(List.of("DOWN " + CTRL, "DOWN " + A, "UP " + A), sent);

        controller.hide();
        assertEquals("UP " + CTRL, sent.get(sent.size() - 1));
        assertFalse(controller.isModifierKeyPressed(CTRL));
    }
}
