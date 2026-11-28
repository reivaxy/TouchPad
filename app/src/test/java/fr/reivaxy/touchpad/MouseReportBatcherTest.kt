package fr.reivaxy.touchpad

import org.junit.Assert.*
import org.junit.Test

class MouseReportBatcherTest {
    private val reports = mutableListOf<List<Int>>()
    private val batcher = MouseReportBatcher { b, x, y, w -> reports.add(listOf(b, x, y, w)) }

    @Test fun historicalSamplesBecomeOneReportImmediatelyAtEndOfEvent() {
        batcher.batch {
            repeat(20) { batcher.send(0, 2, -1, 0) }
            assertTrue(reports.isEmpty())
        }
        assertEquals(listOf(listOf(0, 40, -20, 0)), reports)
    }

    @Test fun clickAndDragTransitionsRemainInOrder() {
        batcher.batch {
            batcher.send(0, 4, 2, 0)
            batcher.send(1, 0, 0, 0)
            batcher.send(1, 3, 0, 0)
            batcher.send(1, 5, 0, 0)
            batcher.send(0, 0, 0, 0)
        }
        assertEquals(listOf(listOf(0, 4, 2, 0), listOf(1, 0, 0, 0),
            listOf(1, 8, 0, 0), listOf(0, 0, 0, 0)), reports)
    }

    @Test fun outsideBatchReportsAreImmediate() {
        batcher.send(1, 0, 0, 0)
        assertEquals(1, reports.size)
        batcher.send(0, 0, 0, 0)
        assertEquals(2, reports.size)
    }

    @Test fun nestedBatchesAndLargeMovementRetainAllDisplacement() {
        batcher.batch {
            batcher.send(0, 300, -200, 1)
            batcher.batch { batcher.send(0, 200, -100, 2) }
        }
        val split = MouseReport.split(0, reports.single()[1], reports.single()[2], reports.single()[3])
        assertEquals(500, split.sumOf { it[1].toInt() })
        assertEquals(-300, split.sumOf { it[2].toInt() })
        assertEquals(3, split.sumOf { it[3].toInt() })
    }

    @Test fun exceptionsFlushAndDoNotLeaveBatchingEnabled() {
        try {
            batcher.batch {
                batcher.send(0, 4, 0, 0)
                error("test")
            }
        } catch (_: IllegalStateException) { }
        batcher.send(0, 5, 0, 0)
        assertEquals(listOf(listOf(0, 4, 0, 0), listOf(0, 5, 0, 0)), reports)
    }
}