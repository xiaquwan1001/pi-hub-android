package dev.pi.hub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 前台轮询间隔（PLAN ui-r10 F3）：主机端的新会话/新 cwd 最迟 20 s 反映到手机列表。 */
internal const val SESSION_POLL_MS = 20_000L

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // F3 前台新鲜度：ON_RESUME 立刻强制刷一次会话列表，前台期间每 [SESSION_POLL_MS] 一次，
        // ON_PAUSE/进后台立刻停 —— repeatOnLifecycle(RESUMED) 的进入/离开正是这两个时机。
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                // 前台标记：后台收到的 settled/turn_end 不算「已读」（R2 F-03）。
                vm.setAppResumed(true)
                try {
                    vm.refreshSessions(force = true)
                    while (isActive) {
                        delay(SESSION_POLL_MS)
                        // quiet：网络抖动不弹错误横幅，全量档自动降到 60 s 一次（R3）。
                        vm.refreshSessions(force = true, quiet = true)
                    }
                } finally {
                    vm.setAppResumed(false)
                }
            }
        }
        setContent { AppRoot(vm) }
    }
}
