package ru.digitalhustle.certis.account

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ru.digitalhustle.certis.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
internal fun AccountScreen(state: AccountState, model: AccountViewModel, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (state.status) {
                AccountStatus.Checking -> CircularProgressIndicator()
                AccountStatus.Guest -> CredentialsForm(state, model)
                AccountStatus.Reconnect -> {
                    AccountHeading(R.string.auth_restore)
                    RequestFeedback(state)
                    OutlinedButton(onClick = model::reconnect, enabled = !state.busy) {
                        Text(stringResource(R.string.account_retry))
                    }
                    TextButton(onClick = model::logout, enabled = !state.busy) {
                        Text(stringResource(R.string.auth_logout))
                    }
                }
                AccountStatus.SignedIn -> ProfileContent(state, model)
            }
        }
    }
}

@Composable
private fun CredentialsForm(state: AccountState, model: AccountViewModel) {
    var registration by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    fun switchMode(register: Boolean) {
        registration = register
        password = ""
        confirmation = ""
    }
    LaunchedEffect(state.registered) {
        if (state.registered) switchMode(false)
    }
    BackHandler(enabled = registration && !state.busy) {
        switchMode(false)
        model.clearMessage()
    }
    AccountHeading(if (registration) R.string.auth_create_account else R.string.sign_in)
    OutlinedTextField(
        value = email, onValueChange = { email = it }, singleLine = true,
        label = { Text(stringResource(R.string.auth_email)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        enabled = !state.busy, modifier = Modifier.fillMaxWidth(),
    )
    PasswordField(password, { password = it }, R.string.auth_password, !state.busy)
    if (registration) {
        PasswordField(confirmation, { confirmation = it }, R.string.auth_confirmation, !state.busy)
    }
    RequestFeedback(state)
    Button(
        onClick = {
            if (registration) model.register(email, password, confirmation)
            else model.login(email, password)
        },
        enabled = !state.busy && email.isNotBlank() && password.isNotBlank() &&
            (!registration || confirmation.isNotBlank()),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(if (registration) R.string.auth_create_account else R.string.sign_in))
    }
    TextButton(onClick = {
        switchMode(!registration)
        model.clearMessage()
    }, enabled = !state.busy) {
        Text(stringResource(if (registration) R.string.sign_in else R.string.auth_create_account))
    }
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: Int, enabled: Boolean) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        label = { Text(stringResource(label)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = PasswordVisualTransformation(),
        enabled = enabled, modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ProfileContent(state: AccountState, model: AccountViewModel) {
    val profile = state.profile
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.changePhoto(uri)
    }
    LaunchedEffect(state.message) {
        if (state.message == R.string.profile_saved) editing = false
    }
    AccountHeading(R.string.profile)
    RequestFeedback(state)
    if (editing || profile == null) {
        ProfileForm(profile?.details ?: ProfileDetails(), state.busy, model::saveProfile)
        if (profile != null) {
            TextButton(onClick = { editing = false; model.clearMessage() }, enabled = !state.busy) {
                Text(stringResource(R.string.account_cancel))
            }
        }
    } else {
        state.photo?.let { bitmap ->
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.profile_photo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(88.dp).clip(CircleShape),
            )
        }
        Text("${profile.details.name} ${profile.details.surname}", style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.profile_birth_summary, profile.details.dateOfBirth))
        Text(stringResource(R.string.profile_currency_summary, profile.details.currency))
        Button(onClick = { editing = true; model.clearMessage() }, enabled = !state.busy) {
            Text(stringResource(R.string.profile_edit))
        }
        OutlinedButton(
            onClick = { photoPicker.launch(arrayOf("image/jpeg", "image/png")) },
            enabled = !state.busy,
        ) {
            Text(stringResource(if (profile.hasPhoto) R.string.profile_change_photo else R.string.profile_add_photo))
        }
        if (profile.hasPhoto) {
            TextButton(onClick = { confirmRemove = true }, enabled = !state.busy) {
                Text(stringResource(R.string.profile_remove_photo))
            }
        }
    }
    TextButton(onClick = model::logout, enabled = !state.busy) {
        Text(stringResource(R.string.auth_logout))
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.profile_confirm_remove_photo)) },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; model.deletePhoto() }) {
                    Text(stringResource(R.string.account_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) {
                    Text(stringResource(R.string.account_cancel))
                }
            },
        )
    }
}

@Composable
private fun ProfileForm(initial: ProfileDetails, busy: Boolean, onSave: (ProfileDetails) -> Unit) {
    var name by rememberSaveable(initial) { mutableStateOf(initial.name) }
    var surname by rememberSaveable(initial) { mutableStateOf(initial.surname) }
    var birthDate by rememberSaveable(initial) { mutableStateOf(initial.dateOfBirth) }
    var currency by rememberSaveable(initial) { mutableStateOf(initial.currency) }
    val context = LocalContext.current
    OutlinedTextField(
        value = name, onValueChange = { name = it }, singleLine = true,
        label = { Text(stringResource(R.string.profile_given_name)) },
        enabled = !busy, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = surname, onValueChange = { surname = it }, singleLine = true,
        label = { Text(stringResource(R.string.profile_surname)) },
        enabled = !busy, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(
        onClick = {
            val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = Calendar.getInstance().apply {
                add(Calendar.YEAR, -25)
                if (birthDate.isNotEmpty()) time = checkNotNull(format.parse(birthDate))
            }
            DatePickerDialog(context, { _, year, month, day ->
                birthDate = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day)
            }, date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH)).apply {
                datePicker.maxDate = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -1) }.timeInMillis
            }.show()
        },
        enabled = !busy,
    ) {
        Text(if (birthDate.isEmpty()) stringResource(R.string.profile_birth) else
            stringResource(R.string.profile_birth_summary, birthDate))
    }
    Text(stringResource(R.string.profile_currency))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("RUB", "USD", "EUR").forEach { code ->
            FilterChip(selected = code == currency, onClick = { currency = code },
                label = { Text(code) }, enabled = !busy)
        }
    }
    Button(onClick = { onSave(ProfileDetails(name, surname, birthDate, currency)) },
        enabled = !busy && name.isNotBlank() && surname.isNotBlank() && birthDate.isNotEmpty()) {
        Text(stringResource(R.string.profile_save))
    }
}

@Composable
private fun AccountHeading(title: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.headlineLarge,
        modifier = Modifier.semantics { heading() })
}

@Composable
private fun RequestFeedback(state: AccountState) {
    if (state.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    state.message?.let { message ->
        val success = message == R.string.profile_saved || message == R.string.auth_registered
        Text(stringResource(message), color = if (success) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.error)
    }
}
