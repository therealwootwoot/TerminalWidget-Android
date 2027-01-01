package com.terminalwidget.app

import com.terminalwidget.core.tr
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.*
import com.terminalwidget.app.ui.Display
import com.terminalwidget.app.ui.Module
import com.terminalwidget.app.ui.backdrop
import com.terminalwidget.app.ui.hasBackdrop
import com.terminalwidget.app.ui.TwIcons
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.terminalwidget.app.data.Notifier
import com.terminalwidget.app.ui.AlertEditDialog
import com.terminalwidget.app.ui.AlertsScreen
import com.terminalwidget.app.ui.AnalysisView
import com.terminalwidget.app.ui.AddSymbolDialog
import com.terminalwidget.app.ui.BookingsList
import com.terminalwidget.app.ui.BottomBar
import com.terminalwidget.app.ui.CashView
import com.terminalwidget.app.ui.ChartScreen
import com.terminalwidget.app.ui.Chip
import com.terminalwidget.app.ui.CsvReviewDialog
import com.terminalwidget.app.ui.DepotScreen
import com.terminalwidget.app.ui.IbkrDialog
import com.terminalwidget.app.ui.IbkrSection
import com.terminalwidget.app.ui.AutoBackupGroup
import com.terminalwidget.app.ui.PositionDialog
import com.terminalwidget.app.ui.Refreshable
import com.terminalwidget.app.ui.SettingsPage
import com.terminalwidget.app.ui.SettingsScreen
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.app.ui.TopBar
import com.terminalwidget.app.ui.TransactionDialog
import com.terminalwidget.app.ui.TwColors
import com.terminalwidget.app.ui.WatchlistScreen
import com.terminalwidget.app.ui.TwSheet
import com.terminalwidget.app.ui.YearsView
import com.terminalwidget.app.widget.RefreshWorker
import com.terminalwidget.core.Alert
import com.terminalwidget.core.BackupFile
import com.terminalwidget.core.Position
import com.terminalwidget.core.Transaction
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : androidx.fragment.app.FragmentActivity() {
    private val vm: AppViewModel by viewModels()
    /** Target of a notification, widget or shortcut, held back while the app is locked. */
    private val requested = MutableStateFlow<String?>(null)
    private val openTab = MutableStateFlow<String?>(null)
    /** App lock: true while the lock screen is shown. */
    private val locked = MutableStateFlow(false)
    private var backgroundAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        com.terminalwidget.app.data.Measure.created()
        installSplashScreen().setOnExitAnimationListener { sp ->
            val v = sp.iconView
            v.animate().scaleX(1.25f).scaleY(1.25f).alpha(0f).setDuration(160).start()
            sp.view.animate().alpha(0f).setDuration(180).withEndAction { sp.remove() }.start()
        }
        Display.load(this)
        systemBars()
        super.onCreate(savedInstanceState)
        RefreshWorker.schedule(this)
        com.terminalwidget.app.data.ReportWorker.schedule(this)
        com.terminalwidget.app.ui.Privacy.load(this)
        Notifier.ensureChannel(this)
        if (Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // a restored activity or one from the recent apps carries its old intent: don't open the target a second time
        if (savedInstanceState == null && (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) follow(intent)
        // the view model survives rotation but not a restart of the process, so a restored app locks again
        locked.value = vm.settings.appLock.value && !vm.settings.unlocked
        setContent {
            LaunchedEffect(Display.shade) { systemBars() }
            LaunchedEffect(Unit) {
                repeat(2) { androidx.compose.runtime.withFrameNanos { } } // the second frame begins once the first one is drawn
                com.terminalwidget.app.data.Measure.firstFrame(applicationContext)
                reportFullyDrawn()
            }
            TerminalTheme {
                val isLocked by locked.collectAsState()
                val target by requested.collectAsState()
                // sheets lie above the lock screen: a shortcut or notification only opens its target once unlocked
                LaunchedEffect(target, isLocked) {
                    if (target != null && !isLocked) { openTab.value = target; requested.value = null }
                }
                Box(Modifier.fillMaxSize()) {
                    App(vm, openTab)
                    val full by vm.charts.chartFull.collectAsState()
                    val chartState by vm.charts.chart.collectAsState()
                    val appState by vm.state.collectAsState()
                    if (full && chartState.symbol.isNotEmpty()) {
                        com.terminalwidget.app.ui.FullscreenChart(chartState, appState,
                            onTimeframe = { vm.charts.openChart(chartState.symbol, it) }, onOptions = vm.charts::setChartOptions, onClose = { vm.charts.setChartFull(false) })
                    }
                    androidx.compose.animation.AnimatedVisibility(isLocked, enter = fadeIn(), exit = fadeOut()) {
                        com.terminalwidget.app.ui.LockScreen(onUnlock = ::unlock)
                    }
                }
                LaunchedEffect(isLocked) { if (isLocked) unlock() }
            }
        }
    }

    /** Status and navigation bar follow the colour scheme: dark icons on the light one. */
    private fun systemBars() {
        fun style(color: Int) = if (Display.light) SystemBarStyle.light(color, android.graphics.Color.BLACK) else SystemBarStyle.dark(color)
        enableEdgeToEdge(statusBarStyle = style(if (hasBackdrop) android.graphics.Color.TRANSPARENT else TwColors.Glow.toArgb()), navigationBarStyle = style(TwColors.Header.toArgb()))
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(TwColors.Bg.toArgb()))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    private fun follow(intent: Intent?) {
        val tab = intent?.getStringExtra(EXTRA_TAB) ?: return
        requested.value = tab
        // Android closes a notification on a tap, but not on one of its buttons
        if (intent.hasExtra(EXTRA_NOTE)) androidx.core.app.NotificationManagerCompat.from(this).cancel(intent.getIntExtra(EXTRA_NOTE, 0))
    }

    companion object {
        /**
         * Where to go: watchlist, market, events, alerts, depot, booking (new booking), backup, ibkr, or with a value
         * "chart:SYMBOL", "depot:ID" and "bookings:ID" (an empty ID is the main depot). Used by widgets, notifications
         * and res/xml/shortcuts.xml. The search also uses home, economy, "section:NAME" (part of the depot tab), "lab:NAME",
         * "settings:PAGE" (a name of SettingsPage), "list:ID", "alert:ID" and "booking:ID"; sync and notes are pages of the settings.
         */
        const val EXTRA_TAB = "tab"
        /** id of the notification whose button was pressed */
        const val EXTRA_NOTE = "note"
    }

    private var prompting = false

    /** Fingerprint, face or the screen lock; the system dialog handles everything else. */
    private fun unlock() {
        if (prompting || !locked.value) return
        val auth = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (androidx.biometric.BiometricManager.from(this).canAuthenticate(auth) != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
            vm.settings.unlocked = true; locked.value = false // lock removed on the phone: don't lock the person out
            return
        }
        prompting = true
        val prompt = androidx.biometric.BiometricPrompt(this, androidx.core.content.ContextCompat.getMainExecutor(this),
            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                    prompting = false; vm.settings.unlocked = true; locked.value = false
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { prompting = false }
            })
        prompt.authenticate(
            androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                .setTitle(tr("TerminalWidget entsperren"))
                .setAllowedAuthenticators(auth)
                .build(),
        )
    }

    override fun onStart() {
        super.onStart()
        // lock again after more than 30 s in the background
        if (vm.settings.appLock.value && backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > 30_000) { vm.settings.unlocked = false; locked.value = true }
        if (backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > 30 * 60_000) com.terminalwidget.app.ui.Greeting.again()
        vm.startAutoRefresh()
        com.terminalwidget.app.data.CloudManager.startup(applicationContext)
    }

    override fun onStop() {
        backgroundAt = System.currentTimeMillis()
        vm.stopAutoRefresh()
        com.terminalwidget.app.data.Store(this).database?.flush()
        super.onStop()
    }
}

private val NavItems = listOf(
    tr("Start") to TwIcons.Widget,
    tr("Listen") to TwIcons.Watchlist,
    tr("Depot") to com.terminalwidget.app.ui.TwIcons.Depot,
    tr("Markt") to com.terminalwidget.app.ui.TwIcons.Globe,
    tr("Alarme") to com.terminalwidget.app.ui.TwIcons.Bell,
)

internal enum class Tab(val title: String) { Dashboard(tr("Übersicht")), Watchlist("Watchlist"), Depot(tr("Depot")), Market(tr("Märkte")), Alerts(tr("Alarme")), Settings(tr("Einstellungen")) }

/** The four parts of the depot tab. */
private enum class DepotGroup(val title: String) { Positions(tr("Positionen")), Bookings(tr("Buchungen")), Review(tr("Auswertung")), Planning(tr("Planung")) }

/** Pages of the depot tab, in the order of their [group]. The names are targets of the search and of widgets. */
private enum class DepotSection(val title: String, val group: DepotGroup) {
    Positions(tr("Positionen"), DepotGroup.Positions),
    Bookings(tr("Buchungen"), DepotGroup.Bookings), Cash("Cash", DepotGroup.Bookings),
    Analysis(tr("Entwicklung"), DepotGroup.Review), Risk(tr("Risiko"), DepotGroup.Review), History(tr("Rückblick"), DepotGroup.Review),
    Dividends(tr("Dividenden"), DepotGroup.Review), Years(tr("Jahre & Steuer"), DepotGroup.Review),
    Plans(tr("Sparpläne"), DepotGroup.Planning), Rebalance("Rebalancing", DepotGroup.Planning), Lab(tr("Labor"), DepotGroup.Planning),
}

/** Booking editor target. */
private data class TxTarget(val tx: Transaction?, val presetTicker: String?)

/** Alert editor target. */
private data class AlertTarget(val alert: Alert?, val presetTicker: String?)

/** Position editor target: null = closed. */
private data class EditTarget(val position: Position?, val presetTicker: String?)

/** What the main area shows: a tab or the chart of one symbol. */
private sealed interface Screen {
    data class TabScreen(val tab: Tab) : Screen
    data class Detail(val symbol: String) : Screen
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun App(vm: AppViewModel, openTab: MutableStateFlow<String?>) {
    val state by vm.state.collectAsState()
    val chart by vm.charts.chart.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.Dashboard) }
    var page by rememberSaveable { mutableStateOf(0) }
    var settingsPage by rememberSaveable { mutableStateOf(SettingsPage.HUB) }
    var beforeSettings by rememberSaveable { mutableStateOf(Tab.Dashboard) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var alertEdit by remember { mutableStateOf<AlertTarget?>(null) }
    var depotSection by rememberSaveable { mutableStateOf(DepotSection.Positions) }
    var labPage by rememberSaveable { mutableStateOf(com.terminalwidget.app.ui.LabPage.Check) }
    var txEdit by remember { mutableStateOf<TxTarget?>(null) }
    var metaEdit by remember { mutableStateOf<String?>(null) }
    val csvReview by vm.imports.csv.collectAsState()
    val ibkr by vm.broker.ibkr.collectAsState()
    val requestedTab by openTab.collectAsState()
    LaunchedEffect(requestedTab) {
        if (requestedTab == "watchlist") { tab = Tab.Watchlist; detail = null }
        if (requestedTab == "market") { tab = Tab.Market; page = 0; detail = null }
        if (requestedTab == "newAlert") { tab = Tab.Alerts; detail = null; alertEdit = AlertTarget(null, null) }
        if (requestedTab == "alerts") { tab = Tab.Alerts; detail = null }
        if (requestedTab == "events") { tab = Tab.Market; page = 1; detail = null }
        if (requestedTab == "backup") { tab = Tab.Settings; settingsPage = SettingsPage.IMPORT; detail = null }
        if (requestedTab == "depot") { tab = Tab.Depot; depotSection = DepotSection.Positions; detail = null }
        if (requestedTab == "booking") { tab = Tab.Depot; depotSection = DepotSection.Bookings; detail = null; txEdit = TxTarget(null, null) }
        requestedTab?.takeIf { it.startsWith("depot:") || it.startsWith("bookings:") }?.let {
            vm.switchDepot(it.substringAfter(':'))
            tab = Tab.Depot; detail = null
            depotSection = if (it.startsWith("bookings:")) DepotSection.Bookings else DepotSection.Positions
        }
        requestedTab?.takeIf { it.startsWith("chart:") }?.removePrefix("chart:")?.takeIf { it.isNotBlank() }?.let { detail = it }
        if (requestedTab == com.terminalwidget.app.data.IbkrSync.TAB) { tab = Tab.Settings; settingsPage = SettingsPage.IBKR; detail = null; vm.broker.ibkrOpenPending() }
        if (requestedTab == "mainRisk") {
            vm.switchDepot(com.terminalwidget.app.data.Store.HOME)
            tab = Tab.Depot
            depotSection = DepotSection.Risk
            detail = null
        }
        if (requestedTab == "home") { tab = Tab.Dashboard; detail = null }
        if (requestedTab == "economy") { tab = Tab.Market; page = 2; detail = null }
        val settingsTarget = when (requestedTab) { "sync" -> SettingsPage.SYNC; "notes" -> SettingsPage.NOTES; else -> requestedTab?.takeIf { it.startsWith("settings:") }?.substringAfter(':')?.let { com.terminalwidget.app.ui.settingsPage(it) } }
        settingsTarget?.let { if (tab != Tab.Settings) beforeSettings = tab; tab = Tab.Settings; settingsPage = it; detail = null }
        requestedTab?.takeIf { ':' in it }?.let { target ->
            val id = target.substringAfter(':')
            when (target.substringBefore(':')) {
                "lab" -> com.terminalwidget.app.ui.LabPage.entries.firstOrNull { it.name == id }?.let { tab = Tab.Depot; depotSection = DepotSection.Lab; labPage = it; detail = null }
                "section" -> DepotSection.entries.firstOrNull { it.name == id }?.let { tab = Tab.Depot; depotSection = it; detail = null }
                "list" -> { vm.switchList(id); tab = Tab.Watchlist; detail = null }
                "alert" -> { tab = Tab.Alerts; detail = null; state.alerts.firstOrNull { it.id == id }?.let { alertEdit = AlertTarget(it, null) } }
                "booking" -> { tab = Tab.Depot; depotSection = DepotSection.Bookings; detail = null; state.transactions.firstOrNull { it.id == id }?.let { txEdit = TxTarget(it, null) } }
            }
        }
        if (requestedTab != null) searching = false
        vm.broker.ibkrConnRefresh()
        vm.settings.backupConnRefresh()
        openTab.value = null
    }
    val snack = remember { SnackbarHostState() }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.imports.importDesktopFile(uri)
    }
    val backupDir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.settings.autoBackupFolder(uri)
    }
    val syncDir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.desktopSync.syncFolder(uri)
    }
    LaunchedEffect(Unit) { vm.desktopSync.syncOnStart() }
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupFile.Form.JSON.mime), vm.backups::exportBackup)
    val exportZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupFile.Form.ZIP.mime), vm.backups::exportBackup)

    LaunchedEffect(state.message) {
        state.message?.let { snack.showSnackbar(it); vm.clearMessage() }
    }
    val undo by vm.undo.collectAsState()
    LaunchedEffect(undo) {
        val u = undo ?: return@LaunchedEffect
        val r = snack.showSnackbar(u.text, actionLabel = tr("Rückgängig"), duration = androidx.compose.material3.SnackbarDuration.Short)
        if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) u.undo()
        vm.clearUndo()
    }
    if (!state.onboarded) {
        com.terminalwidget.app.ui.Onboarding(
            onSample = { vm.finishOnboarding(true) },
            onImport = { vm.finishOnboarding(false); importer.launch(arrayOf("application/json", "text/*", "*/*")) },
            onEmpty = { vm.finishOnboarding(false) },
        )
        return
    }
    LaunchedEffect(detail) { detail?.let { vm.charts.openChart(it) } }
    // an open chart reloads itself: every minute intraday, every 5 minutes otherwise
    androidx.lifecycle.compose.LifecycleStartEffect(detail) {
        if (detail != null) vm.charts.startChartLive()
        onStopOrDispose { vm.charts.stopChartLive() }
    }
    BackHandler(enabled = detail != null && !searching) { detail = null }
    BackHandler(enabled = searching) { searching = false }
    val leaveSettings = { if (settingsPage != SettingsPage.HUB) settingsPage = SettingsPage.HUB else tab = beforeSettings }
    BackHandler(enabled = !searching && detail == null && tab != Tab.Dashboard) { if (tab == Tab.Settings) leaveSettings() else tab = Tab.Dashboard }

    val screen: Screen = detail?.let { Screen.Detail(it) } ?: Screen.TabScreen(tab)
    // re-read every 30 s so "vor 7 Min" keeps running while nothing new arrives
    val nowTick by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); kotlinx.coroutines.delay(30_000) } }
    val updated = com.terminalwidget.core.Freshness.label(state.lastUpdate, nowTick) { t ->
        java.text.SimpleDateFormat(com.terminalwidget.core.I18n.pattern("HH:mm"), com.terminalwidget.core.I18n.locale).format(java.util.Date(t))
    }

    // the search takes the place of the app; the holder keeps scroll positions for the way back
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    androidx.compose.animation.Crossfade(searching, animationSpec = tween(200), label = "search") { finding ->
    if (finding) com.terminalwidget.app.ui.SearchScreen(state, onClose = { searching = false }, onOpen = { openTab.value = it }, onOnline = { searching = false; adding = true })
    else holder.SaveableStateProvider("app") { BoxWithConstraints(Modifier.fillMaxSize().backdrop().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        val order = Display.style.navigation
        val nav = remember(order) { order.map { NavItems[it.ordinal] } }
        val rail = (maxWidth >= 680.dp || (maxHeight < 480.dp && maxWidth >= 560.dp)) && detail == null
        Row(Modifier.fillMaxSize()) {
            if (rail) com.terminalwidget.app.ui.SideBar(order.indexOf(tab), nav) { tab = order[it] }
            Scaffold(
                modifier = Modifier.weight(1f).navigationBarsPadding(),
                containerColor = com.terminalwidget.app.ui.pageColor, contentColor = TwColors.Text,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = {
                    SnackbarHost(snack) { d ->
                        Snackbar(d, containerColor = TwColors.Elevated, contentColor = TwColors.Text, actionColor = TwColors.Accent, shape = RoundedCornerShape(14.dp))
                    }
                },
                topBar = { Column {
                    val d = detail
                    TopBar(
                        title = d?.let { state.quotes[it]?.name ?: com.terminalwidget.app.ui.Markets.names[it] ?: it } ?: if (tab == Tab.Dashboard) com.terminalwidget.app.ui.greeting() else if (tab == Tab.Settings) settingsPage.title else tab.title,
                        subtitle = if (d != null) listOfNotNull(d, state.quotes[d]?.exchange?.takeIf { it.isNotBlank() }).joinToString("  ·  ") else if (tab == Tab.Settings) "" else updated,
                        brand = false,
                        onBack = if (d != null) ({ detail = null }) else if (tab == Tab.Settings) leaveSettings else null,
                        onSettings = if (d == null && tab != Tab.Settings) ({
                            beforeSettings = tab
                            settingsPage = SettingsPage.HUB
                            tab = Tab.Settings
                        }) else null,
                        onSearch = { searching = true },
                        refreshing = state.refreshing || (d != null && chart.loading),
                        onRefresh = { vm.refresh(); detail?.let { vm.charts.openChart(it) }; if (tab == Tab.Market) vm.markets.loadMarket(true); if (tab == Tab.Dashboard && !Display.style.glance && Display.style.modules.any { it == Module.MARKET || it == Module.REGIME }) vm.markets.loadMarket(true, overview = true, sectors = Module.REGIME in Display.style.modules) },
                    )
                    AnimatedVisibility(state.offline, enter = fadeIn() + androidx.compose.animation.expandVertically(), exit = fadeOut() + androidx.compose.animation.shrinkVertically()) {
                        com.terminalwidget.app.ui.OfflineBanner(updated) { vm.refresh() }
                    }
                } },
                bottomBar = {
                    AnimatedVisibility(detail == null && !rail, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                        BottomBar(order.indexOf(tab), nav) { tab = order[it] }
                    }
                },
            ) { pad ->
                AnimatedContent(
                    targetState = screen,
                    transitionSpec = {
                        val toDetail = targetState is Screen.Detail && initialState !is Screen.Detail
                        val fromDetail = initialState is Screen.Detail && targetState !is Screen.Detail
                        when {
                            toDetail -> (slideInHorizontally(tween(320)) { it / 3 } + fadeIn(tween(320))) togetherWith fadeOut(tween(160))
                            fromDetail -> fadeIn(tween(220)) togetherWith (slideOutHorizontally(tween(260)) { it / 3 } + fadeOut(tween(200)))
                            else -> com.terminalwidget.app.ui.glide(((targetState as? Screen.TabScreen)?.tab?.ordinal ?: 0) >= ((initialState as? Screen.TabScreen)?.tab?.ordinal ?: 0))
                        }
                    },
                    contentKey = { if (it is Screen.Detail) "detail" else it.toString() },
                    modifier = Modifier.padding(pad).fillMaxSize().wrapContentWidth().widthIn(max = if (tab == Tab.Dashboard || detail != null) 1320.dp else 900.dp).fillMaxWidth(),
                    label = "screen",
                ) { sc ->
                    val refresh: () -> Unit = { vm.refresh() }
                    when (sc) {
                        is Screen.Detail -> ChartScreen(
                            chart = chart, app = state,
                            onTimeframe = { vm.charts.openChart(sc.symbol, it) },
                            onOptions = vm.charts::setChartOptions,
                            onAddToWatchlist = { vm.addSymbol(sc.symbol) },
                            onEditPosition = { editing = EditTarget(state.positions.firstOrNull { it.ticker == sc.symbol }, sc.symbol) },
                            onAlert = { alertEdit = AlertTarget(null, sc.symbol) },
                            onFullscreen = { vm.charts.setChartFull(true) },
                            onMeta = { metaEdit = sc.symbol },
                            onCompare = vm.charts::toggleCompare,
                            lines = remember(vm) { com.terminalwidget.app.ui.ChartLineActions(vm::addLine, vm::removeDrawing, vm::alertFromLine, vm::addDrawing) },
                            onAlertAt = { condition, price, currency -> vm.saveAlert(Alert(java.util.UUID.randomUUID().toString(), sc.symbol, condition, price, currency)); vm.say(tr("Alarm gesetzt")) },
                        )
                        is Screen.TabScreen -> when (sc.tab) {
                            Tab.Dashboard -> com.terminalwidget.app.ui.Dashboard(state, vm, { detail = it }, quick = { openTab.value = it }) { target, secondary ->
                                if (target == Tab.Market) page = if (secondary) 1 else 0
                                if (target == Tab.Settings) { beforeSettings = tab; settingsPage = SettingsPage.SYNC }
                                if (target == Tab.Depot) depotSection = DepotSection.Positions
                                tab = target
                            }
                            Tab.Watchlist -> Refreshable(state.refreshing, refresh) {
                                WatchlistScreen(state, onOpen = { detail = it }, onMove = vm::moveSymbol, onRemove = vm::removeSymbol, onAdd = { adding = true }, onDepot = { tab = Tab.Depot },
                                    lists = remember(vm) { com.terminalwidget.app.ui.ListActions(vm::switchList, vm::createList, vm::renameList, vm::deleteList, vm::moveList, vm::setWidgetList, vm::copyToList) },
                                    onReorder = vm::reorderWatchlist,
                                    onAlert = { alertEdit = AlertTarget(null, it) },
                                    onPosition = { sym -> editing = EditTarget(state.positions.firstOrNull { it.ticker == sym }, sym) },
                                    onMeta = { metaEdit = it })
                            }
                            Tab.Market -> Column(Modifier.fillMaxSize()) {
                                com.terminalwidget.app.ui.TabStrip(listOf(tr("Märkte"), tr("Termine"), tr("US-Konjunktur")), page, { page = it })
                                Spacer(Modifier.height(10.dp))
                                if (page == 0) {
                                    val mk by vm.markets.market.collectAsState()
                                    LaunchedEffect(Unit) { vm.markets.loadMarket() }
                                    Refreshable(mk.loading, { vm.markets.loadMarket(true) }) {
                                        com.terminalwidget.app.ui.MarketScreen(mk.quotes, mk.loading, mk.loadedAt, onOpen = { detail = it })
                                    }
                                } else if (page == 2) {
                                    com.terminalwidget.app.ui.Economics()
                                } else {
                                    val dv by vm.research.dividends.collectAsState()
                                    LaunchedEffect(state.activeDepot, state.positions.size) { vm.research.loadDividends() }
                                    val est = remember(dv.center) { dv.center?.upcoming?.map { it.ticker to it.exDate }.orEmpty() }
                                    Refreshable(state.refreshing, { vm.refreshEvents() }) {
                                        com.terminalwidget.app.ui.CalendarView(state, est, onOpen = { detail = it })
                                    }
                                }
                            }
                            Tab.Alerts -> AlertsScreen(state, vm, onEdit = { alertEdit = AlertTarget(it, null) }, onAdd = { alertEdit = AlertTarget(null, null) })
                            Tab.Depot -> Column(Modifier.fillMaxSize()) {
                                com.terminalwidget.app.ui.DepotBar(state, vm)
                                com.terminalwidget.app.ui.Segmented(DepotGroup.entries.map { it.title }, depotSection.group.ordinal,
                                    { i -> depotSection = DepotSection.entries.first { it.group.ordinal == i } }, Modifier.padding(horizontal = 16.dp))
                                val pages = DepotSection.entries.filter { it.group == depotSection.group }
                                if (pages.size > 1) androidx.compose.runtime.key(depotSection.group) {
                                    com.terminalwidget.app.ui.TabStrip(pages.map { it.title }, pages.indexOf(depotSection), { depotSection = pages[it] })
                                }
                                Spacer(Modifier.height(10.dp))
                                AnimatedContent(depotSection, transitionSpec = { com.terminalwidget.app.ui.glide(targetState.ordinal > initialState.ordinal) }, label = "depot") { sec ->
                                    when (sec) {
                                        DepotSection.Positions -> Refreshable(state.refreshing, refresh) {
                                            DepotScreen(state, onOpen = { detail = it }, onEdit = { editing = EditTarget(it, null) }, onAdd = { editing = EditTarget(null, null) },
                                                onImport = { importer.launch(arrayOf("application/json", "text/*", "*/*")) })
                                        }
                                        DepotSection.Bookings -> BookingsList(state, onAdd = { txEdit = TxTarget(null, null) }, onEdit = { txEdit = TxTarget(it, null) }, onRebuild = vm::rebuildPositionsFromBookings,
                                            onImport = { importer.launch(arrayOf("text/*", "application/json", "*/*")) })
                                        DepotSection.Years -> {
                                            val an by vm.research.analysis.collectAsState()
                                            LaunchedEffect(state.transactions, state.positions, state.base) { if (state.transactions.isNotEmpty()) vm.research.loadAnalysis() }
                                            YearsView(state, fxh = an.fx)
                                        }
                                        DepotSection.Plans -> com.terminalwidget.app.ui.SavingsPlansView(state, onSave = vm::savePlan, onDelete = vm::deletePlan,
                                            onRun = vm::runPlans, onOpen = { detail = it })
                                        DepotSection.Rebalance -> com.terminalwidget.app.ui.RebalanceView(state, onTarget = vm::setRebalanceTarget)
                                        DepotSection.Dividends -> {
                                            val dv by vm.research.dividends.collectAsState()
                                            LaunchedEffect(state.activeDepot, state.positions.size) { vm.research.loadDividends() }
                                            Refreshable(dv.loading, { vm.research.loadDividends(true) }) {
                                                com.terminalwidget.app.ui.DividendsView(state, dv, onOpen = { detail = it })
                                            }
                                        }
                                        DepotSection.Cash -> CashView(
                                            state, onSwitch = vm::cashSwitch, onCurrency = vm::cashSetCurrency, onFromTrades = vm::cashSetFromTrades,
                                            onAdd = vm::cashAdd, onSetBalance = vm::cashSetBalance, onDelete = vm::cashDelete,
                                        )
                                        DepotSection.Lab -> com.terminalwidget.app.ui.LabView(state, vm, labPage) { labPage = it }
                                        DepotSection.Analysis -> {
                                            val an by vm.research.analysis.collectAsState()
                                            AnalysisView(state, an, onLoad = { b, f -> vm.research.loadAnalysis(b, f) })
                                        }
                                        DepotSection.Risk, DepotSection.History -> {
                                            val rk by vm.research.risk.collectAsState()
                                            if (sec == DepotSection.Risk) com.terminalwidget.app.ui.RiskView(state, rk, onLoad = { y, b, f -> vm.research.loadRisk(y, b, f) })
                                            else com.terminalwidget.app.ui.HistoryView(state, rk, onLoad = { y, b, f -> vm.research.loadRisk(y, b, f) })
                                        }
                                    }
                                }
                            }
                            Tab.Settings -> SettingsScreen(state, page = settingsPage, onPage = { settingsPage = it }, onBase = vm::setBase, onImport = { importer.launch(arrayOf("application/json", "text/*", "*/*")) },
                                onWidgetList = vm::setWidgetList,
                                ibkrOn = vm.broker.ibkrConn.collectAsState().value.connected, lastBackup = vm.settings.backupConn.collectAsState().value.last,
                                onExport = { saving = true },
                                ibkr = {
                                    val conn by vm.broker.ibkrConn.collectAsState()
                                    IbkrSection(ibkr, conn, onFetch = vm.broker::ibkrFetch,
                                        onFile = { importer.launch(arrayOf("text/xml", "application/xml", "*/*")) },
                                        depots = if (state.depots.isEmpty()) emptyList() else listOf(com.terminalwidget.app.data.Store.HOME to state.homeName) + state.depots.map { it.id to it.name },
                                        onDepot = vm::setIbkrDepot, onAuto = vm.broker::ibkrSetAuto, onDisconnect = vm.broker::ibkrDisconnect, onPending = vm.broker::ibkrOpenPending)
                                },
                                report = {
                                    val r by vm.settings.report.collectAsState()
                                    com.terminalwidget.app.ui.QuietHoursGroup(vm.settings.quiet.collectAsState().value, vm.settings::setQuiet)
                                    com.terminalwidget.app.ui.ReportGroup(r.first, r.second, onChange = vm.settings::setReport, onTest = vm.settings::testReport, exDays = vm.settings.exDays.collectAsState().value, onExDays = vm.settings::setExDays)
                                },
                                appLock = vm.settings.appLock.collectAsState().value,
                                onAppLock = vm.settings::setAppLock,
                                backup = {
                                    val b by vm.settings.backupConn.collectAsState()
                                    AutoBackupGroup(b, onPick = { backupDir.launch(null) }, onNow = vm.settings::autoBackupNow, onOff = vm.settings::autoBackupOff,
                                        passSet = vm.settings.backupPassSet.collectAsState().value, onPass = vm.settings::setBackupPass)
                                },
                                sync = {
                                    com.terminalwidget.app.ui.CloudSettings(vm)
                                    com.terminalwidget.app.ui.DesktopOverview(state)
                                    val sc by vm.desktopSync.syncConn.collectAsState()
                                    com.terminalwidget.app.ui.DesktopSyncGroup(sc, onPick = { syncDir.launch(null) }, onNow = { vm.desktopSync.syncCheck(true) },
                                        onOff = vm.desktopSync::syncOff, onAuto = vm.desktopSync::syncSetAuto, onExport = vm.desktopSync::syncExport)
                                })
                        }
                    }
                }
            }
        }
    } }
    }

    if (saving) com.terminalwidget.app.ui.BackupSheet(onDismiss = { saving = false }) { form, pass ->
        saving = false
        (if (form == BackupFile.Form.ZIP) exportZip else exportJson).launch(vm.backups.planExport(form, pass))
    }
    vm.imports.lockedBackup.collectAsState().value?.let { l ->
        com.terminalwidget.app.ui.UnlockBackupSheet(l.wrong, l.busy, onDismiss = { vm.imports.unlockBackup(null) }, onOpen = vm.imports::unlockBackup)
    }
    if (adding) {
        AddSymbolDialog(vm, onDismiss = { adding = false }, onPick = { vm.addSymbol(it); adding = false })
    }
    txEdit?.let { t ->
        TransactionDialog(t.tx, t.presetTicker, state, onDismiss = { txEdit = null },
            onSave = { tx, apply -> vm.saveTransaction(tx, apply); txEdit = null },
            onDelete = t.tx?.let { x -> { vm.deleteTransaction(x.id); txEdit = null } },
            lookup = remember(vm) { com.terminalwidget.app.ui.BookingLookup(vm.search, vm::search, vm::priceOn) })
    }
    csvReview?.let { r -> CsvReviewDialog(r, state.cash.enabled, onDismiss = vm.imports::cancelCsv, onImport = { pos, cash -> vm.imports.importCsv(r, pos, cash) }) }
    IbkrDialog(ibkr, onToggle = vm.broker::ibkrToggle, onSymbol = vm.broker::ibkrSetSymbol, onImport = vm.broker::ibkrImport, onClose = vm.broker::ibkrClose,
        onToggleCash = vm.broker::ibkrToggleCash, onWithCash = vm.broker::ibkrSetWithCash, cashOn = state.cash.enabled)
    vm.desktopSync.syncReview.collectAsState().value?.let { r -> com.terminalwidget.app.ui.SyncReviewSheet(r, onToggle = vm.desktopSync::syncToggle, onApply = vm.desktopSync::syncApply) }
    val pendingBackup by vm.backups.pendingBackup.collectAsState()
    if (pendingBackup != null) {
        TwSheet(
            onDismissRequest = { vm.backups.confirmBackup(false) },
            title = { Text(tr("Sicherung laden?")) },
            text = { Text((remember(pendingBackup) { com.terminalwidget.app.data.Backup.origin(pendingBackup.orEmpty()) }.takeIf { it.isNotEmpty() }?.let { "$it\n\n" } ?: "") + tr("Watchlist, Depots, Buchungen, Alarme, Cash-Konto und Einstellungen werden durch die Sicherung ersetzt. Der jetzige Stand wird vorher in der App zwischengespeichert.")) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.backups.confirmBackup(true) }) { Text(tr("Ersetzen")) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { vm.backups.confirmBackup(false) }) { Text(tr("Abbrechen")) } },
        )
    }
    metaEdit?.let { sym ->
        com.terminalwidget.app.ui.TickerMetaSheet(sym, state, onDismiss = { metaEdit = null }) { price, cur, note ->
            vm.setTarget(sym, price, cur); vm.setNote(sym, note); metaEdit = null
        }
    }
    alertEdit?.let { t ->
        AlertEditDialog(t.alert, t.presetTicker, state, onDismiss = { alertEdit = null }, onSave = { vm.saveAlert(it); alertEdit = null })
    }
    editing?.let { e ->
        PositionDialog(
            initial = e.position,
            presetTicker = e.presetTicker,
            defaultCurrency = state.quotes[e.presetTicker]?.currency?.takeIf { it in listOf("EUR", "USD", "CHF", "GBP") } ?: state.base,
            onDismiss = { editing = null },
            onSave = { vm.savePosition(it, e.position?.ticker); editing = null },
            onDelete = e.position?.let { p -> { vm.deletePosition(p.ticker); editing = null } },
            quoteOf = { state.quotes[it] },
        )
    }
}
