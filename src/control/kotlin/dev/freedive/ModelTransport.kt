package dev.freedive

import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import okhttp3.Call
import okhttp3.Connection
import okhttp3.ConnectionPool
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink

// OkHttp can otherwise replay POSTs on a 503 with Retry-After: 0.
internal fun RequestBody.oneShot(beforeWrite: () -> Unit = {}): RequestBody = object : RequestBody() {
    override fun contentType() = this@oneShot.contentType()
    override fun contentLength() = this@oneShot.contentLength()
    override fun isOneShot() = true
    override fun writeTo(sink: BufferedSink) {
        beforeWrite()
        this@oneShot.writeTo(sink)
    }
}

private object NetworkTiming : EventListener() {
    override fun connectionAcquired(call: Call, connection: Connection) = PipTiming.mark("connection_acquired")
    override fun requestBodyEnd(call: Call, byteCount: Long) = PipTiming.mark("request_sent")
}

// A selection owns its warm connections and all requests that can still use them.
internal class ModelTransport(private var client: OkHttpClient? = null) : AutoCloseable {
    private var phone: GenerativeModel? = null
    private val active = mutableSetOf<PlannerClient>()
    private var closed = false

    @Synchronized
    fun begin(turn: PlannerClient): Boolean = !closed && active.add(turn)

    @Synchronized
    fun end(turn: PlannerClient) {
        active.remove(turn)
    }

    @Synchronized
    fun call(request: Request, provider: ModelProvider): Call {
        if (closed) throw ProviderFailure(PlannerError.CANCELLED)
        val googleKey = request.header("x-goog-api-key") != null
        if (googleKey) {
            require(provider == ModelProvider.GEMINI && request.url.isHttps &&
                request.url.host == GeminiLive.HOST && request.url.port == 443 && request.header("Authorization") == null)
        }
        val http = client ?: OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            // The turn deadline covers the entire stream, including token refresh.
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .apply {
                if (BuildConfig.DEBUG) eventListener(NetworkTiming)
                if (!request.url.isHttps) proxy(Proxy.NO_PROXY)
                if (!request.url.isHttps || provider == ModelProvider.CUSTOM) {
                    // Some model servers retire idle sockets after five seconds.
                    connectionPool(ConnectionPool(2, 3, TimeUnit.SECONDS))
                }
            }
            .build().also { client = it }
        // An injected client must not forward Google's custom key header through a redirect.
        if (googleKey && http.followRedirects) {
            return http.newBuilder().followRedirects(false).build().newCall(request)
        }
        return http.newCall(request)
    }

    @Synchronized
    fun phone(): GenerativeModel {
        if (closed) throw ProviderFailure(PlannerError.CANCELLED)
        return phone ?: Generation.getClient().also { phone = it }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        active.toList().forEach(PlannerClient::cancel)
        active.clear()
        val pool = client?.connectionPool
        val device = phone
        client = null
        phone = null
        // Closing an idle TLS socket may write to the network.
        if (pool != null || device != null) Dispatchers.IO.asExecutor().execute {
            pool?.evictAll()
            device?.close()
        }
    }
}
