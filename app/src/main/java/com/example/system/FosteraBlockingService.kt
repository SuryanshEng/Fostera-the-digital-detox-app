package com.example.system

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.example.data.local.BlockEventEntity
import com.example.data.local.BlockingEngineCache
import com.example.data.local.FosteraDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FosteraBlockingService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastBlockedPkg: String? = null
    private var lastBlockedAtMs: Long = 0L

    private val ignoredPackages = setOf(
        "com.android.systemui",
        "com.android.settings",
        "com.google.android.inputmethod.latin",
        "com.android.launcher",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return
        if (pkg == packageName || pkg in ignoredPackages) return

        val decision = BlockingEngineCache.evaluateForegroundPackage(applicationContext, pkg)
        if (!decision.shouldBlock) return

        val now = System.currentTimeMillis()
        // Debounce rapid consecutive window events for the same blocked app within 1.5s
        if (pkg == lastBlockedPkg && (now - lastBlockedAtMs) < 1500L) {
            return
        }
        lastBlockedPkg = pkg
        lastBlockedAtMs = now

        val appName = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg)

        BlockingEngineCache.incrementInterceptedCount(applicationContext)
        serviceScope.launch {
            runCatching {
                FosteraDatabase.getInstance(applicationContext)
                    .fosteraDao()
                    .insertBlockEvent(
                        BlockEventEntity(
                            packageName = pkg,
                            appName = appName,
                            ruleType = decision.ruleType,
                            reasonDetail = decision.reasonDetail,
                            timestampMs = now
                        )
                    )
            }.onFailure { Log.w(TAG, "Failed to log block event", it) }
        }

        val intent = Intent(this, BlockedInterventionActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(BlockedInterventionActivity.EXTRA_APP_NAME, appName)
            putExtra(BlockedInterventionActivity.EXTRA_PACKAGE_NAME, pkg)
            putExtra(BlockedInterventionActivity.EXTRA_REASON_TITLE, decision.reasonTitle)
            putExtra(BlockedInterventionActivity.EXTRA_REASON_DETAIL, decision.reasonDetail)
            putExtra(BlockedInterventionActivity.EXTRA_RULE_TYPE, decision.ruleType)
        }
        startActivity(intent)
    }

    override fun onInterrupt() {
        Log.d(TAG, "FosteraBlockingService interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "FosteraBlockService"
    }
}
