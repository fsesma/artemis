package com.limelight.binding.input;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.view.InputDevice;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/** PULSAR: el botón del panel táctil solo aparece con un mando que tenga panel táctil. */
@Config(sdk = {33})
@RunWith(RobolectricTestRunner.class)
public class GamepadTouchpadDetectionTest {
    private static final int GAMEPAD = InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK;

    private static InputDevice device(int sources, String descriptor) {
        InputDevice dev = mock(InputDevice.class);
        when(dev.getSources()).thenReturn(sources);
        when(dev.getDescriptor()).thenReturn(descriptor);
        return dev;
    }

    @Test
    public void separateTouchpadOfSameController() {
        // Kernel >= 4.10: "Wireless Controller" + "Wireless Controller Touchpad" con el mismo descriptor
        assertTrue(ControllerHandler.hasGamepadWithTouchpad(List.of(
                device(GAMEPAD, "ds5"), device(InputDevice.SOURCE_TOUCHPAD | InputDevice.SOURCE_MOUSE, "ds5"))));
    }

    @Test
    public void touchpadInsideController() {
        assertTrue(ControllerHandler.hasGamepadWithTouchpad(List.of(device(GAMEPAD | InputDevice.SOURCE_TOUCHPAD, "ds4"))));
    }

    @Test
    public void noCompatibleController() {
        // Mando sin panel (Xbox), pantalla táctil del teléfono y un trackpad suelto que no es de ningún mando
        assertFalse(ControllerHandler.hasGamepadWithTouchpad(List.of(
                device(GAMEPAD, "xbox"),
                device(InputDevice.SOURCE_TOUCHSCREEN, "screen"),
                device(InputDevice.SOURCE_TOUCHPAD, "laptop-trackpad"))));
        assertFalse(ControllerHandler.hasGamepadWithTouchpad(List.of()));
    }
}
