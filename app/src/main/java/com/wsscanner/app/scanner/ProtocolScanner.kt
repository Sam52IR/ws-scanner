package com.wsscanner.app.scanner

import android.util.Base64
import com.wsscanner.app.model.ProbeResult
import com.wsscanner.app.model.ProtocolType
import com.wsscanner.app.model.ServerNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

object ProtocolScanner {

    private val trustAllSslContext: SSLContext by lazy {
        val tm = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        SSLContext.getInstance("TLS").apply { init(null, tm, SecureRandom()) }
    }

    suspend fun scanAll(
        nodes: List<ServerNode>,
        protocols: Set<ProtocolType>,
        timeoutMs: Int = 2500,
        concurrency: Int = 24,
        onProgress: (completed: Int, total: Int, latestOk: ProbeResult?) -> Unit
    ): List<ProbeResult> = coroutineScope {
        val jobsSpec = buildList {
            for (node in nodes) {
                for (proto in protocols) {
                    for (port in proto.defaultPorts) {
                        add(Triple(node, proto, port))
                    }
                }
            }
        }
        val total = jobsSpec.size
        val semaphore = Semaphore(concurrency)
        var doneCount = 0
        val lock = Any()

        jobsSpec.map { (node, proto, port) ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val res = probeSingle(node, proto, port, timeoutMs)
                    val cur = synchronized(lock) {
                        doneCount += 1
                        doneCount
                    }
                    onProgress(cur, total, if (res.success) res else null)
                    res
                }
            }
        }.awaitAll()
    }

    private suspend fun probeSingle(
        node: ServerNode,
        protocol: ProtocolType,
        port: Int,
        timeoutMs: Int
    ): ProbeResult = withContext(Dispatchers.IO) {
        val ip = node.ipFor(protocol)
        if (ip.isBlank()) {
            return@withContext ProbeResult(node, protocol, port, "", false, 0L, "No IP")
        }
        when (protocol) {
            ProtocolType.OPENVPN_TCP -> probeTcp(node, protocol, ip, port, timeoutMs)
            ProtocolType.STEALTH -> probeTlsStealth(node, protocol, ip, port, timeoutMs)
            ProtocolType.WSTUNNEL -> probeWstunnel(node, protocol, ip, port, timeoutMs)
            ProtocolType.IKEV2 -> probeIkev2(node, protocol, ip, port, timeoutMs)
        }
    }

    private fun probeTcp(
        node: ServerNode,
        protocol: ProtocolType,
        ip: String,
        port: Int,
        timeoutMs: Int
    ): ProbeResult {
        val start = System.nanoTime()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
            }
            val ms = (System.nanoTime() - start) / 1_000_000L
            ProbeResult(node, protocol, port, ip, true, ms, "TCP OK")
        } catch (e: Exception) {
            ProbeResult(node, protocol, port, ip, false, 0L, e.javaClass.simpleName)
        }
    }

    private fun probeTlsStealth(
        node: ServerNode,
        protocol: ProtocolType,
        ip: String,
        port: Int,
        timeoutMs: Int
    ): ProbeResult {
        val start = System.nanoTime()
        return try {
            val raw = Socket()
            raw.connect(InetSocketAddress(ip, port), timeoutMs)
            raw.soTimeout = timeoutMs
            val ssl = trustAllSslContext.socketFactory.createSocket(
                raw,
                node.hostname.ifBlank { ip },
                port,
                true
            ) as SSLSocket
            ssl.use {
                it.soTimeout = timeoutMs
                it.startHandshake()
            }
            val ms = (System.nanoTime() - start) / 1_000_000L
            ProbeResult(node, protocol, port, ip, true, ms, "TLS Stealth OK")
        } catch (e: Exception) {
            ProbeResult(node, protocol, port, ip, false, 0L, e.javaClass.simpleName)
        }
    }

    private fun probeWstunnel(
        node: ServerNode,
        protocol: ProtocolType,
        ip: String,
        port: Int,
        timeoutMs: Int
    ): ProbeResult {
        val start = System.nanoTime()
        val host = node.hostname.ifBlank { ip }
        return try {
            val raw = Socket()
            raw.connect(InetSocketAddress(ip, port), timeoutMs)
            raw.soTimeout = timeoutMs
            val ssl = trustAllSslContext.socketFactory.createSocket(raw, host, port, true) as SSLSocket
            ssl.use { s ->
                s.soTimeout = timeoutMs
                s.startHandshake()
                val keyBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
                val wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
                val req = "GET / HTTP/1.1\r\n" +
                    "Host: $host\r\n" +
                    "Upgrade: websocket\r\n" +
                    "Connection: Upgrade\r\n" +
                    "Sec-WebSocket-Key: $wsKey\r\n" +
                    "Sec-WebSocket-Version: 13\r\n\r\n"
                s.outputStream.write(req.toByteArray(Charsets.US_ASCII))
                s.outputStream.flush()
                val reader = BufferedReader(InputStreamReader(s.inputStream))
                val line = reader.readLine().orEmpty()
                val ms = (System.nanoTime() - start) / 1_000_000L
                if (line.startsWith("HTTP/1.1")) {
                    ProbeResult(node, protocol, port, ip, true, ms, "WStunnel OK")
                } else {
                    ProbeResult(node, protocol, port, ip, false, 0L, "Invalid HTTP reply")
                }
            }
        } catch (e: Exception) {
            ProbeResult(node, protocol, port, ip, false, 0L, e.javaClass.simpleName)
        }
    }

    private fun buildIkev2SaInit(): ByteArray {
        val spi = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val buf = ByteBuffer.allocate(76)
        // Header (28 bytes)
        buf.put(spi)                  // Initiator SPI
        buf.put(ByteArray(8))         // Responder SPI = 0
        buf.put(33.toByte())          // Next Payload: SA (33)
        buf.put(0x20.toByte())        // Version: IKEv2 (2.0)
        buf.put(34.toByte())          // Exchange: IKE_SA_INIT (34)
        buf.put(0x08.toByte())        // Flags: Initiator
        buf.putInt(0)                 // Message ID
        buf.putInt(76)                // Total Length
        // SA Payload (4 + 44 = 48 bytes)
        buf.put(0.toByte()); buf.put(0.toByte()); buf.putShort(48)
        // Proposal (8 + 36 = 44 bytes)
        buf.put(0.toByte()); buf.put(0.toByte()); buf.putShort(44)
        buf.put(1.toByte()); buf.put(1.toByte()); buf.put(0.toByte()); buf.put(4.toByte())
        // Transform 1: ENCR AES-CBC-256 (12 bytes)
        buf.put(3.toByte()); buf.put(0.toByte()); buf.putShort(12)
        buf.put(1.toByte()); buf.put(0.toByte()); buf.putShort(12)
        buf.putShort(0x800E.toShort()); buf.putShort(256)
        // Transform 2: PRF HMAC-SHA2-256 (8 bytes)
        buf.put(3.toByte()); buf.put(0.toByte()); buf.putShort(8)
        buf.put(2.toByte()); buf.put(0.toByte()); buf.putShort(5)
        // Transform 3: INTEG HMAC-SHA2-256-128 (8 bytes)
        buf.put(3.toByte()); buf.put(0.toByte()); buf.putShort(8)
        buf.put(3.toByte()); buf.put(0.toByte()); buf.putShort(12)
        // Transform 4: DH Group 14 (8 bytes)
        buf.put(0.toByte()); buf.put(0.toByte()); buf.putShort(8)
        buf.put(4.toByte()); buf.put(0.toByte()); buf.putShort(14)
        return buf.array()
    }

    private fun probeIkev2(
        node: ServerNode,
        protocol: ProtocolType,
        ip: String,
        port: Int,
        timeoutMs: Int
    ): ProbeResult {
        val start = System.nanoTime()
        return try {
            DatagramSocket().use { sock ->
                sock.soTimeout = timeoutMs
                val payload = buildIkev2SaInit()
                val addr = InetAddress.getByName(ip)
                sock.send(DatagramPacket(payload, payload.size, addr, port))
                val recvBuf = ByteArray(512)
                val recvPkt = DatagramPacket(recvBuf, recvBuf.size)
                sock.receive(recvPkt)
                val ms = (System.nanoTime() - start) / 1_000_000L
                val isIke = recvPkt.length >= 28 && recvBuf[17] == 0x20.toByte()
                ProbeResult(
                    node, protocol, port, ip, true, ms,
                    if (isIke) "IKEv2 reply OK" else "UDP reply (${recvPkt.length}B)"
                )
            }
        } catch (e: Exception) {
            ProbeResult(node, protocol, port, ip, false, 0L, e.javaClass.simpleName)
        }
    }
}
