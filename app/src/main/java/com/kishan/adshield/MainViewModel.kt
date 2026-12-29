package com.kishan.adshield

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.data.BlocklistSource
import com.kishan.adshield.data.CustomRule
import com.kishan.adshield.data.HostsParser
import com.kishan.adshield.util.AdShieldPreferences
import com.kishan.adshield.worker.BlocklistSyncWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Shared UI state holder for [AdShieldApp] (UDF / MVVM).
 * Keeps database mutations, blocklist syncing, bypass tracking, and one-shot error/status
 * messages out of Compose UI functions.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val dao = AppDatabase.getInstance(app).dao()

    val logs = dao.getRecentLogs()
    val aiLogs = dao.getRecentAiLogs()
    val blockedCount = dao.getBlockedCount()
    val allowedCount = dao.getAllowedCount()
    val autoDetectedCount = dao.getAutoDetectedCount()
    val ytSkippedCount = dao.getYtSkippedCount()
    val customRules = dao.getAllRules()
    val blocklistSources = dao.getAllSources()
    val topBlockedDomains = dao.getTopBlockedDomains()
    val topTrackingApps = dao.getTopTrackingApps()

    private val _ruleCount = MutableStateFlow(BlocklistManager.getRuleCount())
    val ruleCount: StateFlow<Int> = _ruleCount.asStateFlow()

    private val _bypassedAppsCount = MutableStateFlow(AdShieldPreferences.getBypassedApps(app).size)
    val bypassedAppsCount: StateFlow<Int> = _bypassedAppsCount.asStateFlow()

    private val _bypassDirty = MutableStateFlow(false)
    val bypassDirty: StateFlow<Boolean> = _bypassDirty.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var bypassSnapshotBeforeDialog: Set<String> = emptySet()

    init {
        viewModelScope.launch {
            try {
                BlocklistManager.initialize(app)
                _ruleCount.value = BlocklistManager.getRuleCount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Blocklist initialize failed: ${e.message}")
                _messages.tryEmit("Failed to load blocklists: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun emitMessage(msg: String) {
        _messages.tryEmit(msg)
    }

    fun onOpenBypassDialog() {
        bypassSnapshotBeforeDialog = AdShieldPreferences.getBypassedApps(app)
    }

    fun onCloseBypassDialog(isVpnRunning: Boolean) {
        val after = AdShieldPreferences.getBypassedApps(app)
        _bypassedAppsCount.value = after.size
        if (after != bypassSnapshotBeforeDialog && isVpnRunning) {
            _bypassDirty.value = true
        }
    }

    fun clearBypassDirty() {
        _bypassDirty.value = false
    }

    fun clearLogs() {
        viewModelScope.launch {
            try {
                dao.clearLogs()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "clearLogs failed: ${e.message}")
                _messages.tryEmit("Could not clear logs: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun quickToggleRule(domain: String, currentlyBlocked: Boolean) {
        viewModelScope.launch {
            try {
                dao.insertRule(CustomRule(domain, !currentlyBlocked, "USER"))
                BlocklistManager.reloadCustomRules(app)
                _ruleCount.value = BlocklistManager.getRuleCount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "quickToggleRule failed for $domain: ${e.message}")
                _messages.tryEmit("Rule update failed: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun addRule(domain: String, isBlocked: Boolean) {
        val normalized = HostsParser.normalize(domain) ?: return
        viewModelScope.launch {
            try {
                dao.insertRule(CustomRule(normalized, isBlocked, "USER"))
                BlocklistManager.reloadCustomRules(app)
                _ruleCount.value = BlocklistManager.getRuleCount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "addRule failed for $normalized: ${e.message}")
                _messages.tryEmit("Could not add rule: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun deleteRule(rule: CustomRule) {
        viewModelScope.launch {
            try {
                dao.deleteRule(rule)
                BlocklistManager.reloadCustomRules(app)
                _ruleCount.value = BlocklistManager.getRuleCount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "deleteRule failed for ${rule.domain}: ${e.message}")
                _messages.tryEmit("Could not delete rule: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun clearAutoDetected() {
        viewModelScope.launch {
            try {
                dao.deleteAutoDetectedRules()
                BlocklistManager.reloadCustomRules(app)
                _ruleCount.value = BlocklistManager.getRuleCount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "clearAutoDetected failed: ${e.message}")
                _messages.tryEmit("Could not purge AI rules: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun toggleSource(source: BlocklistSource) {
        viewModelScope.launch {
            try {
                dao.insertSource(source.copy(isEnabled = !source.isEnabled))
                BlocklistManager.rebuildFeeds(app)
                _ruleCount.value = BlocklistManager.getRuleCount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "toggleSource failed for ${source.name}: ${e.message}")
                _messages.tryEmit("Could not update feed: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun deleteSource(source: BlocklistSource) {
        viewModelScope.launch {
            try {
                dao.deleteSource(source)
                BlocklistManager.deleteSourceData(app, source.url)
                _ruleCount.value = BlocklistManager.getRuleCount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "deleteSource failed for ${source.name}: ${e.message}")
                _messages.tryEmit("Could not remove feed: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun addSource(name: String, url: String, onAdded: () -> Unit) {
        val cleanUrl = url.trim()
        if (!AdShieldPreferences.isValidHttpsUrl(cleanUrl)) return
        viewModelScope.launch {
            try {
                dao.insertSource(BlocklistSource(url = cleanUrl, name = name.trim()))
                BlocklistSyncWorker.runImmediateSync(app)
                onAdded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "addSource failed for $cleanUrl: ${e.message}")
                _messages.tryEmit("Could not add feed: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun syncHosts() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val report = BlocklistManager.syncAllRemoteHostsDetailed(app)
                _ruleCount.value = report.totalRules
                val msg = when {
                    report.succeeded == 0 && report.failed > 0 ->
                        "Sync failed for all ${report.failed} feed(s). Check internet or feed URLs."
                    report.failed > 0 ->
                        "Synced ${report.succeeded} feed(s); ${report.failed} failed (${report.totalRules} rules)."
                    else ->
                        "Synced ${report.succeeded} feed(s) (${report.totalRules} rules active)."
                }
                _messages.tryEmit(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "syncHosts failed: ${e.message}")
                _messages.tryEmit("Sync error: ${e.message ?: "unknown error"}")
            } finally {
                _isSyncing.value = false
            }
        }
    }

    companion object {
        private const val TAG = "MainViewModel"
    }
}
