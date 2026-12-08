package com.terminalwidget.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.data.Notifier
import com.terminalwidget.app.ui.AddSymbolDialog
import com.terminalwidget.app.ui.AlertEditDialog
import com.terminalwidget.app.ui.AlertsScreen
import com.terminalwidget.app.ui.AnalysisView
import com.terminalwidget.app.ui.BookingsList
import com.terminalwidget.app.ui.CsvReviewDialog
import com.terminalwidget.app.ui.ToolButton
import com.terminalwidget.app.ui.TransactionDialog
import com.terminalwidget.app.ui.YearsView
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import com.terminalwidget.app.ui.ChartScreen
import com.terminalwidget.app.ui.DepotScreen
import com.terminalwidget.app.ui.PositionDialog
import com.terminalwidget.app.ui.SettingsScreen
import com.terminalwidget.app.ui.IbkrDialog
import com.terminalwidget.app.ui.CashView
import com.terminalwidget.app.ui.IbkrSection
import com.terminalwidget.app.ui.TerminalTheme
import com.terminalwidget.app.ui.TwColors
import com.terminalwidget.app.ui.TwFonts
import com.terminalwidget.app.ui.WatchlistScreen
import com.terminalwidget.app.widget.RefreshWorker
import com.terminalwidget.core.Alert
import com.terminalwidget.core.Transaction
import com.terminalwidget.core.Position
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    /** Tab requested by a notification tap. */
    private val openTab = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RefreshWorker.schedule(this)
        Notifier.ensureChannel(this)
        if (Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        openTab.value = intent?.getStringExtra(EXTRA_TAB)
        setContent { TerminalTheme { App(vm, openTab) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openTab.value = intent.getStringExtra(EXTRA_TAB)
    }

    companion object {
        const val EXTRA_TAB = "tab"
    }

    override fun onStart() {
        super.onStart()
        vm.startAutoRefresh()
    }

    override fun onStop() {
        vm.stopAutoRefresh()
        super.onStop()
    }
}

private enum class Tab(val title: String) { Watchlist("Watchlist"), Depot("Depot"), Alerts("Alarme"), Settings("Einstellungen") }

/** Sections of the depot tab. */
private enum class DepotSection(val title: String) { Positions("Positionen"), Analysis("Analyse"), Bookings("Buchungen"), Cash("Cash"), Years("Jahre") }

/** Booking editor target. */
private data class TxTarget(val tx: Transaction?, val presetTicker: String?)

/** Alert editor target. */
private data class AlertTarget(val alert: Alert?, val presetTicker: String?)

/** Position editor target: null = closed. */
private data class EditTarget(val position: Position?, val presetTicker: String?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun App(vm: AppViewModel, openTab: MutableStateFlow<String?>) {
    val state by vm.state.collectAsState()
    val chart by vm.chart.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.Watchlist) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var alertEdit by remember { mutableStateOf<AlertTarget?>(null) }
    var depotSection by rememberSaveable { mutableStateOf(DepotSection.Positions) }
    var txEdit by remember { mutableStateOf<TxTarget?>(null) }
    val csvReview by vm.csv.collectAsState()
    val ibkr by vm.ibkr.collectAsState()
    val requestedTab by openTab.collectAsState()
    LaunchedEffect(requestedTab) {
        if (requestedTab == "alerts") { tab = Tab.Alerts; detail = null }
        openTab.value = null
    }
    val snack = remember { SnackbarHostState() }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importDesktopFile(uri)
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }

    LaunchedEffect(state.message) {
        state.message?.let { snack.showSnackbar(it); vm.clearMessage() }
    }
    LaunchedEffect(detail) { detail?.let { vm.openChart(it) } }
    BackHandler(enabled = detail != null) { detail = null }

    Scaffold(
        containerColor = TwColors.Bg,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            Column {
                TopAppBar(
                    expandedHeight = 52.dp,
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = TwColors.Header),
                    navigationIcon = {
                        if (detail != null) IconButton(onClick = { detail = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück")
                        }
                    },
                    title = {
                        Text(
                            detail ?: if (tab == Tab.Watchlist) "TERMINAL" else tab.title,
                            fontFamily = TwFonts.Num, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                            color = if (detail == null && tab == Tab.Watchlist) TwColors.Accent else TwColors.Text,
                        )
                    },
                    actions = {
                        IconButton(onClick = { vm.refresh(); detail?.let { vm.openChart(it) } }) { Icon(Icons.Filled.Refresh, "Aktualisieren") }
                    },
                )
                if (state.refreshing) LinearProgressIndicator(Modifier.padding(0.dp)) 
            }
        },
        bottomBar = {
            if (detail == null) NavigationBar(containerColor = TwColors.Header) {
                NavigationBarItem(tab == Tab.Watchlist, { tab = Tab.Watchlist }, { Icon(Icons.AutoMirrored.Filled.List, null) }, label = { Text("Watchlist", maxLines = 1, softWrap = false, fontSize = 12.sp) })
                NavigationBarItem(tab == Tab.Depot, { tab = Tab.Depot }, { Icon(Icons.Filled.AccountBox, null) }, label = { Text("Depot", maxLines = 1, softWrap = false, fontSize = 12.sp) })
                NavigationBarItem(tab == Tab.Alerts, { tab = Tab.Alerts }, { Icon(Icons.Filled.Notifications, null) }, label = { Text("Alarme", maxLines = 1, softWrap = false, fontSize = 12.sp) })
                NavigationBarItem(tab == Tab.Settings, { tab = Tab.Settings }, { Icon(Icons.Filled.Settings, null) }, label = { Text("Einstellungen", maxLines = 1, softWrap = false, fontSize = 12.sp) })
            }
        },
        floatingActionButton = {
            if (detail == null && tab != Tab.Settings && !(tab == Tab.Depot && (depotSection == DepotSection.Cash || depotSection == DepotSection.Analysis))) FloatingActionButton(onClick = {
                when (tab) {
                    Tab.Watchlist -> adding = true
                    Tab.Alerts -> alertEdit = AlertTarget(null, null)
                    else -> if (depotSection == DepotSection.Bookings || depotSection == DepotSection.Years) txEdit = TxTarget(null, null) else editing = EditTarget(null, null)
                }
            }) { Icon(Icons.Filled.Add, "Hinzufügen") }
        },
    ) { pad ->
        val m = Modifier.padding(pad)
        val d = detail
        when {
            d != null -> ChartScreen(
                chart = chart, app = state,
                onTimeframe = { vm.openChart(d, it) },
                onOptions = vm::setChartOptions,
                onAddToWatchlist = { vm.addSymbol(d) },
                onEditPosition = { editing = EditTarget(state.positions.firstOrNull { it.ticker == d }, d) },
                onAlert = { alertEdit = AlertTarget(null, d) },
                modifier = m,
            )
            tab == Tab.Watchlist -> WatchlistScreen(state, vm, onOpen = { detail = it }, modifier = m)
            tab == Tab.Alerts -> AlertsScreen(state, vm, onEdit = { alertEdit = AlertTarget(it, null) }, modifier = m)
            tab == Tab.Depot -> Column(m) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DepotSection.entries.forEach { s -> ToolButton(s.title, s == depotSection) { depotSection = s } }
                }
                when (depotSection) {
                    DepotSection.Positions -> DepotScreen(state, onOpen = { detail = it }, onEdit = { editing = EditTarget(it, null) })
                    DepotSection.Bookings -> BookingsList(state, onEdit = { txEdit = TxTarget(it, null) }, onRebuild = vm::rebuildPositionsFromBookings,
                        onImport = { importer.launch(arrayOf("text/*", "application/json", "*/*")) })
                    DepotSection.Years -> YearsView(state)
                    DepotSection.Cash -> CashView(
                        state, onSwitch = vm::cashSwitch, onCurrency = vm::cashSetCurrency, onFromTrades = vm::cashSetFromTrades,
                        onAdd = vm::cashAdd, onSetBalance = vm::cashSetBalance, onDelete = vm::cashDelete,
                    )
                    DepotSection.Analysis -> {
                        val an by vm.analysis.collectAsState()
                        AnalysisView(state, an, onLoad = { b, f -> vm.loadAnalysis(b, f) })
                    }
                }
            }
            else -> SettingsScreen(state, onBase = vm::setBase, onImport = { importer.launch(arrayOf("application/json", "text/*", "*/*")) }, modifier = m,
                onExport = { exporter.launch("terminalwidget-sicherung-${java.time.LocalDate.now()}.json") },
                ibkr = {
                    IbkrSection(ibkr, vm.ibkrQuery, vm.ibkrHasToken, onFetch = vm::ibkrFetch,
                        onFile = { importer.launch(arrayOf("text/xml", "application/xml", "*/*")) })
                })
        }
    }

    if (adding) {
        AddSymbolDialog(vm, onDismiss = { adding = false }, onPick = { vm.addSymbol(it); adding = false })
    }
    txEdit?.let { t ->
        TransactionDialog(t.tx, t.presetTicker, state, onDismiss = { txEdit = null },
            onSave = { tx, apply -> vm.saveTransaction(tx, apply); txEdit = null },
            onDelete = t.tx?.let { x -> { vm.deleteTransaction(x.id); txEdit = null } })
    }
    csvReview?.let { r -> CsvReviewDialog(r, state.cash.enabled, onDismiss = vm::cancelCsv, onImport = { pos, cash -> vm.importCsv(r, pos, cash) }) }
    IbkrDialog(ibkr, onToggle = vm::ibkrToggle, onSymbol = vm::ibkrSetSymbol, onImport = vm::ibkrImport, onClose = vm::ibkrClose,
        onToggleCash = vm::ibkrToggleCash, onWithCash = vm::ibkrSetWithCash, cashOn = state.cash.enabled)
    val pendingBackup by vm.pendingBackup.collectAsState()
    if (pendingBackup != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { vm.confirmBackup(false) },
            title = { Text("Sicherung laden?") },
            text = { Text("Watchlist, Depot, Buchungen, Alarme, Cash-Konto und Einstellungen werden durch die Sicherung ersetzt. Der jetzige Stand wird vorher in der App zwischengespeichert.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.confirmBackup(true) }) { Text("Ersetzen") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { vm.confirmBackup(false) }) { Text("Abbrechen") } },
        )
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
        )
    }
}
