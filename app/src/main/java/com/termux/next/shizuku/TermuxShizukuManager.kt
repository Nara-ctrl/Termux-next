package com.termux.next.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.termux.BuildConfig
import com.termux.next.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class TermuxShizukuManager(
    private val context: Context,
    private var onStateChanged: (ShizukuStatus, Int?) -> Unit,
    private var onPermissionGrantedAutoEnable: () -> Unit
) {
    companion object {
        private const val REQ_CODE = 13370
        private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var service: ITermuxShizukuService? = null
    private var connection: ServiceConnection? = null
    private var destroyed = false
    private var pendingAutoEnable = false
    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, TermuxShizukuUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_bridge")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE * 100 + 1) // Bridge protocol includes command IDs.
    }

    private val retry = Runnable { refreshStatus() }
    private val bindTimeout = Runnable {
        if (service == null && connection != null) unavailable()
    }

    private val binderReceived = Shizuku.OnBinderReceivedListener { refreshStatus() }
    private val binderDead = Shizuku.OnBinderDeadListener {
        if (!destroyed) unavailable()
    }
    private val permissionResult = Shizuku.OnRequestPermissionResultListener { code, grant ->
        if (!destroyed && code == REQ_CODE) {
            if (grant == PackageManager.PERMISSION_GRANTED) refreshStatus()
            else unavailable(ShizukuStatus.NEED_PERMISSION)
        }
    }

    fun start() {
        runCatching {
            Shizuku.addBinderDeadListener(binderDead)
            Shizuku.addRequestPermissionResultListener(permissionResult)
            Shizuku.addBinderReceivedListenerSticky(binderReceived)
        }
        refreshStatus()
    }

    fun destroy() {
        destroyed = true
        // If the server died during unbind, the SDK may still retain its connection.
        onStateChanged = { _, _ -> }
        onPermissionGrantedAutoEnable = {}
        main.removeCallbacksAndMessages(null)
        runCatching { Shizuku.removeBinderReceivedListener(binderReceived) }
        runCatching { Shizuku.removeBinderDeadListener(binderDead) }
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionResult) }
        disconnect()
    }

    private fun disconnect() {
        main.removeCallbacks(bindTimeout)
        main.removeCallbacks(retry)
        service = null
        val previous = connection ?: return
        connection = null
        // Detach even during CONNECTING. The SDK holds a process-wide connection list.
        runCatching { Shizuku.unbindUserService(userServiceArgs, previous, false) }
    }

    private fun unavailable(status: ShizukuStatus = ShizukuStatus.UNAVAILABLE) {
        disconnect()
        pendingAutoEnable = false
        onStateChanged(status, null)
    }

    fun isReady(): Boolean = service?.asBinder()?.isBinderAlive == true

    fun refreshStatus() {
        if (destroyed) return
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
            unavailable()
            return
        }
        val allowed = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!allowed) {
            disconnect()
            onStateChanged(ShizukuStatus.NEED_PERMISSION, null)
        } else if (isReady()) {
            reportReady()
        } else if (connection == null || service != null) {
            disconnect()
            bind()
        }
    }

    fun requestPermissionAndConnect() {
        if (destroyed) return
        pendingAutoEnable = true
        try {
            if (!Shizuku.pingBinder()) {
                unavailable()
                openShizukuApp()
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refreshStatus()
            } else {
                Shizuku.requestPermission(REQ_CODE)
            }
        } catch (_: Exception) {
            unavailable()
            openShizukuApp()
        }
    }

    private fun openShizukuApp(): Boolean = runCatching {
        val launch = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG) ?: return false
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    private fun reportReady() {
        onStateChanged(ShizukuStatus.READY, runCatching { Shizuku.getUid() }.getOrNull())
        if (pendingAutoEnable) {
            pendingAutoEnable = false
            onPermissionGrantedAutoEnable()
        }
    }

    private fun bind() {
        val attempt = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (destroyed || connection !== this) return
                if (binder?.isBinderAlive != true) {
                    onServiceDisconnected(name)
                    return
                }
                main.removeCallbacks(bindTimeout)
                service = ITermuxShizukuService.Stub.asInterface(binder)
                reportReady()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (destroyed || connection !== this) return
                service = null
                connection = null
                main.removeCallbacks(bindTimeout)
                onStateChanged(ShizukuStatus.CONNECTING, null)
                // The SDK clears its callbacks AFTER this method returns.
                main.postDelayed(retry, 400L)
            }
        }
        connection = attempt
        onStateChanged(ShizukuStatus.CONNECTING, null)
        main.postDelayed(bindTimeout, 10_000L)
        try {
            Shizuku.bindUserService(userServiceArgs, attempt)
        } catch (_: Exception) {
            unavailable()
        }
    }

    suspend fun exec(id: String, command: String, cwd: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        val svc = service ?: return@withContext 1 to "Shizuku service disconnected"
        try {
            val raw = svc.execCommand(id, command, cwd)
            val code = raw?.substringBefore('\n')?.toIntOrNull()
                ?: return@withContext 1 to "Invalid Shizuku response"
            code to raw.substringAfter('\n', "")
        } catch (e: Exception) {
            if (service === svc) main.post { if (service === svc) refreshStatus() }
            1 to "Shizuku error: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun cancelRunning(id: String) {
        runCatching { service?.cancelRunning(id) }
    }

    suspend fun listDirs(path: String): List<String> = withContext(Dispatchers.IO) {
        val svc = service ?: return@withContext emptyList()
        try {
            svc.listDirs(path)?.toList().orEmpty()
        } catch (_: Exception) {
            if (service === svc) main.post { if (service === svc) refreshStatus() }
            emptyList()
        }
    }
}
