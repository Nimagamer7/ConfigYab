package com.example.data.network

import com.example.data.model.ProxyConfigEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Performs real TCP handshake latency measurements against proxy host:port endpoints.
 */
class TcpPingTester {

    suspend fun pingSingle(host: String, port: Int, timeoutMs: Int): Int =
        withContext(Dispatchers.IO) {
            if (host.isBlank() || port !in 1..65535) return@withContext -1
            var socket: Socket? = null
            try {
                socket = Socket()
                socket.tcpNoDelay = true
                val startNs = System.nanoTime()
                socket.connect(InetSocketAddress(host, port), timeoutMs.coerceIn(500, 10000))
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt()
                elapsedMs.coerceAtLeast(1)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                -1
            } finally {
                runCatching { socket?.close() }
            }
        }

    suspend fun pingBatch(
        configs: List<ProxyConfigEntity>,
        timeoutMs: Int,
        concurrency: Int = 12,
        onResult: suspend (configId: Long, pingMs: Int, completed: Int, total: Int) -> Unit
    ) = coroutineScope {
        if (configs.isEmpty()) return@coroutineScope
        val semaphore = Semaphore(concurrency)
        val total = configs.size
        var completed = 0
        val lock = Any()

        configs.map { config ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val ms = pingSingle(config.host, config.port, timeoutMs)
                    val doneNow = synchronized(lock) {
                        completed += 1
                        completed
                    }
                    onResult(config.id, ms, doneNow, total)
                }
            }
        }.awaitAll()
    }
}
