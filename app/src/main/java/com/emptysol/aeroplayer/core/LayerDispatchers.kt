package com.emptysol.aeroplayer.core

import android.os.Process
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger

/**
 * Strict architectural thread-pool & OS-priority isolation across Aero Player's four runtime layers:
 * 1. Torrent Layer (background priority, completely separated from Dispatchers.IO so P2P sockets & SHA-1
 *    hashing can never starve Library, Player, Settings, or Discover).
 * 2. Player Layer (more-favorable priority for smooth playback probing, history, and subtitle decoding).
 * 3. Settings & Preferences Layer (dedicated high-responsiveness pool so toggles & saves never stall).
 * 4. Discover Hub Layer (isolated network/metadata/prefetch pool for movies, web-series & anime).
 * 5. Room Database Executors (dedicated query & transaction executors paired with SQLite WAL mode).
 */
object LayerDispatchers {

    private fun buildNamedThreadFactory(prefix: String, androidThreadPriority: Int): ThreadFactory {
        val counter = AtomicInteger(1)
        return ThreadFactory { runnable ->
            val thread = Thread({
                try {
                    Process.setThreadPriority(androidThreadPriority)
                } catch (_: Throwable) {
                    // Safe fallback on local JVM unit tests where android.os.Process is stubbed
                }
                runnable.run()
            }, "$prefix-${counter.getAndIncrement()}")
            thread.isDaemon = true
            thread
        }
    }

    private val torrentNetworkExecutor: ExecutorService = Executors.newFixedThreadPool(
        24,
        buildNamedThreadFactory("aero-torrent-net", Process.THREAD_PRIORITY_BACKGROUND)
    )

    private val torrentDiskExecutor: ExecutorService = Executors.newFixedThreadPool(
        4,
        buildNamedThreadFactory("aero-torrent-disk", Process.THREAD_PRIORITY_BACKGROUND)
    )

    private val torrentControlExecutor: ExecutorService = Executors.newFixedThreadPool(
        2,
        buildNamedThreadFactory("aero-torrent-ctrl", Process.THREAD_PRIORITY_BACKGROUND)
    )

    private val settingsExecutor: ExecutorService = Executors.newFixedThreadPool(
        2,
        buildNamedThreadFactory("aero-settings", Process.THREAD_PRIORITY_MORE_FAVORABLE)
    )

    private val playerIoExecutor: ExecutorService = Executors.newFixedThreadPool(
        4,
        buildNamedThreadFactory("aero-player-io", Process.THREAD_PRIORITY_MORE_FAVORABLE)
    )

    private val discoverNetworkExecutor: ExecutorService = Executors.newFixedThreadPool(
        8,
        buildNamedThreadFactory("aero-discover", Process.THREAD_PRIORITY_DEFAULT)
    )

    /** Dedicated Room query executor so reads never wait on Dispatchers.IO or torrent traffic. */
    val roomQueryExecutor: ExecutorService = Executors.newFixedThreadPool(
        4,
        buildNamedThreadFactory("aero-room-query", Process.THREAD_PRIORITY_MORE_FAVORABLE)
    )

    /** Dedicated Room transaction executor paired with SQLite WAL mode. */
    val roomTransactionExecutor: ExecutorService = Executors.newFixedThreadPool(
        2,
        buildNamedThreadFactory("aero-room-tx", Process.THREAD_PRIORITY_DEFAULT)
    )

    /** All peer TCP/UDP sockets, tracker HTTP/UDP announces, DHT crawls, LSD, NAT-PMP, WebSeeds. */
    val torrentNetworkDispatcher: CoroutineDispatcher = torrentNetworkExecutor.asCoroutineDispatcher()

    /** Piece SHA-1 verification and NIO FileChannel disk writes. */
    val torrentDiskDispatcher: CoroutineDispatcher = torrentDiskExecutor.asCoroutineDispatcher()

    /** Torrent lifecycle coordination, automation ticks, and throttled Room synchronization. */
    val torrentControlDispatcher: CoroutineDispatcher = torrentControlExecutor.asCoroutineDispatcher()

    /** Instant settings reads/writes insulated from media scanning and P2P downloads. */
    val settingsDispatcher: CoroutineDispatcher = settingsExecutor.asCoroutineDispatcher()

    /** Playback probing, subtitle loading, chapter detection, and watch history. */
    val playerIoDispatcher: CoroutineDispatcher = playerIoExecutor.asCoroutineDispatcher()

    /** Isolated Discover Hub network APIs, deduplication, metadata matching, and prefetching. */
    val discoverNetworkDispatcher: CoroutineDispatcher = discoverNetworkExecutor.asCoroutineDispatcher()
}
