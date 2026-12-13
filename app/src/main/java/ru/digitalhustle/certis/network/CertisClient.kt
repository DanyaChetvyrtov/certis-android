package ru.digitalhustle.certis.network

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import ru.digitalhustle.certis.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class HttpFailure(val status: Int) : IOException("HTTP $status")
internal class SessionExpired : IOException()

internal class CertisClient(context: Context) {
    private val origin = BuildConfig.CERTIS_API_ORIGIN.toHttpUrl()
    private val cookies = SessionCookies(context, origin)
    private val client = OkHttpClient.Builder()
        .cookieJar(cookies)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    fun hasSession(): Boolean = cookies.hasSession()

    @Synchronized
    fun logout() {
        try {
            execute("POST", "$AUTH_PATH/logout", authenticated = false)
        } catch (failure: HttpFailure) {
            if (failure.status != 401) throw failure
        }
        cookies.clear()
    }

    fun execute(
        method: String,
        path: String,
        body: RequestBody? = null,
        authenticated: Boolean = true,
    ) = execute(method, path, body, authenticated = authenticated) { }

    // Keep requests, token rotation, and logout ordered across feature screens.
    @Synchronized
    fun <T> execute(
        method: String,
        path: String,
        body: RequestBody? = null,
        query: Map<String, String> = emptyMap(),
        authenticated: Boolean = true,
        accept: String = "application/json",
        headers: Map<String, String> = emptyMap(),
        read: (Response) -> T,
    ): T {
        val urlBuilder = origin.newBuilder().encodedPath(path)
        query.forEach { (name, value) -> urlBuilder.addQueryParameter(name, value) }
        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("Accept", accept)
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .method(method, body ?: if (method == "POST") EmptyBody else null)
            .build()

        try {
            return send(request, read)
        } catch (failure: HttpFailure) {
            if (failure.status != 401 || !authenticated) throw failure
        }

        try {
            execute("POST", "$AUTH_PATH/tokens", authenticated = false)
            return send(request, read)
        } catch (failure: HttpFailure) {
            if (failure.status != 401) throw failure
            cookies.clear()
            throw SessionExpired()
        }
    }

    private fun <T> send(request: Request, read: (Response) -> T): T =
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw HttpFailure(response.code)
            read(response)
        }

    private companion object {
        val EmptyBody = ByteArray(0).toRequestBody()
    }
}

internal const val AUTH_PATH = "/api/v1/auth"
private val Json = "application/json; charset=utf-8".toMediaType()

internal fun JSONObject.toJsonBody(): RequestBody = toString().toJsonBody()

internal fun String.toJsonBody(): RequestBody = toRequestBody(Json)

internal fun Response.readJson(): JSONObject =
    JSONObject(body?.string() ?: throw IOException("Empty response"))
