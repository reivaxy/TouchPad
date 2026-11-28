package fr.reivaxy.touchpad

import org.junit.Assert.*
import org.junit.Test

class MouseReportTest {
    @Test fun encodesSignedMovementAndButtons() {
        assertArrayEquals(byteArrayOf(1, -127, 127, -1), MouseReport.encode(MouseReport.LEFT, -127, 127, -1))
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), MouseReport.encode(0))
    }

    @Test fun splitsLargeMovementWithoutLosingDistance() {
        val reports = MouseReport.split(MouseReport.RIGHT, 500, -300, 260)
        assertEquals(500, reports.sumOf { it[1].toInt() })
        assertEquals(-300, reports.sumOf { it[2].toInt() })
        assertEquals(260, reports.sumOf { it[3].toInt() })
        assertTrue(reports.all { it[0].toInt() == MouseReport.RIGHT && it.size == 4 })
        assertTrue(reports.flatMap { it.drop(1) }.all { it.toInt() in -127..127 })
    }

    @Test fun bootProtocolHasThreeBytesAndNoWheel() {
        val reports = MouseReport.split(0, -260, 100, 300, boot = true)
        assertTrue(reports.all { it.size == 3 })
        assertEquals(-260, reports.sumOf { it[1].toInt() })
        assertEquals(100, reports.sumOf { it[2].toInt() })
    }

    @Test(expected = IllegalArgumentException::class) fun rejectsOverflow() {
        MouseReport.encode(0, 128)
    }
}