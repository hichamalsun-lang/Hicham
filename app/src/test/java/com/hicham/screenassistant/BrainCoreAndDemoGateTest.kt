package com.hicham.screenassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainCoreAndDemoGateTest {

    @Test
    fun parsesValidOhlcRowsAndSkipsInvalidRows() {
        val candles = BrainCore.parseCandles(
            "1.0000,1.0020,0.9990,1.0010\n" +
                "bad row\n" +
                "1.0010,1.0030,1.0000,1.0020"
        )
        assertEquals(2, candles.size)
        assertEquals(1.0010, candles.first().close, 0.000001)
    }

    @Test
    fun parsesTelegramCallAndAsset() {
        val parsed = BrainCore.parseTelegram("EUR/USD OTC CALL 1M")
        assertEquals(TradeSignal.CALL, parsed.direction)
        assertNotNull(parsed.asset)
        assertTrue(parsed.valid)
        assertEquals(1, parsed.minutes)
    }

    @Test
    fun rejectsConflictingOrExpiredTelegramText() {
        val conflicting = BrainCore.parseTelegram("EUR/USD CALL PUT")
        val expired = BrainCore.parseTelegram("EUR/USD CALL EXPIRED")
        assertFalse(conflicting.valid)
        assertEquals(null, conflicting.direction)
        assertFalse(expired.valid)
    }

    @Test
    fun demoGateRejectsRealAccount() {
        val gate = PocketOptionDemoGate()
        assertTrue(gate.armDemoOnly())
        val intent = PocketOptionTradeIntent(
            signalId = "real-test",
            asset = "EUR/USD OTC",
            direction = TradeSignal.CALL,
            expiryMinutes = 1,
            amount = 1.0,
            environment = BrokerEnvironment.REAL
        )
        val result = gate.validate(intent)
        assertFalse(result.approved)
    }

    @Test
    fun demoGateAcceptsOnlyValidatedDemoIntentAndRejectsDuplicate() {
        val gate = PocketOptionDemoGate()
        assertTrue(gate.armDemoOnly())
        val intent = PocketOptionTradeIntent(
            signalId = "demo-test",
            asset = "EUR/USD OTC",
            direction = TradeSignal.PUT,
            expiryMinutes = 5,
            amount = 1.0,
            environment = BrokerEnvironment.DEMO
        )
        val first = gate.validate(intent)
        val second = gate.validate(intent)
        assertTrue(first.approved)
        assertFalse(second.approved)
        assertTrue(first.reason.contains("لم يُرسل أمر"))
    }

    @Test
    fun demoGateRejectsWaitAndUnsupportedExpiry() {
        val gate = PocketOptionDemoGate()
        assertTrue(gate.armDemoOnly())
        val waitIntent = PocketOptionTradeIntent(
            signalId = "wait-test",
            asset = "EUR/USD OTC",
            direction = TradeSignal.WAIT,
            expiryMinutes = 1,
            amount = 1.0,
            environment = BrokerEnvironment.DEMO
        )
        val longExpiry = waitIntent.copy(
            signalId = "expiry-test",
            direction = TradeSignal.CALL,
            expiryMinutes = 2
        )
        assertFalse(gate.validate(waitIntent).approved)
        assertFalse(gate.validate(longExpiry).approved)
    }
}
