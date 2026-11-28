package fr.reivaxy.touchpad

/** Merge samples already delivered in one MotionEvent; never wait for a timer or another frame. */
class MouseReportBatcher(private val output: (Int, Int, Int, Int) -> Unit) {
    private var depth = 0
    private var pending = false
    private var buttons = 0
    private var x = 0
    private var y = 0
    private var wheel = 0

    fun batch(block: () -> Unit) {
        depth++
        try {
            block()
        } finally {
            depth--
            if (depth == 0) flush()
        }
    }

    fun send(buttons: Int, x: Int, y: Int, wheel: Int) {
        if (depth == 0) {
            output(buttons, x, y, wheel)
            return
        }
        // Button-only reports are ordering barriers: presses/releases must never be merged away.
        if (x == 0 && y == 0 && wheel == 0) {
            flush()
            output(buttons, x, y, wheel)
            return
        }
        if (pending && this.buttons != buttons) flush()
        pending = true
        this.buttons = buttons
        this.x += x
        this.y += y
        this.wheel += wheel
    }

    private fun flush() {
        if (!pending) return
        val b = buttons
        val dx = x
        val dy = y
        val dw = wheel
        pending = false
        x = 0
        y = 0
        wheel = 0
        if (dx != 0 || dy != 0 || dw != 0) output(b, dx, dy, dw)
    }
}