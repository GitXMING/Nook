package com.yakun.nook

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yakun.nook.connection.HostConnections
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.dashboardPreferences by preferencesDataStore("dashboard")
private val selectedHost = stringPreferencesKey("selected_host")
private val selectedTheme = stringPreferencesKey("theme")
private val boardLayout = stringPreferencesKey("board_layout")
private fun accountKey(id: String) = stringPreferencesKey("ai_account_$id")
private fun secondKey(id: String) = stringPreferencesKey("ai_second_$id")
private fun providerKey(id: String) = stringPreferencesKey("ai_provider_$id")

class DashboardViewModel(private val app: Application) : AndroidViewModel(app) {
    private val preferences = app.dashboardPreferences
    private val dashboard = MutableStateFlow<DashboardState?>(null)
    private var follow = false
    private var foreground = false
    private var sleepOwner: String? = null
    private var listening = false
    private var authoritySinceNanos = SystemClock.elapsedRealtimeNanos()
    val connections = HostConnections(app, viewModelScope)
    val state = dashboard.asStateFlow()
    val screenEvents = connections.screenEvents.filter { event ->
        listening && event.receivedAtNanos > authoritySinceNanos && event.id == state.value?.selectedId &&
            (if (event.awake) event.id == sleepOwner else foreground)
    }

    init {
        viewModelScope.launch {
            val saved = preferences.data.first()
            val theme = saved[selectedTheme] ?: "midnight"
            check(theme == "midnight" || theme == "twilight") { "Unknown Nook theme" }
            val layout = saved[boardLayout]?.let { BoardLayout.decode(it) } ?: BoardLayout()
            combine(connections.state, app.batteryChanges()) { network, battery ->
                network.copy(
                    batteryPercent = battery.percent,
                    plugged = battery.plugged,
                    charging = battery.charging
                )
            }.collect { network ->
                val previous = state.value
                val requested = previous?.pairing?.id
                val selected = previous?.selectedId ?: saved[selectedHost]
                val host = network.hosts.find { it.id == requested }
                    ?: network.hosts.find { it.id == selected }
                    ?: network.hosts.firstOrNull()
                val choices = previous?.aiChoices ?: network.hosts.associate { (id) ->
                    id to AiChoice(saved[accountKey(id)], saved[secondKey(id)], saved[providerKey(id)])
                }
                val removed = choices.keys.filter { id -> network.hosts.none { it.id == id } }
                removed.forEach { saveAiChoice(it, AiChoice()) }
                if (host?.id != previous?.selectedId) clearLinkedSleep()
                dashboard.value = network.copy(
                    selectedId = host?.id,
                    aiChoices = if (removed.isEmpty()) choices else choices - removed.toSet(),
                    theme = previous?.theme ?: theme,
                    layout = previous?.layout ?: layout,
                    follow = follow
                )
                if (host != null && host.id != selected) saveSelection(host.id)
            }
        }
    }

    // A change of screen authority takes effect before the asynchronous disk write.
    fun select(id: String) {
        val current = checkNotNull(state.value)
        // A menu or pager can finish a selection after that computer revoked this display.
        if (id == current.selectedId || current.hosts.none { it.id == id }) return
        clearLinkedSleep()
        dashboard.value = current.copy(selectedId = id)
        saveSelection(id)
    }

    private fun saveSelection(id: String) {
        viewModelScope.launch { preferences.edit { it[selectedHost] = id } }
    }

    fun selectAi(id: String, choice: AiChoice) {
        val current = checkNotNull(state.value)
        if (current.hosts.none { it.id == id }) return
        dashboard.value = current.copy(aiChoices = current.aiChoices + (id to choice))
        saveAiChoice(id, choice)
    }

    private fun saveAiChoice(id: String, choice: AiChoice) {
        viewModelScope.launch {
            preferences.edit { prefs ->
                fun save(key: Preferences.Key<String>, value: String?) {
                    if (value == null) prefs.remove(key) else prefs[key] = value
                }
                save(accountKey(id), choice.accountId)
                save(secondKey(id), choice.secondId)
                save(providerKey(id), choice.provider)
            }
        }
    }

    fun changeTheme(id: String) {
        dashboard.value = checkNotNull(state.value).copy(theme = id)
        viewModelScope.launch { preferences.edit { it[selectedTheme] = id } }
    }

    fun saveLayout(layout: BoardLayout) {
        val encoded = layout.encode()
        dashboard.value = checkNotNull(state.value).copy(layout = layout)
        viewModelScope.launch { preferences.edit { it[boardLayout] = encoded } }
    }

    fun setScreenPermission(enabled: Boolean) {
        if (enabled == follow) return
        follow = enabled
        dashboard.value = state.value?.copy(follow = enabled)
        clearLinkedSleep()
    }

    fun setForeground(visible: Boolean) {
        foreground = visible
        if (visible) clearLinkedSleep() else updateListening()
    }

    fun recordLinkedSleep(id: String) {
        sleepOwner = id
    }

    fun clearLinkedSleep() {
        // Ignore events buffered before a page change, manual wake or return to Nook.
        authoritySinceNanos = SystemClock.elapsedRealtimeNanos()
        sleepOwner = null
        updateListening()
    }

    private fun updateListening() {
        val enabled = follow && (foreground || sleepOwner != null)
        if (enabled == listening) return
        listening = enabled
        val intent = Intent(app, ScreenLinkService::class.java)
        if (enabled) app.startForegroundService(intent) else app.stopService(intent)
    }

    override fun onCleared() {
        connections.close()
        if (listening) app.stopService(Intent(app, ScreenLinkService::class.java))
    }
}

private data class Battery(val percent: Int?, val plugged: Boolean, val charging: Boolean)

private fun Context.batteryChanges() = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val percent = if (scale > 0 && level in 0..scale) level * 100 / scale else null
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            trySend(Battery(percent, plugged, status == BatteryManager.BATTERY_STATUS_CHARGING))
        }
    }
    registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    awaitClose { unregisterReceiver(receiver) }
}
