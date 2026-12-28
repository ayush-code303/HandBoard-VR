package com.handboardvr.app.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.abs

/**
 * Unified input handler for Bluetooth/USB mice, keyboards, and gamepad controllers.
 * Notifies listeners so hand tracking can auto-pause and save battery while a controller is active.
 */
class ExternalInputManager(
    private val onExternalInputDetected: (String) -> Unit,
    private val onCursorMove: (dx: Float, dy: Float) -> Unit,
    private val onPrimaryClick: () -> Unit,
    private val onSecondaryClick: () -> Unit,
    private val onScroll: (deltaY: Float) -> Unit,
    private val onRecenter: () -> Unit
) {
    @Volatile
    var isExternalInputActive: Boolean = false
        private set

    @Volatile
    var activeDeviceName: String = "None"
        private set

    fun handleGenericMotion(event: MotionEvent): Boolean {
        val source = event.source
        return when {
            (source and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE -> {
                markActive(event.device?.name ?: "USB/BT Mouse")
                val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                if (abs(vScroll) > 0.01f) {
                    onScroll(-vScroll * 0.08f)
                }
                if (event.action == MotionEvent.ACTION_HOVER_MOVE) {
                    onCursorMove(event.x, event.y)
                }
                true
            }
            (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
                (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD -> {
                markActive(event.device?.name ?: "Gamepad Controller")
                val lx = event.getAxisValue(MotionEvent.AXIS_X)
                val ly = event.getAxisValue(MotionEvent.AXIS_Y)
                val ry = event.getAxisValue(MotionEvent.AXIS_RZ)
                if (abs(lx) > 0.15f || abs(ly) > 0.15f) {
                    onCursorMove(lx * 0.04f, -ly * 0.04f)
                }
                if (abs(ry) > 0.15f) {
                    onScroll(ry * 0.03f)
                }
                true
            }
            else -> false
        }
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        return when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> {
                markActive(event.device?.name ?: "Controller/Keyboard")
                onPrimaryClick()
                true
            }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> {
                markActive(event.device?.name ?: "Controller/Keyboard")
                onSecondaryClick()
                true
            }
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_R -> {
                onRecenter()
                true
            }
            else -> false
        }
    }

    private fun markActive(deviceName: String) {
        if (!isExternalInputActive || activeDeviceName != deviceName) {
            isExternalInputActive = true
            activeDeviceName = deviceName
            onExternalInputDetected(deviceName)
        }
    }

    fun reset() {
        isExternalInputActive = false
        activeDeviceName = "None"
    }
}
