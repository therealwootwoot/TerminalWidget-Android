package com.terminalwidget.app

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.CashAccount
import com.terminalwidget.core.Transaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * One area of the app with its own state and jobs. It lives as long as the [AppViewModel] and works on its store, which
 * changes with the depot on the screen: a job that runs over a switch has to keep its own reference.
 */
abstract class Feature(protected val vm: AppViewModel) {
    protected var store: Store
        get() = vm.store
        set(v) { vm.store = v }
    protected val _state: MutableStateFlow<AppState> get() = vm._state
    protected val _undo get() = vm._undo
    protected val viewModelScope: CoroutineScope get() = vm.viewModelScope
    protected fun <T : Application> getApplication(): T = vm.getApplication()
    protected fun loadState(): AppState = vm.loadState()
    protected fun refresh() = vm.refresh()
    protected fun setCash(c: CashAccount) = vm.setCash(c)
    protected fun setTransactions(list: List<Transaction>) = vm.setTransactions(list)
    protected fun newId(): String = vm.newId()
    protected fun today(): String = vm.today()
}
