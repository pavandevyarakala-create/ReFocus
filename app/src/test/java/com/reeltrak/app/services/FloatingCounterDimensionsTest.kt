package com.reeltrak.app.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class FloatingCounterDimensionsTest {

    @Test
    fun `single digit counts 0 to 9 share identical width`() {
        val expected = counterWidthDpForCount(0)
        for (count in 1..9) {
            assertEquals("Count $count should match single-digit width", expected, counterWidthDpForCount(count))
        }
    }

    @Test
    fun `two digit counts 10 to 99 share identical width and differ from single digit`() {
        val singleDigit = counterWidthDpForCount(9)
        val twoDigit = counterWidthDpForCount(10)
        assertNotEquals(singleDigit, twoDigit)
        for (count in 10..99) {
            assertEquals("Count $count should match two-digit width", twoDigit, counterWidthDpForCount(count))
        }
    }

    @Test
    fun `three digit counts 100 to 999 share identical width and differ from two digit`() {
        val twoDigit = counterWidthDpForCount(99)
        val threeDigit = counterWidthDpForCount(100)
        assertNotEquals(twoDigit, threeDigit)
        for (count in 100..999) {
            assertEquals("Count $count should match three-digit width", threeDigit, counterWidthDpForCount(count))
        }
    }

    @Test
    fun `four digit counts 1000 to 9999 share identical width and differ from three digit`() {
        val threeDigit = counterWidthDpForCount(999)
        val fourDigit = counterWidthDpForCount(1000)
        assertNotEquals(threeDigit, fourDigit)
        for (count in 1000..9999) {
            assertEquals("Count $count should match four-digit width", fourDigit, counterWidthDpForCount(count))
        }
    }
}
