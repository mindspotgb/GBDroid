// SPDX-License-Identifier: GPL-3.0-only
// GBDroid: uso do teclado pelo controle do aparelho. So age com o teclado visivel.
package helium314.keyboard.keyboard

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.common.Constants

class GamepadNavigator(private val ime: LatinIME) {
    private val handler = Handler(Looper.getMainLooper())
    private val consumed = HashSet<Int>()
    private var repeating: Runnable? = null
    private var axisDirection = 0
    private var touchDownTime = 0L // 0 = botao A solto
    private var touchX = 0f
    private var touchY = 0f

    private fun view(): MainKeyboardView? =
        KeyboardSwitcher.getInstance().mainKeyboardView?.takeIf { ime.isInputViewShown && it.isShown && it.keyboard != null }

    fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.device?.supportsSource(InputDevice.SOURCE_GAMEPAD) != true) return false
        if (event.repeatCount > 0) return keyCode in consumed
        if (!ime.isInputViewShown) return false
        val view = view() // nulo nos paineis de emoji e da area de transferencia
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN ->
                if (view != null) startRepeat { move(keyCode) }
            KeyEvent.KEYCODE_BUTTON_A -> view?.let { press(it) }
            KeyEvent.KEYCODE_BUTTON_B ->
                if (view == null) send(KeyCode.ALPHA, 0) // volta para as letras
                else { reset(); ime.requestHideSelf(0) }
            KeyEvent.KEYCODE_BUTTON_X -> startRepeat { send(KeyCode.DELETE, it) }
            KeyEvent.KEYCODE_BUTTON_Y -> startRepeat { send(Constants.CODE_SPACE, it) }
            KeyEvent.KEYCODE_BUTTON_L1 -> startRepeat { send(KeyCode.ARROW_LEFT, it) }
            KeyEvent.KEYCODE_BUTTON_R1 -> startRepeat { send(KeyCode.ARROW_RIGHT, it) }
            KeyEvent.KEYCODE_BUTTON_START -> send(Constants.CODE_ENTER, 0)
            else -> return false
        }
        consumed.add(keyCode)
        return true
    }

    fun onKeyUp(keyCode: Int): Boolean {
        if (!consumed.remove(keyCode)) return false
        if (keyCode == KeyEvent.KEYCODE_BUTTON_A) release(MotionEvent.ACTION_UP)
        else stopRepeat()
        return true
    }

    /** O direcional pode chegar como eixo HAT; o analogico esquerdo tambem navega. */
    fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK)) return false
        if (view() == null) {
            if (axisDirection != 0) { axisDirection = 0; stopRepeat() }
            return ime.isInputViewShown
        }
        val direction = direction(event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y))
            .takeIf { it != 0 } ?: direction(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y))
        if (direction == axisDirection) return direction != 0
        axisDirection = direction
        if (direction == 0) stopRepeat() else startRepeat { move(direction) }
        return true
    }

    fun reset() {
        stopRepeat()
        release(MotionEvent.ACTION_CANCEL)
        axisDirection = 0
        KeyboardSwitcher.getInstance().mainKeyboardView?.clearGamepadKey()
    }

    private fun direction(x: Float, y: Float) = when {
        maxOf(kotlin.math.abs(x), kotlin.math.abs(y)) < 0.6f -> 0
        kotlin.math.abs(x) >= kotlin.math.abs(y) -> if (x < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        else -> if (y < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN
    }

    private fun move(direction: Int) {
        val view = view() ?: return stopRepeat()
        if (touchDownTime == 0L) return view.moveGamepadKey(direction)
        // A segurado com o painel de acentos aberto: o direcional escolhe o acento
        val target = view.getPopupTarget(touchX.toInt(), touchY.toInt(), direction) ?: return
        touchX = target.x.toFloat()
        touchY = target.y.toFloat()
        touch(view, MotionEvent.ACTION_MOVE)
    }

    private fun press(view: MainKeyboardView) {
        if (view.showGamepadKey()) return // o primeiro toque so mostra onde esta
        val center = view.gamepadKeyCenter ?: return
        touchX = center.x.toFloat()
        touchY = center.y.toFloat()
        touchDownTime = SystemClock.uptimeMillis()
        touch(view, MotionEvent.ACTION_DOWN)
    }

    private fun release(action: Int) {
        if (touchDownTime == 0L) return
        KeyboardSwitcher.getInstance().mainKeyboardView?.let { touch(it, action) }
        touchDownTime = 0L
    }

    private fun touch(view: MainKeyboardView, action: Int) {
        val properties = MotionEvent.PointerProperties().apply { id = POINTER_ID; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val coords = MotionEvent.PointerCoords().apply { x = touchX; y = touchY; pressure = 1f; size = 1f }
        val event = MotionEvent.obtain(touchDownTime, SystemClock.uptimeMillis(), action, 1, arrayOf(properties), arrayOf(coords),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        view.processMotionEvent(event)
        event.recycle()
    }

    private fun send(code: Int, repeatCount: Int) {
        if (!ime.isInputViewShown) return stopRepeat()
        val listener = ime.mKeyboardActionListener
        listener.onPressKey(code, repeatCount, 1, HapticEvent.KEY_PRESS)
        listener.onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, repeatCount > 0)
        listener.onReleaseKey(code, false)
    }

    private fun startRepeat(action: (Int) -> Unit) {
        stopRepeat()
        var count = 0
        val runnable = object : Runnable {
            override fun run() {
                action(count++)
                if (repeating === this) handler.postDelayed(this, if (count == 1) FIRST_REPEAT_MS else REPEAT_MS)
            }
        }
        repeating = runnable
        runnable.run()
    }

    private fun stopRepeat() {
        repeating?.let { handler.removeCallbacks(it) }
        repeating = null
    }

    private companion object {
        const val POINTER_ID = 9 // longe dos dedos reais
        const val FIRST_REPEAT_MS = 350L
        const val REPEAT_MS = 80L
    }
}
