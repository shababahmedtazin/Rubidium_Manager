package com.shabab.rubidium.data.power

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import com.shabab.rubidium.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume

/**
 * W11.1 — privileged command execution through the Shizuku user service.
 *
 * [exec] is the only way W11.2–W11.4 run privileged commands. The
 * command is validated ([CommandValidator]) before it leaves the app
 * process, bound to the user service only while Shizuku is Ready, run
 * there by [ShellExecutor] on an argv array (no shell), and written to
 * the audit log (`power_log`) either way.
 */
interface PrivilegedShell {
    /** True while the user service is bound. */
    val isBound: StateFlow<Boolean>

    /**
     * Bind the user service if Shizuku is Ready. Returns false when
     * Shizuku is not Ready or the bind times out (10 s).
     */
    suspend fun ensureBound(): Boolean

    /**
     * Run [command] and return its result. Throws
     * [IllegalArgumentException] when the command fails validation,
     * [IllegalStateException] for the debug-only command in a release
     * build. A dead binder / bind failure returns a transport-failure
     * [ShellResult] (exitCode -1) instead of throwing, and is logged.
     */
    suspend fun exec(command: AllowedCommand): ShellResult

    /** Unbind the user service (no-op when not bound). */
    fun unbind()
}

/**
 * [PrivilegedShell] over `Shizuku.bindUserService`
 * (docs/shizuku-notes.md). The service runs in a separate process as
 * uid 2000 (shell) or 0 (root); `daemon(false)` so it stops with us.
 */
class ShizukuPrivilegedShell(
    context: Context,
    private val detector: ShizukuDetector,
    private val powerLogRepository: PowerLogRepository
) : PrivilegedShell {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isBound = MutableStateFlow(false)
    override val isBound: StateFlow<Boolean> = _isBound.asStateFlow()

    private val bindMutex = Mutex()
    private var stub: IPrivilegedShell? = null

    private val serviceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, ShizukuUserService::class.java.name)
        )
            // Explicit tag: the class name is unstable after R8.
            .tag(USER_SERVICE_TAG)
            .version(BuildConfig.VERSION_CODE)
            .debuggable(BuildConfig.DEBUG)
            .processNameSuffix("power")
            .daemon(false)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            stub = IPrivilegedShell.Stub.asInterface(service)
            _isBound.value = stub != null
            bindResult?.let { cont ->
                bindResult = null
                cont(true)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            stub = null
            _isBound.value = false
        }
    }

    @Volatile
    private var bindResult: ((Boolean) -> Unit)? = null

    override suspend fun ensureBound(): Boolean {
        if (_isBound.value && stub != null) return true
        if (detector.status.value !is ShizukuStatus.Ready) return false
        return bindMutex.withLock {
            if (_isBound.value && stub != null) return true
            runCatching {
                withTimeout(BIND_TIMEOUT_MS) {
                    suspendCancellableCoroutine { cont ->
                        bindResult = { ok -> cont.resume(ok) }
                        cont.invokeOnCancellation { bindResult = null }
                        Shizuku.bindUserService(serviceArgs, connection)
                    }
                }
            }.getOrDefault(false)
        }
    }

    override suspend fun exec(command: AllowedCommand): ShellResult {
        if (command is AllowedCommand.Debug && !BuildConfig.DEBUG) {
            throw IllegalStateException("AllowedCommand.Debug is debug-only")
        }
        CommandValidator.requireValid(
            command,
            packageExists = { pkg -> isPackageInstalled(appContext, pkg) },
            protectedPackages = resolveProtectedPackages(appContext)
        )
        val result = withContext(Dispatchers.IO) {
            if (!ensureBound()) {
                return@withContext ShellResult.transportFailure(
                    "Shizuku is not Ready — the user service is not bound"
                )
            }
            val bound = stub
                ?: return@withContext ShellResult.transportFailure(
                    "user service disconnected before exec"
                )
            runCatching {
                withTimeout(EXEC_TIMEOUT_MS) {
                    // Binder IPC: synchronous on this IO thread.
                    bound.exec(command.toArgv().toTypedArray())
                }
            }.getOrElse { error ->
                val message = when (error) {
                    is TimeoutCancellationException ->
                        "user-service exec timed out after ${EXEC_TIMEOUT_MS}ms"
                    else -> "user-service exec failed: ${error.message}"
                }
                _isBound.value = false
                ShellResult.transportFailure(message)
            }
        }
        // Audit log, success or failure — never let logging break exec.
        runCatching {
            scope.launch {
                powerLogRepository.log(
                    command = command,
                    result = result,
                    undoCommand = command.undoCommand()
                )
            }
        }
        return result
    }

    override fun unbind() {
        runCatching {
            Shizuku.unbindUserService(serviceArgs, connection, true)
        }
        stub = null
        _isBound.value = false
    }

    companion object {
        /** Explicit user-service tag (docs/shizuku-notes.md). */
        const val USER_SERVICE_TAG: String = "rubidium-power"

        /** Bind handshake timeout. */
        const val BIND_TIMEOUT_MS: Long = 10_000L

        /** AIDL exec timeout (service-side exec caps at 15 s itself). */
        const val EXEC_TIMEOUT_MS: Long = 20_000L
    }
}

/**
 * Packages that must never be touched, resolved live: the static
 * deny-list lives in [CommandValidator]; these are the dynamic ones
 * (current home app, default dialer, default SMS app, default
 * keyboard). Anything unresolvable is skipped, never guessed.
 */
fun resolveProtectedPackages(context: Context): Set<String> {
    val protected = mutableSetOf<String>()
    runCatching {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val home = context.packageManager.resolveActivity(homeIntent, 0)
            ?.activityInfo?.packageName
        if (!home.isNullOrBlank()) protected += home
    }
    runCatching {
        val dialer = context.getSystemService(TelecomManager::class.java)
            ?.defaultDialerPackage
        if (!dialer.isNullOrBlank()) protected += dialer
    }
    runCatching {
        val sms = Telephony.Sms.getDefaultSmsPackage(context)
        if (!sms.isNullOrBlank()) protected += sms
    }
    runCatching {
        // Settings.Secure.DEFAULT_INPUT_METHOD is "pkg/class".
        val ime = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        )?.substringBefore('/')
        if (!ime.isNullOrBlank()) protected += ime
    }
    return protected
}

private fun isPackageInstalled(context: Context, packageName: String): Boolean {
    return runCatching {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    }.getOrDefault(false)
}
