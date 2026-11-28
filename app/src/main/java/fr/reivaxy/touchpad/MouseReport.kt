package fr.reivaxy.touchpad

/** Standard relative HID mouse: three buttons, X, Y, and vertical wheel. No report ID. */
object MouseReport {
    const val LEFT = 1
    const val RIGHT = 2

    val descriptor: ByteArray = intArrayOf(
        0x05, 0x01,       // Usage page: Generic Desktop
        0x09, 0x02,       // Usage: Mouse
        0xA1, 0x01,       // Application collection
        0x09, 0x01,       // Usage: Pointer
        0xA1, 0x00,       // Physical collection
        0x05, 0x09,       // Usage page: Button
        0x19, 0x01, 0x29, 0x03,
        0x15, 0x00, 0x25, 0x01,
        0x95, 0x03, 0x75, 0x01,
        0x81, 0x02,       // Three one-bit buttons
        0x95, 0x01, 0x75, 0x05,
        0x81, 0x03,       // Five padding bits
        0x05, 0x01,
        0x09, 0x30, 0x09, 0x31, 0x09, 0x38,
        0x15, 0x81, 0x25, 0x7F, // Logical range -127..127
        0x75, 0x08, 0x95, 0x03,
        0x81, 0x06,       // Relative X, Y, wheel
        0xC0, 0xC0
    ).map(Int::toByte).toByteArray()

    fun encode(buttons: Int, x: Int = 0, y: Int = 0, wheel: Int = 0, boot: Boolean = false): ByteArray {
        require(buttons in 0..7)
        require(x in -127..127 && y in -127..127 && wheel in -127..127)
        val report = byteArrayOf(buttons.toByte(), x.toByte(), y.toByte(), wheel.toByte())
        return if (boot) report.copyOf(3) else report
    }

    /** Split, rather than clamp, so a fast swipe never loses displacement. */
    fun split(buttons: Int, x: Int, y: Int, wheel: Int, boot: Boolean = false): List<ByteArray> {
        var remainingX = x
        var remainingY = y
        var remainingWheel = if (boot) 0 else wheel
        return buildList {
            do {
                val dx = remainingX.coerceIn(-127, 127)
                val dy = remainingY.coerceIn(-127, 127)
                val dw = remainingWheel.coerceIn(-127, 127)
                add(encode(buttons, dx, dy, dw, boot))
                remainingX -= dx
                remainingY -= dy
                remainingWheel -= dw
            } while (remainingX != 0 || remainingY != 0 || remainingWheel != 0)
        }
    }
}