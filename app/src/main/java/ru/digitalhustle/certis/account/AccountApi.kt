package ru.digitalhustle.certis.account

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import ru.digitalhustle.certis.network.AUTH_PATH
import ru.digitalhustle.certis.network.CertisClient
import ru.digitalhustle.certis.network.HttpFailure
import ru.digitalhustle.certis.network.readJson
import ru.digitalhustle.certis.network.toJsonBody
import java.io.IOException
import java.util.UUID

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

internal class AccountApi(private val client: CertisClient) {
    fun register(email: String, password: String, confirmation: String) {
        val body = credentials(email, password).put("passwordConfirmation", confirmation).toJsonBody()
        client.execute("POST", "$AUTH_PATH/registration", body, authenticated = false)
    }

    fun login(email: String, password: String) {
        val body = credentials(email, password).toJsonBody()
        client.execute("POST", AUTH_PATH, body, authenticated = false)
        if (!client.hasSession()) throw IOException("Login returned no session cookies")
    }

    fun profile(): Profile? = try {
        client.execute("GET", "$PROFILES/me", read = ::readProfile)
    } catch (failure: HttpFailure) {
        if (failure.status == 404) null else throw failure
    }

    fun saveProfile(id: UUID?, details: ProfileDetails): Profile {
        val payload = JSONObject()
            .put("name", details.name)
            .put("surname", details.surname)
            .put("dateOfBirth", details.dateOfBirth)
            .put("preferredCurrency", details.currency)
            .toJsonBody()
        return if (id == null) client.execute("POST", PROFILES, payload, read = ::readProfile)
        else client.execute("PUT", "$PROFILES/$id", payload, read = ::readProfile)
    }

    fun photo(id: UUID): ByteArray =
        client.execute("GET", "$PROFILES/$id/photo", accept = "image/*") { response ->
            val source = response.body?.source() ?: throw IOException("Empty photo")
            if (source.request(MAX_PHOTO_BYTES + 1L)) throw IOException("Photo exceeds size limit")
            source.readByteArray()
        }

    fun savePhoto(profile: Profile, bytes: ByteArray, mime: String) {
        val extension = if (mime == "image/png") "png" else "jpg"
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("photo", "avatar.$extension", bytes.toRequestBody(mime.toMediaType()))
            .build()
        client.execute(if (profile.hasPhoto) "PUT" else "POST", "$PROFILES/${profile.id}/photo", body)
    }

    fun deletePhoto(id: UUID) = client.execute("DELETE", "$PROFILES/$id/photo")

    private fun readProfile(response: Response): Profile {
        val json = response.readJson()
        return Profile(
            id = UUID.fromString(json.getString("id")),
            details = ProfileDetails(
                name = json.getString("name"),
                surname = json.getString("surname"),
                dateOfBirth = json.getString("dateOfBirth"),
                currency = json.getString("preferredCurrency"),
            ),
            hasPhoto = !json.isNull("photoUrl") && json.optString("photoUrl").isNotBlank(),
        )
    }

    private fun credentials(email: String, password: String) =
        JSONObject().put("email", email).put("password", password)

    companion object {
        const val MAX_PHOTO_BYTES = 5 * 1024 * 1024
        private const val PROFILES = "/api/v1/profiles"
    }
}
