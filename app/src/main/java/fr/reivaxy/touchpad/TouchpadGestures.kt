package fr.reivaxy.touchpad

import kotlin.math.hypot

data class TouchPoint(val x: Float, val y: Float)

/** Platform-independent gesture recognition, with coordinates in density-independent pixels. */
class TouchpadGestures(
    send: (buttons: Int, x: Int, y: Int, wheel: Int) -> Unit,
    private val touchSlop: Float = 8f,
    private val tapTimeout: Long = 250,
    private val doubleTapTimeout: Long = 300,
    private val doubleTapSlop: Float = 48f,
    private val movementSlop: Float = touchSlop
) {
    private val batcher = MouseReportBatcher(send)
    private val send = batcher::send
    fun batch(block: () -> Unit) = batcher.batch(block)

    var sensitivity = 1.5f
    var naturalScrolling = true
    private var points = emptyMap<Int, TouchPoint>()
    private val origins = mutableMapOf<Int, TouchPoint>()
    private var startedAt = 0L
    private var maxFingers = 0
    private var moved = false
    private var pointerMoved = false
    private var dragging = false
    private var pendingDrag = false
    private var pendingClick = false
    val tapCommitDelay: Long get() = doubleTapTimeout
    private var lastTapAt: Long? = null
    private var lastTapPoint: TouchPoint? = null
    private var remainderX = 0f
    private var remainderY = 0f
    private var remainderWheel = 0f

    fun begin(contacts: Map<Int, TouchPoint>, time: Long) {
        cancel(clearLastTap = false)
        points = contacts
        origins.putAll(contacts)
        startedAt = time
        maxFingers = contacts.size
        val point = contacts.values.firstOrNull()
        val previous = lastTapPoint
        val previousTime = lastTapAt
        pendingDrag = contacts.size == 1 && point != null && previous != null &&
            previousTime != null && time - previousTime in 0..doubleTapTimeout &&
            distance(point, previous) <= doubleTapSlop
        if (!pendingDrag) flushPendingTap()
        lastTapAt = null
        lastTapPoint = null
    }

    /** Delay the second press until movement/hold so a second finger can still right-click. */
    fun hold() {
        if (pendingDrag && points.size == 1 && maxFingers == 1) {
            pendingDrag = false
            // Suppress the first click: a click followed by a press is a host double-click,
            // which maximizes title bars and can interfere with window-border resizing.
            pendingClick = false
            dragging = true
            send(MouseReport.LEFT, 0, 0, 0)
        }
    }

    fun changeContacts(contacts: Map<Int, TouchPoint>) {
        if (contacts.size > maxFingers) maxFingers = contacts.size
        contacts.forEach { (id, point) -> origins.putIfAbsent(id, point) }
        if (contacts.size > 1) {
            pendingDrag = false
            flushPendingTap()
        }
        if (contacts.size > 1 && dragging) {
            dragging = false
            moved = true
            send(0, 0, 0, 0)
        }
        points = contacts // Rebaseline: adding/removing a finger must not jump the pointer.
        remainderX = 0f
        remainderY = 0f
        remainderWheel = 0f
    }

    fun move(contacts: Map<Int, TouchPoint>) {
        if (contacts.keys != points.keys) {
            changeContacts(contacts)
            return
        }
        val wasPointerMoved = pointerMoved
        if (contacts.any { (id, point) -> distance(point, origins.getValue(id)) > touchSlop }) {
            moved = true
        }
        if (contacts.any { (id, point) -> distance(point, origins.getValue(id)) > movementSlop }) {
            pointerMoved = true
        }
        if (pointerMoved && pendingDrag) hold()
        if (contacts.isNotEmpty() && (pointerMoved || dragging)) {
            val baseline = if (!wasPointerMoved) origins else points
            if (contacts.size == 1 && maxFingers == 1) {
                val (id, point) = contacts.entries.first()
                val old = baseline.getValue(id)
                remainderX += (point.x - old.x) * sensitivity
                remainderY += (point.y - old.y) * sensitivity
                val x = remainderX.toInt()
                val y = remainderY.toInt()
                remainderX -= x
                remainderY -= y
                if (x != 0 || y != 0) send(if (dragging) MouseReport.LEFT else 0, x, y, 0)
            } else if (contacts.size == 2 && maxFingers == 2) {
                val dy = contacts.entries.sumOf { (id, point) ->
                    (point.y - baseline.getValue(id).y).toDouble()
                }.toFloat() / 2
                remainderWheel += dy / 32f * if (naturalScrolling) 1 else -1
                val wheel = remainderWheel.toInt()
                remainderWheel -= wheel
                if (wheel != 0) send(0, 0, 0, wheel)
            }
        }
        points = contacts
    }

    fun finish(time: Long) {
        if (dragging) {
            send(0, 0, 0, 0)
        } else if (!moved && time - startedAt in 0..tapTimeout && maxFingers in 1..2) {
            if (maxFingers == 1) {
                if (pendingDrag && pendingClick) {
                    flushPendingTap()
                    click(MouseReport.LEFT)
                } else {
                    pendingClick = true
                    lastTapAt = time
                    lastTapPoint = origins.values.firstOrNull()
                }
            } else click(MouseReport.RIGHT)
        } else {
            flushPendingTap()
        }
        dragging = false
        pendingDrag = false
        reset()
    }

    fun cancel(clearLastTap: Boolean = true) {
        if (dragging) send(0, 0, 0, 0)
        dragging = false
        pendingDrag = false
        reset()
        if (clearLastTap) {
            pendingClick = false
            lastTapAt = null
            lastTapPoint = null
        }
    }

    /** Called by the input view after the second-touch recognition window expires. */
    fun flushPendingTap() {
        if (!pendingClick) return
        pendingClick = false
        lastTapAt = null
        lastTapPoint = null
        click(MouseReport.LEFT)
    }

    private fun click(buttons: Int) {
        send(buttons, 0, 0, 0)
        send(0, 0, 0, 0)
    }

    private fun reset() {
        points = emptyMap()
        origins.clear()
        maxFingers = 0
        moved = false
        pointerMoved = false
        remainderX = 0f
        remainderY = 0f
        remainderWheel = 0f
    }

    private fun distance(a: TouchPoint, b: TouchPoint) = hypot(a.x - b.x, a.y - b.y)
}