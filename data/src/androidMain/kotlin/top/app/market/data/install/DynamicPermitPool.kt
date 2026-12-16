package top.app.market.data.install

import kotlinx.coroutines.CompletableDeferred

internal class DynamicPermitPool(initialLimit: Int) {
    private val lock = Any()
    private var limit = initialLimit.coerceAtLeast(1)
    private var inUse = 0
    private val waiters = ArrayDeque<CompletableDeferred<Unit>>()

    fun updateLimit(newLimit: Int) {
        val target = newLimit.coerceAtLeast(1)
        synchronized(lock) {
            limit = target
            drainWaitersLocked()
        }
    }

    suspend fun acquire() {
        val gate = synchronized(lock) {
            if (inUse < limit && waiters.isEmpty()) {
                inUse += 1
                return
            }
            CompletableDeferred<Unit>().also(waiters::addLast)
        }
        try {
            gate.await()
        } catch (error: Throwable) {
            synchronized(lock) {
                if (!waiters.remove(gate) && gate.isCompleted && !gate.isCancelled) {
                    inUse = (inUse - 1).coerceAtLeast(0)
                    drainWaitersLocked()
                }
            }
            throw error
        }
    }

    fun release() {
        synchronized(lock) {
            inUse = (inUse - 1).coerceAtLeast(0)
            drainWaitersLocked()
        }
    }

    suspend inline fun <T> withPermit(block: () -> T): T {
        acquire()
        return try {
            block()
        } finally {
            release()
        }
    }

    private fun drainWaitersLocked() {
        while (inUse < limit && waiters.isNotEmpty()) {
            val next = waiters.removeFirst()
            if (next.complete(Unit)) {
                inUse += 1
            }
        }
    }
}
