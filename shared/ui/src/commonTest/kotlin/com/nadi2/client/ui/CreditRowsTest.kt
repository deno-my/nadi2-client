package com.nadi2.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class CreditRowsTest {
    @Test
    fun aCallCostsFourDecimalsUnderACent() {
        val costs = mapOf(0L to "$0.00", -30L to "<$0.0001", -50L to "$0.0001", -400L to "$0.0004", -8_300L to "$0.0083", -9_949L to "$0.0099", -9_950L to "$0.01", -1_250_000L to "$1.25")
        for ((micros, text) in costs) assertEquals(text, callCost(micros), "$micros")
    }
}
