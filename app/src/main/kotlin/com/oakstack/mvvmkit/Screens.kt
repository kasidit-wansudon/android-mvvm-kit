package com.oakstack.mvvmkit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oakstack.mvvmkit.domain.Fault
import com.oakstack.mvvmkit.domain.Field
import com.oakstack.mvvmkit.domain.Problem
import com.oakstack.mvvmkit.domain.Theme
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.toJavaInstant

@Composable
fun LoginScreen(endedByServer: Boolean, model: LoginViewModel = hiltViewModel()) {
    val email by model.email.collectAsStateWithLifecycle()
    val password by model.password.collectAsStateWithLifecycle()
    val request by model.request.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        when {
            request.problem != null -> ProblemText(request.problem)
            endedByServer -> Text(stringResource(R.string.signed_out_by_server))
        }
        Input(R.string.email, email, request.problem, Field.Email, KeyboardType.Email, onChange = model::setEmail)
        Input(
            R.string.password, password, request.problem, Field.Password, KeyboardType.Password,
            onDone = model::submit, onChange = { model.password.value = it },
        )
        Button(model::submit, Modifier.widthIn(max = 480.dp).fillMaxWidth(), enabled = !request.running) {
            Text(stringResource(R.string.sign_in))
        }
        if (request.running) LinearProgressIndicator()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(onEdit: () -> Unit, model: ProfileViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.profile)) },
                actions = { TextButton(model::signOut) { Text(stringResource(R.string.sign_out)) } },
            )
        },
    ) { insets ->
        PullToRefreshBox(state.refresh.running, model::refresh, Modifier.padding(insets).fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(8.dp)) {
                when (val problem = state.refresh.problem) {
                    Problem.Offline -> Text(stringResource(R.string.problem_offline_profile), color = MaterialTheme.colorScheme.error)
                    else -> ProblemText(problem)
                }
                state.user?.let { user ->
                    Text(user.name, style = MaterialTheme.typography.headlineSmall)
                    Text(user.email)
                    Text(user.role, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withZone(ZoneId.systemDefault())
                    Text(
                        stringResource(R.string.member_since, date.format(user.createdAt.toJavaInstant())),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onEdit) { Text(stringResource(R.string.edit)) }
                }
                Text(stringResource(R.string.theme), Modifier.padding(top = 24.dp), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Theme.entries.forEach { choice ->
                        FilterChip(state.theme == choice, { model.setTheme(choice) }, { Text(stringResource(choice.label)) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileScreen(onClose: () -> Unit, model: EditProfileViewModel = hiltViewModel()) {
    val name by model.name.collectAsStateWithLifecycle()
    val email by model.email.collectAsStateWithLifecycle()
    val request by model.request.collectAsStateWithLifecycle()
    LaunchedEffect(request.done) { if (request.done) onClose() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.edit_title)) },
                navigationIcon = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
                actions = {
                    TextButton(model::submit, enabled = name != null && !request.running) { Text(stringResource(R.string.save)) }
                },
            )
        },
    ) { insets ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(insets).imePadding().padding(16.dp),
            Arrangement.spacedBy(8.dp),
        ) {
            ProblemText(request.problem)
            Input(R.string.name, name.orEmpty(), request.problem, Field.Name, onChange = model::setName)
            Input(
                R.string.email, email.orEmpty(), request.problem, Field.Email, KeyboardType.Email,
                onDone = model::submit, onChange = model::setEmail,
            )
            if (request.running) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

/** A text field that shows its part of the [problem] below itself. */
@Composable
private fun Input(
    label: Int, value: String, problem: Problem?, field: Field, keyboard: KeyboardType = KeyboardType.Text,
    onDone: (() -> Unit)? = null, onChange: (String) -> Unit,
) {
    val fault = (problem as? Problem.Invalid)?.fields?.get(field)
    OutlinedTextField(
        value, onChange, Modifier.widthIn(max = 480.dp).fillMaxWidth(),
        label = { Text(stringResource(label)) },
        supportingText = fault?.let { { Text(stringResource(it.label)) } },
        isError = fault != null,
        visualTransformation = if (field == Field.Password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = onDone?.let { { it() } }),
        singleLine = true,
    )
}

/** What concerns the whole screen. The faults of single fields are shown by [Input]. */
@Composable
private fun ProblemText(problem: Problem?) {
    val text = when (problem) {
        null, Problem.SessionEnded, is Problem.Invalid -> return
        Problem.Offline -> stringResource(R.string.problem_offline)
        Problem.WrongCredentials -> stringResource(R.string.problem_credentials)
        is Problem.Server -> stringResource(R.string.problem_server, problem.status)
    }
    Text(text, color = MaterialTheme.colorScheme.error)
}

private val Fault.label
    get() = when (this) {
        Fault.Missing -> R.string.fault_missing
        Fault.Malformed -> R.string.fault_malformed
        Fault.Taken -> R.string.fault_taken
    }

private val Theme.label
    get() = when (this) {
        Theme.System -> R.string.theme_system
        Theme.Light -> R.string.theme_light
        Theme.Dark -> R.string.theme_dark
    }
