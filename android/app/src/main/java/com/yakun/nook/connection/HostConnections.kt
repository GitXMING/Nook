package com.yakun.nook.connection

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.yakun.nook.Candidate
import com.yakun.nook.DashboardState
import com.yakun.nook.Host
import com.yakun.nook.Pairing
import com.yakun.nook.Sample
import com.yakun.nook.Transport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.WebSocket
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.security.SecureRandom

data class ScreenEvent(val id: String, val awake: Boolean, val receivedAtNanos: Long)

class HostConnections(context: Context, scope: CoroutineScope) {
    private class Link(val host: HostIdentity, val transport: Transport, val socket: WebSocket) {
        var latest: Snapshot? = null
        var receivedAtNanos = SystemClock.elapsedRealtimeNanos()
        val stale get() = SystemClock.elapsedRealtimeNanos() - receivedAtNanos > 5_000_000_000L
        val id get() = host.id

        fun canTakeOver(paired: PairedHost): Boolean {
            val snapshot = latest ?: return false
            if (stale) return false
            val last = paired.history.value.lastOrNull() ?: return true
            return snapshot.sample.at > last.at || (snapshot.sample.at == last.at && snapshot.seq >= paired.sequence)
        }
    }

    private class PairedHost(val record: PairRecord) {
        // Both channels feed the same history. A new sample need not invalidate the entire board.
        val history = MutableStateFlow<List<Sample>>(emptyList())
        var state = Host(record.host.id, record.host.name, history.asStateFlow())
        var sequence = 0L
        @Volatile
        var sourceSinceNanos = SystemClock.elapsedRealtimeNanos()
            private set
        var source: Link? = null
            set(value) {
                if (field === value) return
                sourceSinceNanos = SystemClock.elapsedRealtimeNanos()
                field = value
                Log.i("Nook", "Active transport: ${value?.transport ?: "offline"}")
            }
        var error: String? = null
    }

    private class Pending(val link: Link, val token: String) {
        val pairing = Pairing(link.id, link.host.name, (link.id + token).encodeUtf8().sha256().hex().take(8))
    }

    private val owner = CoroutineScope(scope.coroutineContext + Job(scope.coroutineContext[Job]) + Dispatchers.IO)
    private val store = PairingStore(context)
    private val model = Build.MODEL.trim()
    private val lock = Mutex()
    private val pairedHosts = linkedMapOf<String, PairedHost>()
    private val links = mutableSetOf<Link>()
    private val advertised = mutableMapOf<String, InetAddress>()
    private val monitored = mutableSetOf<InetAddress>()
    private var pending: Pending? = null
    private var error: String? = null

    private val dashboard = MutableStateFlow<DashboardState?>(null)
    private val events = MutableSharedFlow<Pair<PairedHost, ScreenEvent>>(extraBufferCapacity = 8)
    val state = dashboard.filterNotNull()
    // The source can switch twice while an event waits for the main thread.
    val screenEvents: Flow<ScreenEvent> = events.mapNotNull { (host, event) ->
        event.takeIf { it.receivedAtNanos > host.sourceSinceNanos }
    }

    init {
        owner.launch {
            val loaded = lock.withLock {
                if (model.length !in 1..128 || model.any { it.isISOControl() || it == '\u2028' || it == '\u2029' }) {
                    error = "设备型号无效，无法连接电脑"
                    publish()
                    return@launch
                }
                accessStore("无法读取配对信息") {
                    store.load().forEach { record -> pairedHosts[record.host.id] = PairedHost(record) }
                    publish()
                }
            }
            if (!loaded) return@launch
            launch { expireStaleLinks() }
            launch { monitor(InetAddress.getByName("127.0.0.1"), Transport.USB) }
            discover(context).collect { service ->
                lock.withLock {
                    val address = service.address
                    if (address == null) {
                        advertised.remove(service.name)
                    } else {
                        advertised[service.name] = address
                        if (monitored.add(address)) launch { monitor(address, Transport.WIFI) }
                    }
                }
            }
        }
    }

    fun pair(id: String) = change {
        if (pending != null || id in pairedHosts) return@change
        val link = available().firstOrNull { it.id == id }
        if (link == null) {
            error = "这台电脑已断开，请重新选择"
            return@change
        }
        val token = ByteArray(32).also { SecureRandom().nextBytes(it) }.toByteString().hex()
        if (link.socket.send(request("pair", token, model))) {
            error = null
            pending = Pending(link, token)
        } else {
            error = "发送配对请求失败"
        }
    }

    fun cancelPairing() = change {
        pending?.link?.let(::disconnect)
        error = null
    }

    fun forget(id: String) = change { removePairing(id, null) }

    private suspend fun removePairing(id: String, message: String?) {
        if (id !in pairedHosts) return
        val remaining = (pairedHosts - id).values.map { it.record }
        if (!accessStore("无法移除配对") { store.save(remaining) }) return
        pairedHosts.remove(id)?.source = null
        // Retire both links under the lock so queued frames cannot revoke a later pairing.
        links.filter { it.id == id }.forEach(::disconnect)
        error = message
    }

    fun close() {
        owner.cancel()
    }

    private fun change(action: suspend () -> Unit) {
        owner.launch {
            lock.withLock {
                action()
                publish()
            }
        }
    }

    private fun available() = links.filter { it.id !in pairedHosts }
        .sortedByDescending { it.transport == Transport.USB }
        .distinctBy { it.id }

    private fun publish() {
        dashboard.value = DashboardState(
            hosts = pairedHosts.values.map { it.state },
            candidates = available().map { Candidate(it.id, it.host.name, it.transport) },
            pairing = pending?.pairing,
            error = error ?: pairedHosts.values.firstNotNullOfOrNull { it.error }
        )
    }

    // A WebSocket pong only proves reachability. Five missed one-second samples
    // retire the channel, even if its TCP connection remains up.
    private suspend fun expireStaleLinks() {
        while (currentCoroutineContext().isActive) {
            delay(1_000)
            lock.withLock {
                val stale = links.filter { it.id in pairedHosts && it.stale }
                stale.forEach(::disconnect)
                if (stale.isNotEmpty()) publish()
            }
        }
    }

    private suspend fun monitor(address: InetAddress, transport: Transport) {
        while (currentCoroutineContext().isActive) {
            // Android 8.1 sometimes reports LOST and FOUND within half a second.
            // Discovery controls retries. Only the socket and data stream end a live session.
            if (transport == Transport.WIFI) lock.withLock {
                if (address !in advertised.values) {
                    monitored.remove(address)
                    return
                }
            }
            var link: Link? = null
            try {
                frames(address).collect { frame ->
                    val message = JSONObject(frame.text)
                    if (message.get("v") != PROTOCOL_VERSION) throw JSONException("Unsupported version")
                    val type = message.getString("type")
                    lock.withLock {
                        val current = link
                        if (current == null) {
                            if (type != "hello") throw JSONException("Missing hello")
                            val host = message.readHello(frame.fingerprint)
                            val opened = Link(host, transport, frame.socket)
                            links.add(opened)
                            link = opened
                            // host.id was matched to the actual TLS leaf before looking up a token.
                            pairedHosts[host.id]?.let { opened.socket.send(request("auth", it.record.token, model)) }
                            publish()
                        } else if (current in links) {
                            receive(current, type, message, frame.receivedAtNanos)
                        }
                    }
                }
            } catch (failure: IOException) {
                if (link != null) Log.i("Nook", "$transport disconnected: ${failure.javaClass.simpleName}")
            } catch (failure: JSONException) {
                Log.w("Nook", "Invalid $transport frame")
            } finally {
                link?.let { closed ->
                    withContext(NonCancellable) {
                        lock.withLock {
                            if (closed in links) {
                                disconnect(closed)
                                publish()
                            }
                        }
                    }
                }
            }
            delay(2_500)
        }
    }

    private suspend fun receive(link: Link, type: String, message: JSONObject, receivedAtNanos: Long) {
        when (type) {
            "paired" -> completePairing(link)
            "revoked" -> {
                removePairing(link.id, "${link.host.name} 已取消配对，可重新添加")
                publish()
            }
            "error" -> {
                if (pending?.link === link) {
                    pending = null
                    error = message.getString("message")
                } else {
                    pairedHosts[link.id]?.error = message.getString("message")
                }
                disconnect(link)
                publish()
            }
            "snapshot", "metrics", "sharing", "ai" -> update(link, type, message, receivedAtNanos)
            "screen" -> {
                val host = pairedHosts[link.id] ?: return
                if (host.source !== link || link.stale || receivedAtNanos <= host.sourceSinceNanos) return
                val awake = message.get("awake") as? Boolean ?: throw JSONException("Invalid screen event")
                host.state = host.state.copy(asleep = !awake)
                publish()
                events.emit(host to ScreenEvent(link.id, awake, receivedAtNanos))
            }
            else -> throw JSONException("Unknown message")
        }
    }

    private suspend fun completePairing(link: Link) {
        val pairing = pending?.takeIf { it.link === link } ?: throw JSONException("Unexpected approval")
        pending = null
        val record = PairRecord(link.host, pairing.token)
        if (!accessStore("无法保存配对，请重试") { store.save(pairedHosts.values.map { it.record } + record) }) {
            disconnect(link)
            publish()
            return
        }
        pairedHosts[link.id] = PairedHost(record)
        links.filter { it.id == link.id }.forEach {
            it.receivedAtNanos = SystemClock.elapsedRealtimeNanos()
            if (it !== link) it.socket.send(request("auth", record.token, model))
        }
        error = null
        publish()
    }

    private fun update(link: Link, type: String, message: JSONObject, receivedAtNanos: Long) {
        val host = pairedHosts[link.id] ?: throw JSONException("Unpaired host")
        if (link.stale) throw IOException("Expired channel")
        val previous = link.latest
        val snapshot = message.readState(type, previous)
        if (snapshot.sample !== previous?.sample) {
            if (previous != null && snapshot.sample.at <= previous.sample.at) throw JSONException("Old sample")
            link.receivedAtNanos = receivedAtNanos
        }
        link.latest = snapshot
        if (!link.canTakeOver(host)) return
        if (host.source != null && host.source !== link && link.transport != Transport.USB) return
        selectSource(host, link)
        publish()
    }

    private fun selectSource(host: PairedHost, link: Link?) {
        host.source = link
        if (link == null) {
            // A display event could be missed while both links are down.
            host.state = host.state.copy(
                transport = null, asleep = false, offlineLastAt = host.history.value.lastOrNull()?.at,
            )
            return
        }

        host.error = null
        val snapshot = checkNotNull(link.latest)
        host.sequence = snapshot.seq
        val sample = snapshot.sample
        val previous = host.history.value
        if (previous.lastOrNull()?.at != sample.at) {
            host.history.value = buildList(previous.size + 1) {
                previous.filterTo(this) { it.at > sample.at - 60_000 }
                add(sample)
            }
        }
        host.state = host.state.copy(
            name = snapshot.name,
            transport = link.transport,
            offlineLastAt = null,
            ai = snapshot.ai
        )
    }

    private fun disconnect(link: Link) {
        links.remove(link)
        link.socket.cancel()
        if (pending?.link === link) {
            pending = null
            error = "配对连接中断，请重试"
        }
        val host = pairedHosts[link.id]
        if (host != null && host.source === link) {
            selectSource(host, links.firstOrNull { it.id == link.id && it.canTakeOver(host) })
        }
    }

    private suspend fun accessStore(message: String, action: suspend () -> Unit): Boolean {
        try {
            action()
            return true
        } catch (failure: Exception) {
            if (failure !is GeneralSecurityException && failure !is ProviderException && failure !is IOException &&
                failure !is JSONException && failure !is IllegalArgumentException
            ) throw failure
            Log.e("Nook", "$message (${failure.javaClass.simpleName})")
            error = message
            publish()
            return false
        }
    }
}
