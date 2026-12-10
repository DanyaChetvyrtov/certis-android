package ru.digitalhustle.certis.account

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Patterns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.network.CertisClient
import ru.digitalhustle.certis.network.HttpFailure
import ru.digitalhustle.certis.network.SessionExpired
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class AccountStatus { Checking, Guest, Reconnect, SignedIn }

internal data class AccountState(
    val status: AccountStatus = AccountStatus.Checking,
    val profile: Profile? = null,
    val photo: Bitmap? = null,
    val busy: Boolean = false,
    val message: Int? = null,
    val registered: Boolean = false,
)

internal class AccountViewModel(application: Application) : AndroidViewModel(application) {
    val client = CertisClient(application)
    private val api = AccountApi(client)
    private val resolver = application.contentResolver
    private val mutableState = MutableStateFlow(AccountState())
    val state = mutableState.asStateFlow()

    init {
        reconnect()
    }

    fun reconnect() = runRequest {
        mutableState.value = AccountState(status = AccountStatus.Reconnect, busy = true)
        loadAccount()
    }

    fun login(email: String, password: String) {
        if (!validCredentials(email, password)) return showMessage(R.string.auth_invalid_details)
        runRequest {
            withContext(Dispatchers.IO) { api.login(email.trim(), password) }
            mutableState.value = AccountState(status = AccountStatus.Reconnect, busy = true)
            loadAccount()
        }
    }

    fun register(email: String, password: String, confirmation: String) {
        if (!validCredentials(email, password)) return showMessage(R.string.auth_invalid_details)
        if (password != confirmation) return showMessage(R.string.auth_password_mismatch)
        runRequest {
            withContext(Dispatchers.IO) { api.register(email.trim(), password, confirmation) }
            mutableState.update { it.copy(registered = true, message = R.string.auth_registered) }
        }
    }

    fun clearMessage() {
        mutableState.update { it.copy(message = null, registered = false) }
    }

    fun logout() = runRequest {
        withContext(Dispatchers.IO) { client.logout() }
        mutableState.value = AccountState(status = AccountStatus.Guest)
    }

    fun saveProfile(details: ProfileDetails) {
        val normalized = details.copy(name = details.name.trim(), surname = details.surname.trim())
        if (!validProfile(normalized)) return showMessage(R.string.profile_invalid_details)
        runRequest {
            val current = mutableState.value.profile
            val saved = withContext(Dispatchers.IO) { api.saveProfile(current?.id, normalized) }
            mutableState.update { it.copy(profile = saved, message = R.string.profile_saved) }
        }
    }

    fun changePhoto(uri: Uri) = runRequest {
        val profile = mutableState.value.profile ?: return@runRequest
        val photo = withContext(Dispatchers.IO) {
            val bytes = readSelectedPhoto(uri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val mime = bounds.outMimeType
            if (mime != "image/jpeg" && mime != "image/png") throw InvalidPhoto()
            api.savePhoto(profile, bytes, mime)
            decodePhoto(bytes)
        }
        mutableState.update { it.copy(profile = profile.copy(hasPhoto = true), photo = photo) }
    }

    fun deletePhoto() = runRequest {
        val profile = mutableState.value.profile ?: return@runRequest
        withContext(Dispatchers.IO) { api.deletePhoto(profile.id) }
        mutableState.update { it.copy(profile = profile.copy(hasPhoto = false), photo = null) }
    }

    fun onSessionExpired() {
        mutableState.value = AccountState(
            status = AccountStatus.Guest,
            message = R.string.auth_expired,
        )
    }

    private suspend fun loadAccount() {
        val account = withContext(Dispatchers.IO) {
            if (!client.hasSession()) return@withContext AccountState(status = AccountStatus.Guest)
            val profile = api.profile()
            val photo = if (profile?.hasPhoto == true) {
                try {
                    decodePhoto(api.photo(profile.id))
                } catch (expired: SessionExpired) {
                    throw expired
                } catch (_: IOException) {
                    null
                }
            } else null
            AccountState(status = AccountStatus.SignedIn, profile = profile, photo = photo)
        }
        mutableState.value = account
    }

    private fun runRequest(action: suspend () -> Unit) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, message = null, registered = false) }
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SessionExpired) {
                onSessionExpired()
            } catch (failure: HttpFailure) {
                showMessage(when (failure.status) {
                    400, 422 -> R.string.account_invalid_request
                    401 -> R.string.auth_wrong_credentials
                    409 -> R.string.account_conflict
                    413, 415 -> R.string.profile_invalid_photo
                    429 -> R.string.account_rate_limit
                    else -> R.string.account_request_error
                })
            } catch (_: InvalidPhoto) {
                showMessage(R.string.profile_invalid_photo)
            } catch (_: Exception) {
                showMessage(R.string.account_request_error)
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private fun showMessage(message: Int) {
        mutableState.update { it.copy(message = message) }
    }

    private fun validCredentials(email: String, password: String): Boolean =
        Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() && password.isNotBlank()

    private fun validProfile(details: ProfileDetails): Boolean {
        if (details.name.length !in 1..100 || details.surname.length !in 1..100) return false
        if (!Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(details.dateOfBirth)) return false
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        val date = runCatching { format.parse(details.dateOfBirth) }.getOrNull()
        return date != null && details.dateOfBirth < format.format(Date())
    }

    private fun readSelectedPhoto(uri: Uri): ByteArray =
        resolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > AccountApi.MAX_PHOTO_BYTES) throw InvalidPhoto()
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: throw InvalidPhoto()

    private fun decodePhoto(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth < 1 || options.outHeight < 1) return null
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 512) {
            options.inSampleSize *= 2
        }
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private class InvalidPhoto : IOException()
}
