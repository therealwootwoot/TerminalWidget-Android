package com.terminalwidget.app

import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.ui.ChartScreen
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.core.Alert
import com.terminalwidget.core.Bar
import com.terminalwidget.core.CashAccount
import com.terminalwidget.core.CashEntry
import com.terminalwidget.core.ChartOptions
import com.terminalwidget.core.ChartSeries
import com.terminalwidget.core.ChartType
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Position
import com.terminalwidget.core.Quote
import com.terminalwidget.core.Timeframe
import com.terminalwidget.core.TradingPeriod
import com.terminalwidget.core.Transaction
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.sin
import kotlin.random.Random

/**
 * Renders the app with sample data into app/build/screens (PNG files) (CI pushes them to the
 * "screenshots" branch). Not a pass/fail test: it exists so the look can be checked without a phone.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private val now = System.currentTimeMillis() / 1000

    private fun walk(seed: Int, n: Int, start: Double, vol: Double): List<Double> {
        val r = Random(seed)
        var p = start
        return List(n) { i -> p *= 1 + (r.nextDouble() - 0.5) * vol + sin(i / 9.0) * vol / 6; p }
    }

    private fun tp() = TradingPeriod(now - 3 * 3600, now + 3 * 3600, now - 8 * 3600, now + 7 * 3600, -18000, false, "America/New_York")

    private fun quote(sym: String, name: String, cur: String, price: Double, prev: Double, seed: Int, rsi: Double, ext: Double? = null) =
        Quote(sym, name, cur, price, prev, "NasdaqGS", now, walk(seed, 60, prev, 0.01) + price, price * 1.35, price * 0.7, rsi, price * 1.01,
            extPrice = ext, extSession = if (ext != null) "POST" else "", tp = tp())

    @Before fun seed() {
        val store = Store(ApplicationProvider.getApplicationContext<Application>())
        store.watchlists = listOf(com.terminalwidget.app.data.WatchlistRef("main", "Favoriten"), com.terminalwidget.app.data.WatchlistRef("l2", "Dividenden"), com.terminalwidget.app.data.WatchlistRef("l3", "Tech"))
        store.setWatchlistOf("l2", listOf("SAP.DE", "MSFT"))
        store.setWatchlistOf("l3", listOf("NVDA", "AMD"))
        store.watchlist = listOf("NVDA", "ABBN.SW", "MSFT", "AAPL", "AMD", "AMZN", "SAP.DE")
        store.quotes = listOf(
            quote("NVDA", "NVIDIA Corporation", "USD", 129.54, 130.83, 1, 27.1, 130.2),
            quote("ABBN.SW", "ABB Ltd", "CHF", 69.36, 69.40, 2, 40.0),
            quote("MSFT", "Microsoft Corporation", "USD", 467.32, 458.75, 3, 58.5, 466.9),
            quote("AAPL", "Apple Inc.", "USD", 350.43, 349.45, 4, 54.3),
            quote("AMD", "Advanced Micro Devices, Inc.", "USD", 416.80, 428.77, 5, 33.1),
            quote("AMZN", "Amazon.com, Inc.", "USD", 257.63, 255.31, 6, 71.2),
            quote("SAP.DE", "SAP SE", "EUR", 241.10, 238.20, 7, 62.0),
        ).associateBy { it.symbol }
        store.fx = FxRates(mapOf("USD" to 1.08, "CHF" to 0.94, "GBP" to 0.84))
        store.positions = listOf(
            Position("NVDA", 40.0, 98.20, "USD"), Position("MSFT", 12.0, 380.0, "USD"),
            Position("SAP.DE", 25.0, 180.5, "EUR"), Position("AMD", 15.0, 455.0, "USD"),
        )
        store.transactions = listOf(
            Transaction("t1", "2025-03-04", "NVDA", Transaction.BUY, 40.0, 98.20, 4.9, "USD"),
            Transaction("t2", "2025-06-12", "MSFT", Transaction.BUY, 12.0, 380.0, 4.9, "USD"),
            Transaction("t3", "2025-09-02", "SAP.DE", Transaction.BUY, 25.0, 180.5, 4.9, "EUR"),
            Transaction("t4", "2026-02-20", "AMD", Transaction.BUY, 15.0, 455.0, 4.9, "USD"),
            Transaction("t5", "2026-06-11", "MSFT", Transaction.DIVIDEND, 0.0, 9.96, 1.49, "USD"),
        )
        store.alerts = listOf(
            Alert("a1", "NVDA", "<=", 125.0, "USD"),
            Alert("a2", "MSFT", "RSI >=", 70.0, "USD", note = "Teilverkauf prüfen"),
            Alert("a3", "AMD", "Tag% <=", -2.5, "USD", triggered = true, triggeredAt = System.currentTimeMillis() - 3_600_000),
        )
        store.cash = CashAccount(true, "EUR", listOf("t1", "t2", "t3", "t4", "t5"),
            listOf(CashEntry("c1", "2026-01-02", CashAccount.START, 2500.0, "EUR"), CashEntry("c2", "2026-11-30", CashAccount.INTEREST, 4.12, "EUR")), false)
        store.lastUpdate = System.currentTimeMillis()
    }

    private val TOOLS = "Filter, Sortieren, Hinzufügen"

    private fun shell(name: String, vararg clicks: String) {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow(null)) } }
        clicks.forEach {
            if (it == "<scroll>") compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.2f) }
            else if (it in listOf("Einstellungen", TOOLS)) compose.onAllNodesWithContentDescription(it).onFirst().performClick()
            else if (it.startsWith("<tab>")) compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(it.drop(5))).performScrollTo().performClick()
            else {
                val node = if (it in listOf("Depot", "Alarme", "Listen")) {
                    compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(it))
                } else compose.onAllNodesWithText(it).onFirst()
                node.assertIsDisplayed().performClick()
            }
            compose.waitForIdle()
        }
        when (clicks.lastOrNull()) {
            "<tab>Cash" -> compose.onAllNodesWithText("KONTOSTAND").onFirst().assertIsDisplayed()
            "<tab>Jahre & Steuer" -> compose.onAllNodesWithText("Ergebnis").onFirst().assertExists()
        }
        compose.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun accessibleTabNavigation() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        val open = MutableStateFlow<String?>(null)
        compose.setContent { TerminalTheme { App(vm, open) } }
        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        for (label in listOf("Depot", "Markt", "Alarme", "Listen", "Start")) {
            val node = compose.onNode(tab and hasText(label))
            node.assertIsDisplayed().performClick()
            compose.waitForIdle()
            node.assertIsSelected()
        }
    }

    @Test fun dashboard() = shell("23-uebersicht")
    @Test @Config(qualifiers = "w960dp-h600dp-land-xhdpi")
    fun dashboardWide() = shell("24-uebersicht-breit")
    @Test fun cloudSetup() = shell("25-cloud", "Einstellungen", "PC und Cloud")
    @Test fun watchlist() = shell("01-watchlist", "Listen")
    @Test fun watchlistList() = shell("01b-watchlist-liste", "Listen", "<scroll>")

    @Test fun onboarding() {
        com.terminalwidget.app.data.Store(ApplicationProvider.getApplicationContext()).prefs.edit().clear().commit()
        shell("00-erster-start")
    }

    @Test @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun smallLargeFont() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        shell("10-klein-grosse-schrift")
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    @Test fun addSheet() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow("watchlist")) } }
        compose.onAllNodesWithContentDescription(TOOLS).onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Wert hinzufügen").onFirst().performClick()
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/screens/11-hinzufuegen.png")
    }
    @Test fun heatmap() {
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("tw_ui", 0).edit().putBoolean("wl_tiles", true).commit()
        shell("16-heatmap", "Listen")
    }
    @Test fun watchlistEdit() = shell("12-watchlist-bearbeiten", "Listen", TOOLS, "Bearbeiten")

    @Test fun lockScreen() {
        compose.setContent { TerminalTheme { com.terminalwidget.app.ui.LockScreen(onUnlock = {}) } }
        compose.onRoot().captureRoboImage("build/screens/13-sperre.png")
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    @Test fun positionSheet() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow("chart:NVDA")) } }
        compose.waitForIdle()
        compose.onAllNodesWithText("Position").onFirst().performClick()
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/screens/14-position.png")
    }

    @Test fun depot() = shell("02-depot", "Depot")
    @Test fun bookings() = shell("04-buchungen", "Depot", "Buchungen")
    @Test fun cash() = shell("05-cash", "Depot", "Buchungen", "<tab>Cash")
    @Test fun alerts() = shell("06-alarme", "Alarme")
    @Test fun settings() = shell("07-einstellungen", "Einstellungen")
    @Test fun analysis() = shell("08-analyse", "Depot", "Auswertung")
    @Test fun years() = shell("09-jahre", "Depot", "Auswertung", "<tab>Jahre & Steuer")

    private fun series(): ChartSeries {
        val closes = walk(11, 160, 150.0, 0.018)
        val t0 = now - 160 * 3600L * 7
        val bars = closes.mapIndexed { i, c ->
            val o = if (i == 0) c else closes[i - 1]
            Bar(t0 + i * 3600L * 7, c, o, maxOf(o, c) * 1.004, minOf(o, c) * 0.996, 1e6 + (i % 13) * 3e5)
        }
        return ChartSeries("NVDA", "NVIDIA Corporation", "USD", "NasdaqGS", 129.54, 130.83, now, -18000, bars, 243.37, 124.5, tp())
    }

    private fun chart(name: String, options: ChartOptions) {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        val chart = ChartState("NVDA", Timeframe.M1, series(), options = options)
        compose.setContent {
            TerminalTheme { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(com.terminalwidget.app.ui.TwColors.Bg)) {
                ChartScreen(chart, vm.state.collectAsState().value, {}, {}, {}, {}, {})
            } }
        }
        compose.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun chartFullscreen() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        val chart = ChartState("NVDA", Timeframe.M1, series(), options = ChartOptions(type = ChartType.CANDLE))
        compose.setContent { TerminalTheme { com.terminalwidget.app.ui.FullscreenChart(chart, vm.state.collectAsState().value, {}, {}, {}) } }
        compose.onRoot().captureRoboImage("build/screens/17-vollbild.png")
    }

    @Test fun market() {
        val rnd = java.util.Random(7)
        val quotes = com.terminalwidget.app.ui.Markets.symbols.associateWith { sym ->
            val p = 50.0 + rnd.nextInt(20000) / 10.0
            val chg = (rnd.nextDouble() - 0.45) * 0.05
            com.terminalwidget.core.Quote(sym, sym, "USD", p, p / (1 + chg), spark = List(40) { i -> p * (1 + 0.02 * kotlin.math.sin(i / 5.0 + rnd.nextDouble())) })
        }
        compose.setContent { TerminalTheme { com.terminalwidget.app.ui.MarketScreen(quotes, false, System.currentTimeMillis(), {}) } }
        compose.onRoot().captureRoboImage("build/screens/18-markt.png")
    }

    @Test fun dividends() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        val store = Store(ApplicationProvider.getApplicationContext<Application>())
        val t = java.time.LocalDate.now()
        fun d(m: Long) = t.minusMonths(m).minusDays(3).toString()
        fun h(cur: String, vararg x: Pair<String, Double>) = com.terminalwidget.core.DailyHistory(listOf(t.toString()), listOf(1.0), cur, dividends = x.toList())
        val hist = mapOf(
            "MSFT" to h("USD", d(1) to 0.83, d(4) to 0.83, d(7) to 0.83, d(10) to 0.75),
            "NVDA" to h("USD", d(0) to 0.01, d(3) to 0.01, d(6) to 0.01, d(9) to 0.01),
            "SAP.DE" to h("EUR", d(7) to 2.35),
        )
        val c = com.terminalwidget.core.Dividends.build(store.positions, hist, store.quotes, store.fx, "EUR", store.transactions, t)
        compose.setContent { TerminalTheme { com.terminalwidget.app.ui.DividendsView(vm.state.collectAsState().value, AnalysisFeature.DividendState(false, c, 1), {}) } }
        compose.onRoot().captureRoboImage("build/screens/19-dividenden.png")
    }

    @Test fun chartLine() = chart("03a-chart-linie", ChartOptions())
    @Test fun chartCandles() = chart("03b-chart-kerzen", ChartOptions(type = ChartType.CANDLE, showBollinger = true))

    // ---- ported desktop features (Dez. 2026) ----
    private fun dailyHist(seed: Int, vol: Double, drift: Double = 0.0004): com.terminalwidget.core.DailyHistory {
        val r = java.util.Random(seed.toLong()); val common = java.util.Random(99)
        val d = ArrayList<String>(); val c = ArrayList<Double>()
        var day = java.time.LocalDate.now().minusYears(3); var p = 100.0
        while (!day.isAfter(java.time.LocalDate.now())) {
            if (day.dayOfWeek.value <= 5) { p *= 1 + drift + vol * (0.6 * common.nextGaussian() + 0.8 * r.nextGaussian()); d += day.toString(); c += p }
            day = day.plusDays(1)
        }
        return com.terminalwidget.core.DailyHistory(d, c, "USD")
    }

    private fun riskData() = AnalysisFeature.RiskData(false, 3, "URTH",
        mapOf("NVDA" to dailyHist(1, 0.028), "MSFT" to dailyHist(2, 0.015), "SAP.DE" to dailyHist(3, 0.014), "AMD" to dailyHist(4, 0.03)),
        dailyHist(5, 0.009), 1, listOf("AMD", "MSFT", "NVDA", "SAP.DE"))

    @Test fun risk() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent { TerminalTheme { com.terminalwidget.app.ui.RiskView(vm.state.collectAsState().value, riskData(), { _, _, _ -> }) } }
        compose.onRoot().captureRoboImage("build/screens/20-risiko.png")
    }

    @Test fun history() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent { TerminalTheme { com.terminalwidget.app.ui.HistoryView(vm.state.collectAsState().value, riskData(), { _, _, _ -> }) } }
        compose.onRoot().captureRoboImage("build/screens/21-rueckblick.png")
    }

    @Test fun plans() {
        Store(ApplicationProvider.getApplicationContext<Application>()).savingsPlans = listOf(
            com.terminalwidget.core.SavingsPlan("p1", "SAP.DE", 150.0, "EUR", 1.5, 15, "2025-01-15", "", true),
            com.terminalwidget.core.SavingsPlan("p2", "MSFT", 100.0, "EUR", 0.0, 1, "2026-03-01", "", true))
        shell("22-sparplaene", "Depot", "Planung")
    }

    @Test fun calendar() {
        val t = java.time.LocalDate.now()
        Store(ApplicationProvider.getApplicationContext<Application>()).events = mapOf(
            "NVDA" to com.terminalwidget.core.TickerEvents(earningsDate = t.plusDays(3).toString()),
            "MSFT" to com.terminalwidget.core.TickerEvents(earningsDate = t.plusDays(12).toString(), exDividendDate = t.plusDays(5).toString(), dividendRate = 3.32),
            "SAP.DE" to com.terminalwidget.core.TickerEvents(earningsDate = t.plusDays(30).toString()),
        )
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent { TerminalTheme { com.terminalwidget.app.ui.CalendarView(vm.state.collectAsState().value, emptyList(), {}) } }
        compose.onRoot().captureRoboImage("build/screens/23-termine.png")
    }

    @Test fun chartCompare() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        val s = series()
        val other = s.copy(symbol = "AMD", bars = s.bars.mapIndexed { i, b -> val f = 1 + 0.002 * i; b.copy(close = b.close * f, open = b.open * f, high = b.high * f, low = b.low * f) })
        val chart = ChartState("NVDA", Timeframe.M1, s, options = ChartOptions(logScale = true), compareList = listOf("AMD"), compare = mapOf("AMD" to other))
        compose.setContent { TerminalTheme { ChartScreen(chart, vm.state.collectAsState().value, {}, {}, {}, {}, {}) } }
        compose.onRoot().captureRoboImage("build/screens/24-chart-vergleich.png")
    }

    @Test fun syncReview() {
        val store = Store(ApplicationProvider.getApplicationContext<Application>())
        val b = com.terminalwidget.core.DesktopSync.Bundle("TerminalWidget_Sicherung_BUERO-PC_20261209_071500.zip", "20261209_071500",
            listOf("NVDA", "MSFT", "SAP.DE", "ASML"), store.positions + Position("ASML", 3.0, 640.0, "EUR"), store.transactions, store.alerts,
            store.cash, emptyList(), null, mapOf("NVDA" to com.terminalwidget.core.OwnTarget(160.0, "USD")), null)
        val parts = com.terminalwidget.core.DesktopSync.parts(b, com.terminalwidget.core.DesktopSync.Current(store.watchlist, store.positions,
            store.transactions, store.alerts, store.cash, emptyList(), emptyMap(), emptyMap()))
        val r = DesktopSyncFeature.SyncReview(b, parts, com.terminalwidget.core.DesktopSync.defaultSelection(parts))
        compose.setContent { TerminalTheme { com.terminalwidget.app.ui.SyncReviewSheet(r, {}, {}) } }
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/screens/25-desktop-sync.png")
    }

    private fun card(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { TerminalTheme {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.background(com.terminalwidget.app.ui.TwColors.Bg).padding(16.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) { content() }
        } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun optionAnalysis() {
        val at = java.time.Instant.now()
        val expiry = at.epochSecond / 86_400 * 86_400 + 30 * 86_400
        val contracts = listOf("Call", "Put").flatMap { side -> listOf(120.0, 125.0, 130.0, 135.0, 140.0).map { k ->
            val p = com.terminalwidget.core.PaperEngine.modelLeg(129.54, k, 0.42, 30, side == "Put")!!.price
            com.terminalwidget.core.Contract("NVDA$side$k", side, k, expiry, p, p * 0.98, p * 1.02, at.epochSecond, 1200.0, 5400.0)
        } }
        card("26-optionen") {
            com.terminalwidget.app.ui.OptionAnalysis(com.terminalwidget.core.OptionChain(contracts, listOf(expiry, expiry + 7 * 86_400), 129.54, "USD"), null, at) {}
        }
        compose.onAllNodesWithText("Max Pain").onFirst().assertIsDisplayed()
    }

    @Test fun assetRisk() {
        val r = com.terminalwidget.core.AssetRisks.of("NVDA", dailyHist(3, 0.03), "SPY", dailyHist(4, 0.01))!!
        card("27-risiko-wert") { com.terminalwidget.app.ui.AssetRiskView(r) }
        compose.onAllNodesWithText("Beta zu SPY").onFirst().assertIsDisplayed()
    }

    @Test fun desktopOverview() {
        val store = Store(ApplicationProvider.getApplicationContext<Application>())
        val book = com.terminalwidget.core.PaperEngine.Book(10_000.0, 6_110.0, listOf(com.terminalwidget.core.PaperEngine.Position("NVDA", 30.0, 120.0)), 12.4)
        val fill = com.terminalwidget.core.DesktopFill("2026-12-18", "NVDA", "BUY", 30.0, 120.0, null)
        val view = com.terminalwidget.core.DesktopView(com.terminalwidget.core.Revision(42, "a".repeat(64)),
            listOf(com.terminalwidget.core.DesktopDepot("main", "Hauptdepot", store.positions, 5), com.terminalwidget.core.DesktopDepot("langfrist", "Langfrist", null, 0)),
            listOf(com.terminalwidget.core.DesktopSimulator("Tagesbot", "Läuft", listOf(com.terminalwidget.core.DesktopVariant("A", "Trendfolge", true, book, 1, listOf(fill)))),
                com.terminalwidget.core.DesktopSimulator("Intraday-Bot", "Aus", emptyList())))
        card("28-desktop-ueberblick") {
            com.terminalwidget.app.ui.DesktopContent(view, System.currentTimeMillis(), "EUR", store.fx, store.quotes)
        }
        compose.onAllNodesWithText("Depot nicht lesbar").onFirst().assertIsDisplayed()
    }

    @Test fun diagnostics() {
        val rows = com.terminalwidget.core.Diagnostics.check(com.terminalwidget.core.HealthInput(60_000, 1, 8, true, listOf("yahoo"), false, 2, true,
            true, true, false, 600_000, 1, 0, true, 7_200_000, false, true, true, true, 1, true, false))
        card("29-diagnose") { com.terminalwidget.app.ui.DiagnosticsList(rows, {}, {}) }
        compose.onAllNodesWithText("1 Punkt prüfen").onFirst().assertIsDisplayed()
    }

    private fun secondDepot() {
        val store = Store(ApplicationProvider.getApplicationContext<Application>())
        store.depots = listOf(com.terminalwidget.app.data.DepotRef("d1", "Zweitbroker"))
        store.of("d1").positions = listOf(Position("AAPL", 10.0, 210.0, "USD"), Position("AMZN", 5.0, 180.0, "USD"))
    }

    @Test fun switchDepot() {
        secondDepot()
        shell("30-depot-zweitbroker", "Depot", "Zweitbroker")
        compose.onAllNodesWithText("Hauptdepot").onFirst().assertIsDisplayed()
        org.junit.Assert.assertEquals("d1", Store(ApplicationProvider.getApplicationContext<Application>()).activeDepot)
    }

    @Test fun manageDepots() {
        secondDepot()
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        compose.setContent { TerminalTheme { App(vm, MutableStateFlow("depot:d1")) } }
        compose.waitForIdle()
        compose.onAllNodesWithText("Verwalten").onFirst().performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Neues Depot").onFirst().assertExists()
        compose.onAllNodesWithText("Nur auf diesem Handy.").onFirst().assertExists()
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    @Test fun bookingShortcut() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        val open = MutableStateFlow<String?>("booking")
        compose.setContent { TerminalTheme { App(vm, open) } }
        compose.waitForIdle()
        org.junit.Assert.assertNull(open.value)
        compose.onAllNodesWithText("Position im Depot anpassen").onFirst().assertExists()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/screens/31-buchung.png")
    }

    // ---- 1.8 ----
    private fun look(theme: Int, auto: Boolean = false) =
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("tw_ui", 0).edit().putInt("theme", theme).putBoolean("theme_auto", auto).commit()
            .also { com.terminalwidget.app.ui.Display.load(ApplicationProvider.getApplicationContext()) }

    /** The scheme lives in a singleton: put it back for the other tests. */
    @org.junit.After fun dark() { look(0) }

    @Test fun lightDashboard() { look(3); shell("32-hell-uebersicht") }
    @Test fun lightDepot() { look(3); shell("33-hell-depot", "Depot") }
    @Test fun lightChart() { look(3); chart("34-hell-chart", ChartOptions(type = ChartType.CANDLE, showBollinger = true)) }
    @Test fun lightTiles() {
        look(3)
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("tw_ui", 0).edit().putBoolean("wl_tiles", true).commit()
        shell("34b-hell-heatmap", "Listen")
    }
    @Test fun lightSettings() { look(3); shell("35-hell-einstellungen", "Einstellungen") }

    @Test @Config(qualifiers = "w411dp-h891dp-notnight-xhdpi")
    fun followsAndroid() {
        look(1, auto = true)
        org.junit.Assert.assertTrue(com.terminalwidget.app.ui.Display.light)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    fun followsAndroidAtNight() {
        look(1, auto = true)
        org.junit.Assert.assertEquals(1, com.terminalwidget.app.ui.Display.shade)
    }

    @Test fun searchFindsAndOpens() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        val open = MutableStateFlow<String?>(null)
        compose.setContent { TerminalTheme { App(vm, open) } }
        compose.onAllNodesWithContentDescription("Suchen").onFirst().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("search").performTextInput("sap")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("SAP SE").fetchSemanticsNodes().isNotEmpty() }
        compose.onRoot().captureRoboImage("build/screens/36-suche.png")
        compose.onNodeWithTag("search").performTextClearance()
        compose.onNodeWithTag("search").performTextInput("ruhezeit")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Ruhezeit für Alarme").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Ruhezeit für Alarme").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Was gemeldet wird").onFirst().assertExists()
    }

    @Test fun notificationCheck() {
        val kinds = com.terminalwidget.core.NoteKind.entries
        val rows = com.terminalwidget.core.NoteCheck.rows(com.terminalwidget.core.NoteInput(true, kinds.associateWith { com.terminalwidget.core.ChannelState.ON },
            setOf(com.terminalwidget.core.NoteKind.BACKUP), false, true, false, true, false))
        val at = 1_766_400_000_000L
        val log = listOf(com.terminalwidget.core.NoteEntry(at, "alerts", "NVDA <= 125", com.terminalwidget.core.NoteResult.SHOWN),
            com.terminalwidget.core.NoteEntry(at - 3_600_000, "backup", "Sicherung angehalten", com.terminalwidget.core.NoteResult.OFF))
        card("37-benachrichtigungen") {
            com.terminalwidget.app.ui.NoteCheckView(rows, log, false, {}, {}, {})
            com.terminalwidget.app.ui.NoteKindsGroup()
        }
        compose.onAllNodesWithText("Benachrichtigungen kommen durch").onFirst().assertExists()
    }

    /** A sent notification has to be in the log with the result Android gave, one of a switched-off kind as well. */
    @Test fun notificationLog() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = Store(app)
        store.notesOff = setOf(com.terminalwidget.core.NoteKind.BACKUP)
        com.terminalwidget.app.data.Notifier.info(app, com.terminalwidget.core.NoteKind.BACKUP, "Aus", "x")
        org.junit.Assert.assertEquals(com.terminalwidget.core.NoteResult.OFF, store.noteLog.first().result)
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        com.terminalwidget.app.data.Notifier.info(app, com.terminalwidget.core.NoteKind.IBKR, "An", "x")
        val end = System.currentTimeMillis() + 5_000
        while (store.noteLog.first().title != "An" && System.currentTimeMillis() < end) Thread.sleep(50)
        org.junit.Assert.assertEquals("An" to com.terminalwidget.core.NoteResult.SHOWN, store.noteLog.first().let { it.title to it.result })
    }

    @Test fun syncHistory() {
        val at = 1_766_400_000_000L
        val log = listOf(
            com.terminalwidget.core.SyncEntry(at, "Pixel", true, true, 42, times = 9),
            com.terminalwidget.core.SyncEntry(at - 7_200_000, "Pixel", false, true, 42, up = listOf("ALERTS"), down = listOf("ACCOUNT")),
            com.terminalwidget.core.SyncEntry(at - 9_200_000, "Pixel", true, false, 41, text = "Cloud nicht erreichbar."))
        card("38-sync-verlauf") { com.terminalwidget.app.ui.SyncHistoryView(log, "Pixel") {} }
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    @Test fun backupSheet() {
        compose.setContent { TerminalTheme { com.terminalwidget.app.ui.BackupSheet({}) { _, _ -> } } }
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/screens/39-sicherung.png")
    }
}
