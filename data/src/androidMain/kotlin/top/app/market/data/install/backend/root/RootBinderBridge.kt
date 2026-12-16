package top.app.market.data.install.backend.root

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.IInterface
import android.os.Parcel
import android.os.RemoteException
import top.app.market.data.install.InstallPipelineException
import top.app.market.domain.model.install.InstallFailureCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds

internal class RootBinderBridge(
    private val context: Context,
) {
    private class SharedDaemon(
        val manager: IBinder,
        val process: Process,
        val deathRecipient: IBinder.DeathRecipient,
    ) {
        fun isHealthy(): Boolean =
            process.isAlive && manager.isBinderAlive && runCatching { manager.pingBinder() }.getOrDefault(false)

        fun shutdown() {
            runCatching { manager.unlinkToDeath(deathRecipient, 0) }
            runCatching {
                val data = Parcel.obtain()
                try {
                    data.writeInterfaceToken(ROOT_BRIDGE_DESCRIPTOR)
                    manager.transact(TRANSACTION_EXIT, data, null, IBinder.FLAG_ONEWAY)
                } finally {
                    data.recycle()
                }
            }
            runCatching { process.outputStream.close() }
            runCatching { process.destroy() }
        }
    }

    private val mutex = Mutex()
    private val reaperScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeDaemon: SharedDaemon? = null
    private var activeLeases = 0
    private var idleReapJob: Job? = null

    suspend fun open(): RootBinderHandle = withContext(Dispatchers.IO) {
        val daemon = mutex.withLock {
            idleReapJob?.cancel()
            idleReapJob = null
            val existing = activeDaemon
            val ready = if (existing != null && existing.isHealthy()) {
                existing
            } else {
                existing?.shutdown()
                spawnDaemon().also { activeDaemon = it }
            }
            activeLeases += 1
            ready
        }
        RootBinderHandle(
            manager = daemon.manager,
            onRelease = { releaseLease(daemon) },
        )
    }

    suspend fun runRootShell(command: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        open().use { handle ->
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(ROOT_BRIDGE_DESCRIPTOR)
                data.writeString(command)
                handle.manager.transact(TRANSACTION_SHELL, data, reply, 0)
                reply.readException()
                val exitCode = reply.readInt()
                val output = reply.readString().orEmpty()
                exitCode to output
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    suspend fun inspectPackages(paths: List<String>): String = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext "[]"
        open().use { handle ->
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(ROOT_BRIDGE_DESCRIPTOR)
                data.writeStringList(paths)
                handle.manager.transact(TRANSACTION_INSPECT_PACKAGES, data, reply, 0)
                reply.readException()
                reply.readString().orEmpty().ifBlank { "[]" }
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    suspend fun disableVerificationForUid(uid: Int) {
        open().use { handle ->
            val pi = resolvePackageInstaller(handle)
            pi.javaClass.getMethod("disableVerificationForUid", Int::class.javaPrimitiveType)
                .invoke(pi, uid)
        }
    }

    suspend fun approveSession(sessionId: Int, granted: Boolean = true) {
        open().use { handle ->
            val pi = resolvePackageInstaller(handle)
            pi.javaClass.getMethod(
                "setPermissionsResult",
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            ).invoke(pi, sessionId, granted)
        }
    }

    suspend fun uninstallPackage(packageName: String, keepData: Boolean) {
        require(PACKAGE_NAME_REGEX.matches(packageName)) { "Invalid package name: $packageName" }
        val keepFlag = if (keepData) "-k " else ""
        val (code, output) = runRootShell("pm uninstall ${keepFlag}--user current $packageName")
        if (code != 0) {
            error(output.ifBlank { "Uninstall failed ($code)" })
        }
    }

    suspend fun clearCache(packageName: String) {
        require(PACKAGE_NAME_REGEX.matches(packageName)) { "Invalid package name: $packageName" }
        val (code, _) = runRootShell("pm clear --cache-only --user current $packageName")
        if (code != 0) {
            val (rmCode, output) = runRootShell(
                "rm -rf /data/user/0/$packageName/cache/* /data/user/0/$packageName/code_cache/* /sdcard/Android/data/$packageName/cache/*"
            )
            if (rmCode != 0) {
                error(output.ifBlank { "Clear cache failed ($rmCode)" })
            }
        }
    }

    suspend fun compilePackage(packageName: String, filter: String) {
        require(PACKAGE_NAME_REGEX.matches(packageName)) { "Invalid package name: $packageName" }
        require(filter in ALLOWED_DEXOPT_FILTERS) { "Invalid dexopt filter: $filter" }
        val (code, output) = runRootShell("cmd package compile -m $filter -f $packageName")
        if (code != 0) {
            error(output.ifBlank { "Compile failed ($code)" })
        }
    }

    private fun resolvePackageInstaller(handle: RootBinderHandle): Any {
        val serviceManager = Class.forName("android.os.ServiceManager")
        val pmBinder = serviceManager.getDeclaredMethod("getService", String::class.java)
            .invoke(null, "package") as IBinder
        val pmStub = Class.forName("android.content.pm.IPackageManager\$Stub")
        val pm = pmStub.getDeclaredMethod("asInterface", IBinder::class.java)
            .invoke(null, handle.wrap(pmBinder)) as IInterface
        val piInterface = pm.javaClass.methods
            .first { it.name == "getPackageInstaller" && it.parameterCount == 0 }
            .invoke(pm) as IInterface
        val piStub = Class.forName("android.content.pm.IPackageInstaller\$Stub")
        return requireNotNull(
            piStub.getDeclaredMethod("asInterface", IBinder::class.java)
                .invoke(null, handle.wrap(piInterface.asBinder()))
        )
    }

    private fun invalidateDead(manager: IBinder) {
        reaperScope.launch {
            mutex.withLock {
                val current = activeDaemon
                if (current != null && current.manager === manager) {
                    idleReapJob?.cancel()
                    idleReapJob = null
                    activeDaemon = null
                    activeLeases = 0
                    current.shutdown()
                }
            }
        }
    }

    private fun releaseLease(daemon: SharedDaemon) {
        reaperScope.launch {
            mutex.withLock {
                if (activeDaemon === daemon) {
                    activeLeases = (activeLeases - 1).coerceAtLeast(0)
                    if (activeLeases == 0) {
                        idleReapJob?.cancel()
                        idleReapJob = reaperScope.launch {
                            delay(IDLE_KEEPALIVE_MS)
                            mutex.withLock {
                                if (activeLeases == 0 && activeDaemon === daemon) {
                                    activeDaemon = null
                                    daemon.shutdown()
                                }
                            }
                        }
                    }
                } else {
                    daemon.shutdown()
                }
            }
        }
    }

    private suspend fun spawnDaemon(): SharedDaemon {
        val token = UUID.randomUUID().toString()
        val result = CompletableDeferred<IBinder>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != ACTION_ROOT_BRIDGE_READY) return
                if (intent.getStringExtra(EXTRA_TOKEN) != token) return
                intent.extras?.getBinder(EXTRA_BINDER)?.let { result.complete(it) }
            }
        }
        val filter = IntentFilter(ACTION_ROOT_BRIDGE_READY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }

        var process: Process? = null
        return try {
            process = startRootProcess(token, result)
            val manager = withTimeout(15_000L.milliseconds) { result.await() }
            val recipient = IBinder.DeathRecipient { invalidateDead(manager) }
            runCatching { manager.linkToDeath(recipient, 0) }
            SharedDaemon(manager, process, recipient)
        } catch (error: TimeoutCancellationException) {
            process?.destroy()
            throw InstallPipelineException(
                InstallFailureCode.ROOT_UNAVAILABLE,
                "Root service did not respond",
                error,
            )
        } catch (error: CancellationException) {
            process?.destroy()
            throw error
        } catch (error: Throwable) {
            process?.destroy()
            throw InstallPipelineException(
                InstallFailureCode.ROOT_UNAVAILABLE,
                error.message ?: "Unable to start root service",
                error,
            )
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    private fun startRootProcess(token: String, ready: CompletableDeferred<IBinder>): Process {
        val command = listOf(
            "/system/bin/app_process",
            "-Djava.class.path=${context.packageCodePath}",
            "/system/bin",
            "--nice-name=${context.packageName}:root_installer",
            RootBridgeMain::class.java.name,
            context.packageName,
            token,
        ).joinToString(" ") { shellQuote(it) }
        return ProcessBuilder("su", "-c", command)
            .redirectErrorStream(true)
            .start()
            .also { process ->
                Thread({
                    val output = StringBuilder()
                    try {
                        process.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { line ->
                                if (output.length < 512) {
                                    if (output.isNotEmpty()) output.append('\n')
                                    output.append(line)
                                }
                            }
                        }
                    } catch (_: IOException) {
                    }
                    if (!ready.isCompleted) {
                        val exitCode = runCatching { process.waitFor() }.getOrNull()
                        val detail = output.toString().trim().ifBlank { "exit code ${exitCode ?: "unknown"}" }
                        ready.completeExceptionally(
                            InstallPipelineException(
                                InstallFailureCode.ROOT_UNAVAILABLE,
                                "Root service exited before ready ($detail)",
                            )
                        )
                    }
                }, "RootBridgeOutput").apply {
                    isDaemon = true
                    start()
                }
            }
    }

    private fun shellQuote(value: String): String =
        if (value.all { it.isLetterOrDigit() || it in "-._/:=" }) value
        else "'${value.replace("'", "'\\''")}'"

    private companion object {
        const val IDLE_KEEPALIVE_MS = 90_000L
        val PACKAGE_NAME_REGEX = Regex("^[A-Za-z0-9._]+$")
        val ALLOWED_DEXOPT_FILTERS = setOf("verify", "speed-profile", "speed")
    }
}

internal class RootBinderHandle(
    val manager: IBinder,
    private val onRelease: () -> Unit,
) : Closeable {
    private val closed = AtomicBoolean(false)

    fun wrap(target: IBinder): IBinder = RootBinderProxy(manager, target)

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            onRelease()
        }
    }
}

private class RootBinderProxy(
    private val manager: IBinder,
    private val target: IBinder,
) : Binder() {
    override fun getInterfaceDescriptor(): String? = runCatching { target.interfaceDescriptor }.getOrNull()
    override fun pingBinder(): Boolean = target.pingBinder()
    override fun isBinderAlive(): Boolean = target.isBinderAlive
    override fun queryLocalInterface(descriptor: String): IInterface? = null

    @Throws(RemoteException::class)
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        val request = Parcel.obtain()
        return try {
            request.writeInterfaceToken(ROOT_BRIDGE_DESCRIPTOR)
            request.writeStrongBinder(target)
            request.writeInt(code)
            request.writeInt(flags)
            request.appendFrom(data, 0, data.dataSize())
            manager.transact(TRANSACTION_PROXY, request, reply, 0)
        } finally {
            request.recycle()
        }
    }

    override fun linkToDeath(recipient: IBinder.DeathRecipient, flags: Int) = target.linkToDeath(recipient, flags)
    override fun unlinkToDeath(recipient: IBinder.DeathRecipient, flags: Int): Boolean =
        target.unlinkToDeath(recipient, flags)
}

internal const val ROOT_BRIDGE_DESCRIPTOR = "top.app.market.install.IRootBinderBridge"
internal const val TRANSACTION_PROXY = IBinder.FIRST_CALL_TRANSACTION
internal const val TRANSACTION_EXIT = IBinder.FIRST_CALL_TRANSACTION + 1
internal const val TRANSACTION_SHELL = IBinder.FIRST_CALL_TRANSACTION + 2
internal const val TRANSACTION_INSPECT_PACKAGES = IBinder.FIRST_CALL_TRANSACTION + 3
internal const val ACTION_ROOT_BRIDGE_READY = "top.app.market.action.ROOT_BRIDGE_READY"
internal const val EXTRA_TOKEN = "root_bridge_token"
internal const val EXTRA_BINDER = "root_bridge_binder"
