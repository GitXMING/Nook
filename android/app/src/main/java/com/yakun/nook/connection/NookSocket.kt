package com.yakun.nook.connection

import android.os.SystemClock
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.security.GeneralSecurityException
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

// A self-signed certificate only opens discovery. Authorization requires the exact
// leaf fingerprint approved during pairing, regardless of IP, name or transport.
private object NookIdentity : X509TrustManager {
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
        throw CertificateException("Client certificates are not supported")
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        val leaf = chain.singleOrNull() ?: throw CertificateException("Expected one certificate")
        leaf.checkValidity()
        try {
            leaf.verify(leaf.publicKey)
        } catch (error: GeneralSecurityException) {
            throw CertificateException("Invalid Nook certificate", error)
        }
    }
}

private val request = Request.Builder().url("wss://nook.local:$PORT/").build()
private val client by lazy {
    val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(NookIdentity), null) }
    OkHttpClient.Builder()
        .sslSocketFactory(tls.socketFactory, NookIdentity)
        .connectTimeout(4, TimeUnit.SECONDS)
        .pingInterval(5, TimeUnit.SECONDS)
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false)
        .build()
}

internal class Frame(val socket: WebSocket, val fingerprint: String, val text: String) {
    val receivedAtNanos = SystemClock.elapsedRealtimeNanos()
}

internal fun frames(address: InetAddress): Flow<Frame> = callbackFlow {
    lateinit var fingerprint: String
    val endpoint = client.newBuilder()
        .dns(object : Dns {
            override fun lookup(hostname: String) = listOf(address)
        })
        .hostnameVerifier { host, session ->
            val valid = client.hostnameVerifier.verify(host, session)
            if (valid) fingerprint = session.peerCertificates.first().encoded.toByteString().sha256().hex()
            valid
        }
        .build()
    val socket = endpoint.newWebSocket(request, object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!trySend(Frame(webSocket, fingerprint, text)).isSuccess) {
                close(IOException("Nook receive queue full"))
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            close(IOException("Expected a text frame"))
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, null)
            close()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            close(t)
        }
    })
    awaitClose { socket.cancel() }
}
