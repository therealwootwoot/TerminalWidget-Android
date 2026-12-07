package com.terminalwidget.core

import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AlertsTest {
    private fun a(cond: String, t: Double, vararg mods: (Alert) -> Alert): Alert =
        mods.fold(Alert("1", "NVDA", cond, t, "USD")) { acc, f -> f(acc) }

    @Test fun kinds() {
        assertEquals(AlertKind.PFPCT, AlertKind.of("Depot Tag% >="))
        assertEquals(AlertKind.PFVAL, AlertKind.of("Depot <="))
        assertEquals(AlertKind.PCT, AlertKind.of("Tag% <="))
        assertEquals(AlertKind.SMA, AlertKind.of("> SMA"))
        assertEquals(AlertKind.TRAIL, AlertKind.of("Trailing %"))
        assertEquals(AlertKind.PRICE, AlertKind.of(">="))
    }

    @Test fun priceAndPct() {
        val ctx = AlertContext(price = 105.0, changePct = -3.5)
        assertTrue(Alerts.evaluate(a(">=", 100.0), ctx).met)
        assertFalse(Alerts.evaluate(a("<=", 100.0), ctx).met)
        assertTrue(Alerts.evaluate(a("Tag% <=", -3.0), ctx).met)
        assertFalse(Alerts.evaluate(a("Tag% >=", 3.0), ctx).met)
        assertFalse(Alerts.evaluate(a(">=", 1.0), AlertContext()).ok)
    }

    @Test fun trailingStop() {
        val alert = a("Trailing %", 10.0)
        val e1 = Alerts.evaluate(alert, AlertContext(price = 100.0))
        assertEquals(100.0, e1.peak)
        assertFalse(e1.met)
        val e2 = Alerts.evaluate(alert.copy(peak = 120.0), AlertContext(price = 107.0))
        assertTrue(e2.met) // stop at 108
        assertEquals(120.0, e2.peak)
    }

    @Test fun ekAnd52w() {
        assertTrue(Alerts.evaluate(a("EK% >=", 20.0), AlertContext(price = 121.0, avgCost = 100.0)).met)
        assertTrue(Alerts.evaluate(a("52W Hoch", 2.0), AlertContext(quotePrice = 98.5, high52 = 100.0)).met)
        assertFalse(Alerts.evaluate(a("52W Hoch", 0.0), AlertContext(quotePrice = 98.5, high52 = 100.0)).met)
        assertTrue(Alerts.evaluate(a("52W Tief", 5.0), AlertContext(quotePrice = 52.0, low52 = 50.0)).met)
    }

    @Test fun rsiSma() {
        assertTrue(Alerts.evaluate(a("RSI >=", 70.0), AlertContext(rsi = 75.0)).met)
        assertTrue(Alerts.evaluate(a("< SMA", 0.0), AlertContext(quotePrice = 9.0, sma = 10.0)).met)
        assertFalse(Alerts.evaluate(a("> SMA", 0.0), AlertContext(quotePrice = 9.0, sma = 10.0)).met)
    }

    @Test fun combined() {
        val c = a(">=", 100.0, { it.copy(condition2 = "Tag% >=", target2 = 2.0) })
        assertFalse(Alerts.evaluate(c, AlertContext(price = 105.0, changePct = 1.0)).met)
        assertTrue(Alerts.evaluate(c, AlertContext(price = 105.0, changePct = 2.5)).met)
        assertFalse(Alerts.evaluate(c, AlertContext(price = 105.0)).ok)
        assertEquals("Trailing % geht nur als erste Bedingung.", Alerts.combinationError(">=", "Trailing %"))
        assertEquals("", Alerts.combinationError(">=", "Tag% >="))
    }

    @Test fun checkFiresOnceAndRearms() {
        val alert = a(">=", 100.0, { it.copy(rearmMin = 30) })
        val now = 1_000_000_000L
        val (l1, h1) = Alerts.check(listOf(alert), now) { AlertContext(price = 101.0) }
        assertEquals(1, h1.size)
        assertTrue(l1[0].triggered)
        // still met: no second hit, no re-arm
        val (l2, h2) = Alerts.check(l1, now + 3_600_000) { AlertContext(price = 102.0) }
        assertEquals(0, h2.size)
        assertTrue(l2[0].triggered)
        // no longer met and wait time over: re-armed
        val (l3, _) = Alerts.check(l2, now + 3_600_000) { AlertContext(price = 99.0) }
        assertFalse(l3[0].triggered)
        // no data: unchanged
        val (l4, h4) = Alerts.check(l3, now) { null }
        assertEquals(l3, l4); assertEquals(0, h4.size)
    }

    @Test fun pausedAndExpired() {
        val now = LocalDate.of(2026, 12, 7).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val exp = a(">=", 1.0, { it.copy(expiresAt = "2026-12-06") })
        assertEquals(AlertStatus.Expired, Alerts.status(exp, now, ZoneOffset.UTC))
        assertEquals(AlertStatus.Active, Alerts.status(exp.copy(expiresAt = "2026-12-07"), now, ZoneOffset.UTC))
        val snz = a(">=", 1.0, { it.copy(snoozeUntil = now + 1) })
        assertEquals(AlertStatus.Paused, Alerts.status(snz, now))
        assertEquals(0, Alerts.check(listOf(snz), now) { AlertContext(price = 5.0) }.second.size)
        assertEquals("2027-01-07", Alerts.expiryDate(31, LocalDate.of(2026, 12, 7)))
        val tomorrow8 = Alerts.snoozeUntil("Tomorrow", now, ZoneOffset.UTC)
        assertEquals(LocalDate.of(2026, 12, 8).atTime(8, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), tomorrow8)
    }

    @Test fun desktopAlertsJson() {
        val text = "﻿" + """[
          {"Id":"a1","Ticker":"nvda","Condition":"Tag% >=","TargetPrice":5,"Currency":"USD","Triggered":true,
           "Note":"Gewinne mitnehmen","RearmMin":60,"TriggeredAt":"2026-12-01T15:30:00.1234567+01:00","ExpiresAt":"",
           "Peak":0,"Push":true},
          {"Id":"a2","Ticker":"SAP.DE","Condition":">=","TargetPrice":200,"Currency":"EUR","Condition2":"RSI <=","Target2":30,"SnoozeUntil":"2026-12-08T08:00:00"},
          {"Condition":">="},
          {"Ticker":"NVDA","Type":"Kauf"}
        ]"""
        val l = StateCodec.decodeAlerts(text)!!
        assertEquals(2, l.size)
        assertEquals("NVDA", l[0].ticker)
        assertTrue(l[0].triggered)
        assertEquals(60, l[0].rearmMin)
        assertTrue(l[0].triggeredAt > 0)
        assertEquals("RSI <=", l[1].condition2)
        assertTrue(l[1].snoozeUntil > 0)
        assertEquals(l, StateCodec.decodeAlerts(StateCodec.encodeAlerts(l)))
    }

    @Test fun indicators() {
        val p = (1..30).map { it.toDouble() }
        assertEquals(28.0, Indicators.lastValid(Indicators.sma(p, 5)))
        assertEquals(100.0, Indicators.lastValid(Indicators.rsi(p, 14)))
        val flat = listOf(10.0, 11.0, 10.0, 11.0, 10.0, 11.0, 10.0, 11.0, 10.0, 11.0, 10.0, 11.0, 10.0, 11.0, 10.0, 11.0)
        val r = Indicators.lastValid(Indicators.rsi(flat, 14))!!
        assertTrue(r in 40.0..60.0)
    }
}
