package com.cardpick.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class XmpWriteRequest(
    val photoKey: String,
    val evaluation: PhotoEvaluation,
    val sourceGeneration: Long,
    val isRetry: Boolean = false
)

data class XmpBatchFailure(
    val failedKeys: List<String>,
    val firstError: String?,
    val isFinalDrop: Boolean
)

/**
 * Single-flight serial debounced micro-batch scheduler for `.xmp` sidecar writes across
 * both USB Direct and System Mount modes, with Direction 2B in-memory single-retry semantics.
 *
 * Guarantees:
 * - Rapid edits to the same photo within [debounceMs] coalesce to the latest [PhotoEvaluation].
 * - Distinct photos rated within [debounceMs] merge into one serial micro-batch.
 * - At most one [writeBatch] runs at any time (strictly single-flight).
 * - Active [writeBatch] always executes in [NonCancellable] so backgrounding/flushing never
 *   interrupts an in-flight FatFs or SAF write.
 * - Failed first attempts stay in memory only (never persisted); a failed retry is dropped.
 */
class XmpWriteScheduler(
    private val scope: CoroutineScope,
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val writeBatch: suspend (List<XmpWriteRequest>) -> Map<String, XmpWriteResult>,
    private val onBatchSucceeded: (sourceGeneration: Long, succeeded: Map<String, RelatedFile?>) -> Unit = { _, _ -> },
    private val onBatchFailed: (sourceGeneration: Long, failure: XmpBatchFailure) -> Unit = { _, _ -> }
) {
    companion object {
        const val DEFAULT_DEBOUNCE_MS = 400L
    }

    private val lock = Any()
    private val pending = LinkedHashMap<String, XmpWriteRequest>()
    private val retryableFailed = LinkedHashMap<String, XmpWriteRequest>()
    private var activeSourceGeneration: Long = 0L
    private var debounceJob: Job? = null
    private var drainJob: Job? = null
    private var flushRequested: Boolean = false

    private val _isWriting = MutableStateFlow(false)
    val isWriting: StateFlow<Boolean> = _isWriting.asStateFlow()

    fun setSourceGeneration(gen: Long) {
        synchronized(lock) {
            activeSourceGeneration = gen
            retryableFailed.clear()
            pending.entries.removeAll { it.value.sourceGeneration != gen }
            if (pending.isEmpty()) {
                debounceJob?.cancel()
                debounceJob = null
                flushRequested = false
            }
        }
    }

    fun enqueue(photoKey: String, eval: PhotoEvaluation, sourceGeneration: Long) {
        synchronized(lock) {
            if (sourceGeneration != activeSourceGeneration) return
            retryableFailed.remove(photoKey)
            pending[photoKey] = XmpWriteRequest(
                photoKey = photoKey,
                evaluation = eval,
                sourceGeneration = sourceGeneration,
                isRetry = false
            )
            debounceJob?.cancel()
            debounceJob = scope.launch {
                delay(debounceMs)
                synchronized(lock) {
                    debounceJob = null
                    ensureDrainRunningLocked()
                }
            }
        }
    }

    fun removePending(photoKeys: Collection<String>) {
        if (photoKeys.isEmpty()) return
        val keySet = photoKeys.toHashSet()
        synchronized(lock) {
            pending.keys.removeAll(keySet)
            retryableFailed.keys.removeAll(keySet)
            if (pending.isEmpty()) {
                debounceJob?.cancel()
                debounceJob = null
                flushRequested = false
            }
        }
    }

    fun flushNow(nonCancellable: Boolean = true): Job? {
        return synchronized(lock) {
            debounceJob?.cancel()
            debounceJob = null
            if (pending.isNotEmpty()) {
                flushRequested = true
                ensureDrainRunningLocked(useNonCancellable = nonCancellable)
            } else {
                drainJob
            }
        }
    }

    suspend fun flushAndAwait() {
        flushNow(nonCancellable = true)?.join()
    }

    fun retryFailed(): Boolean {
        return synchronized(lock) {
            if (retryableFailed.isEmpty()) return false
            val gen = activeSourceGeneration
            var queuedAny = false
            val iter = retryableFailed.values.iterator()
            while (iter.hasNext()) {
                val req = iter.next()
                if (req.sourceGeneration == gen && req.photoKey !in pending) {
                    pending[req.photoKey] = req.copy(isRetry = true)
                    queuedAny = true
                }
            }
            retryableFailed.clear()
            if (queuedAny) {
                debounceJob?.cancel()
                debounceJob = null
                flushRequested = true
                ensureDrainRunningLocked()
            }
            queuedAny
        }
    }

    fun discardFailedRetries() {
        synchronized(lock) {
            retryableFailed.clear()
        }
    }

    fun cancelAndClear() {
        synchronized(lock) {
            debounceJob?.cancel()
            debounceJob = null
            pending.clear()
            retryableFailed.clear()
            flushRequested = false
        }
    }

    /**
     * Atomically advances the active source generation, discards all queued/retryable `.xmp`
     * writes so none can land after a destructive card clean, and awaits any already in-flight
     * `writeBatch` call before returning.
     */
    suspend fun discardPendingAndAwaitInFlight(nextGeneration: Long) {
        val activeDrain = synchronized(lock) {
            activeSourceGeneration = nextGeneration
            debounceJob?.cancel()
            debounceJob = null
            pending.clear()
            retryableFailed.clear()
            flushRequested = false
            drainJob
        }
        activeDrain?.join()
    }

    private fun ensureDrainRunningLocked(useNonCancellable: Boolean = true): Job? {
        val existing = drainJob
        if (existing != null && existing.isActive) {
            return existing
        }
        if (pending.isEmpty()) return null
        val job = scope.launch {
            drainLoop(useNonCancellable)
        }
        drainJob = job
        return job
    }

    private suspend fun drainLoop(useNonCancellable: Boolean) {
        while (true) {
            val (gen, snapshot) = synchronized(lock) {
                val currentGen = activeSourceGeneration
                pending.entries.removeAll { it.value.sourceGeneration != currentGen }
                if (pending.isEmpty()) {
                    drainJob = null
                    flushRequested = false
                    return
                }
                if (debounceJob?.isActive == true && !flushRequested) {
                    drainJob = null
                    return
                }
                flushRequested = false
                val batch = pending.values.toList()
                pending.clear()
                currentGen to batch
            }

            _isWriting.value = true
            val results: Map<String, XmpWriteResult> = try {
                if (useNonCancellable) {
                    withContext(NonCancellable) {
                        writeBatch(snapshot)
                    }
                } else {
                    writeBatch(snapshot)
                }
            } catch (ce: CancellationException) {
                _isWriting.value = false
                throw ce
            } catch (t: Throwable) {
                val errMsg = t.message?.take(60)
                snapshot.associate { it.photoKey to XmpWriteResult(success = false, error = errMsg) }
            } finally {
                _isWriting.value = false
            }

            val succeeded = LinkedHashMap<String, RelatedFile?>()
            val retryable = mutableListOf<XmpWriteRequest>()
            val finalDrop = mutableListOf<XmpWriteRequest>()
            var firstError: String? = null
            var shouldProcess = false

            synchronized(lock) {
                if (gen == activeSourceGeneration) {
                    shouldProcess = true
                    for (req in snapshot) {
                        val res = results[req.photoKey]
                        if (res?.success == true) {
                            succeeded[req.photoKey] = res.xmpFile
                        } else {
                            if (firstError == null) firstError = res?.error
                            if (req.isRetry) {
                                finalDrop.add(req)
                            } else {
                                retryable.add(req)
                                retryableFailed[req.photoKey] = req
                            }
                        }
                    }
                }
            }

            if (shouldProcess) {
                if (succeeded.isNotEmpty()) {
                    onBatchSucceeded(gen, succeeded)
                }
                if (retryable.isNotEmpty()) {
                    onBatchFailed(
                        gen,
                        XmpBatchFailure(
                            failedKeys = retryable.map { it.photoKey },
                            firstError = firstError,
                            isFinalDrop = false
                        )
                    )
                } else if (finalDrop.isNotEmpty()) {
                    onBatchFailed(
                        gen,
                        XmpBatchFailure(
                            failedKeys = finalDrop.map { it.photoKey },
                            firstError = firstError,
                            isFinalDrop = true
                        )
                    )
                }
            }
        }
    }
}
