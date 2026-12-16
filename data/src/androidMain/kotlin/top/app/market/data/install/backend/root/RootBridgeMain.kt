package top.app.market.data.install.backend.root

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import android.os.Process
import android.os.RemoteException
import org.lsposed.hiddenapibypass.HiddenApiBypass

@Suppress("DEPRECATION")
internal object RootBridgeMain {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size >= 2)
        HiddenApiBypass.addHiddenApiExemptions("")
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper()
        startParentWatchdog()

        val packageName = args[0]
        val token = args[1]
        val extras = Bundle().apply {
            putString(EXTRA_TOKEN, token)
            putBinder(EXTRA_BINDER, RootTransactionServer())
        }
        systemContext().sendBroadcast(
            Intent(ACTION_ROOT_BRIDGE_READY)
                .setPackage(packageName)
                .putExtras(extras)
        )
        Looper.loop()
    }

    @SuppressLint("DiscouragedPrivateApi", "PrivateApi")
    private fun systemContext(): Context {
        val activityThread = Class.forName("android.app.ActivityThread")
        val thread = activityThread.getDeclaredMethod("systemMain").invoke(null)
        return activityThread.getDeclaredMethod("getSystemContext").invoke(thread) as Context
    }

    private fun startParentWatchdog() {
        Thread({
            runCatching {
                val buffer = ByteArray(128)
                while (System.`in`.read(buffer) >= 0) {
                    // The pipe stays open while the parent app process is alive.
                }
            }
            Process.killProcess(Process.myPid())
        }, "RootBridgeWatchdog").apply {
            isDaemon = true
            start()
        }
    }
}

private class RootTransactionServer : Binder() {
    override fun getInterfaceDescriptor(): String = ROOT_BRIDGE_DESCRIPTOR

    @Throws(RemoteException::class)
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == TRANSACTION_EXIT) {
            data.enforceInterface(ROOT_BRIDGE_DESCRIPTOR)
            Process.killProcess(Process.myPid())
            return true
        }
        if (code == TRANSACTION_SHELL) {
            data.enforceInterface(ROOT_BRIDGE_DESCRIPTOR)
            val command = data.readString().orEmpty()
            val (exitCode, output) = runShell(command)
            reply?.writeNoException()
            reply?.writeInt(exitCode)
            reply?.writeString(output)
            return true
        }
        if (code != TRANSACTION_PROXY) return super.onTransact(code, data, reply, flags)

        data.enforceInterface(ROOT_BRIDGE_DESCRIPTOR)
        val target = requireNotNull(data.readStrongBinder())
        val targetCode = data.readInt()
        val targetFlags = data.readInt()
        val targetData = Parcel.obtain()
        val identity = Binder.clearCallingIdentity()
        return try {
            targetData.appendFrom(data, data.dataPosition(), data.dataAvail())
            target.transact(targetCode, targetData, reply, targetFlags)
        } finally {
            restoreCallingIdentity(identity)
            targetData.recycle()
        }
    }

    private fun runShell(command: String): Pair<Int, String> {
        val process = ProcessBuilder("/system/bin/sh", "-c", command)
            .redirectErrorStream(true)
            .start()
        val output = StringBuilder()
        val reader = Thread({
            runCatching {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (output.length < 8192) {
                            synchronized(output) {
                                if (output.length < 8192) {
                                    if (output.isNotEmpty()) output.append('\n')
                                    output.append(line)
                                }
                            }
                        }
                    }
                }
            }
        }, "RootShellReader").apply {
            isDaemon = true
            start()
        }
        val finished = process.waitFor(120L, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            runCatching { process.inputStream.close() }
            reader.join(500L)
            return 124 to "Command timed out"
        }
        reader.join(2_000L)
        val text = synchronized(output) { output.toString().trim() }
        return process.exitValue() to text
    }
}
