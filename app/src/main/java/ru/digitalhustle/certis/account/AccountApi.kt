package ru.digitalhustle.certis.account

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import ru.digitalhustle.certis.BuildConfig
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class Profile(
    val id: UUID,
    val details: ProfileDetails,
    val hasPhoto: Boolean,
)

internal data class ProfileDetails(
    val name: String = "",
    val surname: String = "",
    val dateOfBirth: String = "",
    val currency: String = "RUB",
)

internal class HttpFailure(val status: Int) : IOException("HTTP $status")
internal class SessionExpired : IOException()

internal class AccountApi(context: Context) {
    private val origin = BuildConfig.CERTIS_API_ORIGIN.toHttpUrl()
    private val cookies = SessionCookies(context, origin)
    private val client = OkHttpClient.Builder()
        .cookieJar(cookies)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    fun hasSession() = cookies.hasSession()

    fun register(email: String, password: String, confirmation: String) {
        call("POST", "$AUTH/registration", credentials(email, password)
            .put("passwordConfirmation", confirmation).body())
    }

    fun login(email: String, password: String) {
        call("POST", AUTH, credentials(email, password).body())
        if (!cookies.hasSession()) throw IOException("Login returned no session cookies")
    }

    fun logout() {
        try {
            call("POST", "$AUTH/logout")
        } catch (failure: HttpFailure) {
            if (failure.status != 401) throw failure
        }
        cookies.clear()
    }

    fun profile(): Profile? = try {
        authorized { call("GET", "$PROFILES/me", read = ::readProfile) }
    } catch (failure: HttpFailure) {
        if (failure.status == 404) null else throw failure
    }

    fun saveProfile(id: UUID?, details: ProfileDetails): Profile {
        val payload = JSONObject()
            .put("name", details.name)
            .put("surname", details.surname)
            .put("dateOfBirth", details.dateOfBirth)
            .put("preferredCurrency", details.currency)
            .body()
        return authorized {
            if (id == null) call("POST", PROFILES, payload, ::readProfile)
            else call("PUT", "$PROFILES/$id", payload, ::readProfile)
        }
    }

    fun photo(id: UUID): ByteArray = authorized {
        call("GET", "$PROFILES/$id/photo") { response ->
            val source = response.body?.source() ?: throw IOException("Empty photo")
            if (source.request(MAX_PHOTO_BYTES + 1L)) throw IOException("Photo exceeds size limit")
            source.readByteArray()
        }
    }

    fun savePhoto(profile: Profile, bytes: ByteArray, mime: String) {
        val extension = if (mime == "image/png") "png" else "jpg"
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("photo", "avatar.$extension", bytes.toRequestBody(mime.toMediaType()))
            .build()
        authorized { call(if (profile.hasPhoto) "PUT" else "POST", "$PROFILES/${profile.id}/photo", body) }
    }

    fun deletePhoto(id: UUID) = authorized { call("DELETE", "$PROFILES/$id/photo") }

    // AccountViewModel serializes calls, including refresh token rotation.
    private inline fun <T> authorized(request: () -> T): T {
        try {
            return request()
        } catch (failure: HttpFailure) {
            if (failure.status != 401) throw failure
        }
        try {
            call("POST", "$AUTH/tokens")
            return request()
        } catch (failure: HttpFailure) {
            if (failure.status != 401) throw failure
            cookies.clear()
            throw SessionExpired()
        }
    }

    private fun call(method: String, path: String, body: RequestBody? = null) =
        call(method, path, body) { }

    private fun <T> call(method: String, path: String, body: RequestBody? = null, read: (Response) -> T): T {
        val url = origin.newBuilder().encodedPath(path).build()
        val request = Request.Builder()
            .url(url)
            .header("Accept", if (method == "GET" && path.endsWith("/photo")) "image/*" else "application/json")
            .method(method, body ?: if (method == "POST") EmptyBody else null)
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw HttpFailure(response.code)
            read(response)
        }
    }

    private fun readProfile(response: Response): Profile {
        val json = JSONObject(response.body?.string() ?: throw IOException("Empty profile"))
        return Profile(
            id = UUID.fromString(json.getString("id")),
            details = ProfileDetails(
                name = json.getString("name"),
                surname = json.getString("surname"),
                dateOfBirth = json.getString("dateOfBirth"),
                currency = json.getString("preferredCurrency"),
            ),
            hasPhoto = json.optString("photoUrl").isNotBlank(),
        )
    }

    private fun credentials(email: String, password: String) =
        JSONObject().put("email", email).put("password", password)

    private fun JSONObject.body() = toString().toRequestBody(Json)

    companion object {
        const val MAX_PHOTO_BYTES = 5 * 1024 * 1024
        private const val AUTH = "/api/v1/auth"
        private const val PROFILES = "/api/v1/profiles"
        private val EmptyBody = ByteArray(0).toRequestBody()
        private val Json = "application/json; charset=utf-8".toMediaType()
    }
}
