package com.handboardvr.app

import com.handboardvr.app.apps.CalculatorEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorEvaluatorTest {
    @Test
    fun evaluatesArithmeticAndPrecedence() {
        val result = CalculatorEvaluator.evaluate("2 + 3 * 4 - 5").getOrThrow()
        assertEquals(9.0, result, 1e-6)
    }

    @Test
    fun evaluatesSqrtAndTrigDegrees() {
        val result = CalculatorEvaluator.evaluate("(12 + 8) * sqrt(16) + sin(30)").getOrThrow()
        assertEquals(80.5, result, 1e-5)
    }

    @Test
    fun handlesPowerAndUnicodeSymbols() {
        val result = CalculatorEvaluator.evaluate("2^3 × 5 ÷ 4").getOrThrow()
        assertEquals(10.0, result, 1e-6)
    }

    @Test
    fun formatsCleanIntegers() {
        assertEquals("42", CalculatorEvaluator.formatResult(42.0))
        assertEquals("3.5", CalculatorEvaluator.formatResult(3.5))
    }

    @Test
    fun rejectsMalformedExpression() {
        assertTrue(CalculatorEvaluator.evaluate("(3 + 4").isFailure)
    }
}
