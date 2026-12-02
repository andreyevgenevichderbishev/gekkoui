package com.example.flashlight

import java.util.concurrent.atomic.AtomicBoolean

/** Serializes hardware access across Activity recreation without retaining a destroyed UI. */
class TransmissionSession(
    private val send: (List<AbsoluteTransmitter.Pulse>, Long) -> Unit,
    private val dispatch: (() -> Unit) -> Unit,
    callback: (Result) -> Unit,
    private val threadFactory: (Runnable) -> Thread = { Thread(it, "GekkoTorch") }
) {
    sealed class Result {
        data object Sent : Result()
        data object Cancelled : Result()
        data class Failed(val error: Exception) : Result()
    }
    @Volatile private var worker: Thread? = null
    @Volatile private var callback: ((Result) -> Unit)? = callback
    @Volatile private var cancelRequested = false
    val isRunning get() = worker != null

    @Synchronized fun start(pulses: List<AbsoluteTransmitter.Pulse>, deadline: Long): Boolean {
        if (worker != null || !hardwareBusy.compareAndSet(false, true)) return false
        cancelRequested = false
        try {
            val thread = threadFactory(Runnable {
                val result = try {
                    if (cancelRequested || Thread.currentThread().isInterrupted) throw InterruptedException()
                    send(pulses, deadline)
                    if (cancelRequested || Thread.currentThread().isInterrupted) throw InterruptedException()
                    Result.Sent
                } catch (error: InterruptedException) {
                    val cleanupFailure = error.suppressed.filterIsInstance<Exception>().firstOrNull()
                    if (cleanupFailure == null) Result.Cancelled else Result.Failed(cleanupFailure)
                } catch (error: Exception) {
                    Result.Failed(error)
                } finally {
                    hardwareBusy.set(false)
                }
                dispatch {
                    worker = null
                    callback?.invoke(result)
                }
            })
            worker = thread
            thread.start()
            return true
        } catch (error: Exception) {
            worker = null
            hardwareBusy.set(false)
            throw error
        }
    }

    fun cancel() { cancelRequested = true; worker?.interrupt() }
    fun detach() { callback = null; cancel() }

    companion object { private val hardwareBusy = AtomicBoolean(false) }
}
