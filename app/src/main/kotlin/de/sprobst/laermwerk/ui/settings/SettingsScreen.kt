package de.sprobst.laermwerk.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.Place
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.SecretId
import de.sprobst.laermwerk.data.SecretStore
import de.sprobst.laermwerk.data.SettingsRepository
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.ha.HaConnectionTester
import de.sprobst.laermwerk.ha.HaError
import de.sprobst.laermwerk.ha.HaResult
import de.sprobst.laermwerk.ui.common.HaTexts
import de.sprobst.laermwerk.ui.permissions.AppPermission
import de.sprobst.laermwerk.ui.permissions.isGranted
import kotlinx.coroutines.launch

/** Which secrets are set. The values themselves never enter the UI layer. */
data class SecretsState(val tokenSet: Boolean, val webhookIdSet: Boolean)

/**
 * Stateful entry point: wires [SettingsRepository], [PlaceRepository] and [SecretStore] to [SettingsContent].
 */
@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    placeRepository: PlaceRepository,
    secretStore: SecretStore,
    modifier: Modifier = Modifier,
    /** Null hides the "Verbindung testen" button. */
    haConnectionTester: HaConnectionTester? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Resolved in composable scope (configuration-aware); the coroutine below uses these values.
    val testRunningText = stringResource(R.string.ha_test_running)
    val testNoEntitiesText = stringResource(R.string.ha_test_no_entities)
    val testOkTemplate = stringResource(R.string.ha_test_ok)
    val testFailTemplate = stringResource(R.string.ha_test_fail)
    val haErrorTexts = HaError.entries.associateWith { stringResource(HaTexts.haError(it)) }
    val localNetworkDeniedText = stringResource(R.string.ha_local_network_denied)
    var testLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var testRunning by remember { mutableStateOf(false) }
    var pendingTest by remember { mutableStateOf<AppSettings?>(null) }

    fun runTest(s: AppSettings) {
        val tester = haConnectionTester ?: return
        scope.launch {
            testRunning = true
            testLines = listOf(testRunningText)
            val report = tester.test(s)
            testLines = if (report.isEmpty()) {
                listOf(testNoEntitiesText)
            } else {
                report.map { t ->
                    when (val r = t.result) {
                        is HaResult.Success -> testOkTemplate.format(t.entityId, r.state.state)
                        is HaResult.Failure -> testFailTemplate.format(t.entityId, haErrorTexts.getValue(r.error))
                    }
                }
            }
            testRunning = false
        }
    }

    // ACCESS_LOCAL_NETWORK (API 37+) is requested before the first HA access; denial keeps HA disabled.
    val localNetworkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val s = pendingTest
        pendingTest = null
        if (ok) s?.let(::runTest) else testLines = listOf(localNetworkDeniedText)
    }
    val settings by settingsRepository.observe().collectAsState(initial = AppSettings())
    val places by placeRepository.observeAll().collectAsState(initial = emptyList())
    var secrets by remember { mutableStateOf(SecretsState(tokenSet = false, webhookIdSet = false)) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { secrets = readSecretsState(secretStore) }

    SettingsContent(
        settings = settings,
        secrets = secrets,
        places = places,
        errorMessage = error,
        modifier = modifier,
        testLines = testLines,
        testRunning = testRunning,
        onTestConnection = haConnectionTester?.let {
            { s: AppSettings ->
                if (isGranted(context, AppPermission.LocalNetwork)) {
                    runTest(s)
                } else {
                    pendingTest = s
                    localNetworkLauncher.launch(AppPermission.LocalNetwork.manifestName)
                }
            }
        },
        onSave = { new ->
            scope.launch {
                error = runCatching { settingsRepository.save(new) }
                    .fold(onSuccess = { null }, onFailure = { "Speichern fehlgeschlagen." })
                if (new.haBaseUrl != null && !isGranted(context, AppPermission.LocalNetwork)) {
                    localNetworkLauncher.launch(AppPermission.LocalNetwork.manifestName)
                }
            }
        },
        onSecretSet = { id, value ->
            scope.launch {
                secretStore.set(id, value)
                secrets = readSecretsState(secretStore)
            }
        },
        onSecretClear = { id ->
            scope.launch {
                secretStore.clear(id)
                secrets = readSecretsState(secretStore)
            }
        },
        onPlaceAdd = { name ->
            scope.launch {
                error = runCatching { placeRepository.add(name, sortOrder = places.size) }
                    .fold(onSuccess = { null }, onFailure = { "Ort konnte nicht angelegt werden." })
            }
        },
        onPlaceRename = { place, name ->
            scope.launch {
                error = runCatching { placeRepository.update(place.copy(name = name)) }
                    .fold(onSuccess = { null }, onFailure = { "Ort konnte nicht umbenannt werden." })
            }
        },
        onPlaceDelete = { place ->
            scope.launch {
                error = runCatching { placeRepository.delete(place) }
                    .fold(
                        onSuccess = { null },
                        onFailure = { "Ort wird von Messungen verwendet und kann nicht gelöscht werden." },
                    )
            }
        },
    )
}

private suspend fun readSecretsState(store: SecretStore) = SecretsState(
    tokenSet = store.get(SecretId.HA_TOKEN) != null,
    webhookIdSet = store.get(SecretId.WEBHOOK_ID) != null,
)

/** Editable copy of [AppSettings]; numbers are kept as text until they are validated. */
private data class SettingsForm(
    val haUrl: String,
    val levelEntity: String,
    val relVentEntity: String,
    val bypassEntity: String,
    val indoorTempEntity: String,
    val outdoorTempEntity: String,
    val levelStates: Map<NoiseLevel, String>,
    val durationText: String,
    val countdownText: String,
    val webhookEnabled: Boolean,
) {
    /** Returns the settings, or a German error message for the first invalid input. */
    fun validate(): Pair<AppSettings?, String?> {
        val duration = durationText.trim().toIntOrNull()
        val countdown = countdownText.trim().toIntOrNull()
        val url = haUrl.trim()
        val entities = listOf(levelEntity, relVentEntity, bypassEntity, indoorTempEntity, outdoorTempEntity)
            .map { it.trim() }
        return when {
            duration == null || duration !in AppSettings.DURATION_RANGE_S ->
                null to "Messdauer: ganze Zahl von 30 bis 300 s."
            countdown == null || countdown !in AppSettings.COUNTDOWN_RANGE_S ->
                null to "Countdown: ganze Zahl von 5 bis 30 s."
            url.isNotEmpty() && !(url.startsWith("http://") || url.startsWith("https://")) ->
                null to "HA-URL muss mit http:// oder https:// beginnen."
            entities.any { it.isNotEmpty() && !AppSettings.isValidEntityId(it) } ->
                null to "Entity-ID muss das Format domain.objekt haben (z. B. sensor.laermwerk_stufe)."
            else -> runCatching {
                AppSettings(
                    haBaseUrl = url.ifEmpty { null },
                    levelEntityId = entities[0].ifEmpty { null },
                    relVentEntityId = entities[1].ifEmpty { null },
                    bypassEntityId = entities[2].ifEmpty { null },
                    indoorTempEntityId = entities[3].ifEmpty { null },
                    outdoorTempEntityId = entities[4].ifEmpty { null },
                    levelStates = levelStates.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() },
                    measurementDurationS = duration,
                    countdownS = countdown,
                    webhookEnabled = webhookEnabled,
                )
            }.fold(onSuccess = { it to null }, onFailure = { null to "Eingaben sind ungültig." })
        }
    }

    companion object {
        fun from(s: AppSettings) = SettingsForm(
            haUrl = s.haBaseUrl.orEmpty(),
            levelEntity = s.levelEntityId.orEmpty(),
            relVentEntity = s.relVentEntityId.orEmpty(),
            bypassEntity = s.bypassEntityId.orEmpty(),
            indoorTempEntity = s.indoorTempEntityId.orEmpty(),
            outdoorTempEntity = s.outdoorTempEntityId.orEmpty(),
            levelStates = s.levelStates,
            durationText = s.measurementDurationS.toString(),
            countdownText = s.countdownS.toString(),
            webhookEnabled = s.webhookEnabled,
        )
    }
}

/** Stateless settings UI. Takes no secret values, only whether they are set. */
@Composable
fun SettingsContent(
    settings: AppSettings,
    secrets: SecretsState,
    places: List<Place>,
    onSave: (AppSettings) -> Unit,
    onSecretSet: (SecretId, String) -> Unit,
    onSecretClear: (SecretId) -> Unit,
    onPlaceAdd: (String) -> Unit,
    onPlaceRename: (Place, String) -> Unit,
    onPlaceDelete: (Place) -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    onTestConnection: ((AppSettings) -> Unit)? = null,
    testLines: List<String> = emptyList(),
    testRunning: Boolean = false,
) {
    var form by remember(settings) { mutableStateOf(SettingsForm.from(settings)) }
    val (validSettings, validationError) = form.validate()
    var newPlaceName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<Place?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Einstellungen", style = androidx.compose.material3.MaterialTheme.typography.headlineSmall)

        Text("Home Assistant", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = form.haUrl,
            onValueChange = { form = form.copy(haUrl = it) },
            label = { Text("HA-URL (z. B. http://192.168.1.10:8123)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        SecretRow(
            label = "Long-Lived Access Token",
            isSet = secrets.tokenSet,
            onSet = { onSecretSet(SecretId.HA_TOKEN, it) },
            onClear = { onSecretClear(SecretId.HA_TOKEN) },
        )
        EntityField("Entity: Lärmstufe", form.levelEntity) { form = form.copy(levelEntity = it) }
        EntityField("Entity: rel. Lüftung (%)", form.relVentEntity) { form = form.copy(relVentEntity = it) }
        EntityField("Entity: Bypass", form.bypassEntity) { form = form.copy(bypassEntity = it) }
        EntityField("Entity: Innentemperatur (optional)", form.indoorTempEntity) {
            form = form.copy(indoorTempEntity = it)
        }
        EntityField("Entity: Außentemperatur (optional)", form.outdoorTempEntity) {
            form = form.copy(outdoorTempEntity = it)
        }

        if (onTestConnection != null) {
            OutlinedButton(
                onClick = { validSettings?.let(onTestConnection) },
                enabled = validSettings?.haBaseUrl != null && !testRunning,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.ha_test_button)) }
            testLines.forEach { Text(it) }
        }

        Text("Level-Mapping (HA-Zustand je Stufe)", style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
        NoiseLevel.entries.forEach { level ->
            OutlinedTextField(
                value = form.levelStates[level].orEmpty(),
                onValueChange = { form = form.copy(levelStates = form.levelStates + (level to it)) },
                label = { Text(level.germanLabel()) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HorizontalDivider()
        Text("Messung", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = form.durationText,
            onValueChange = { form = form.copy(durationText = it) },
            label = { Text("Messdauer in s (30–300)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.countdownText,
            onValueChange = { form = form.copy(countdownText = it) },
            label = { Text("Countdown in s (5–30)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Webhook an HA senden", modifier = Modifier.weight(1f))
            Switch(
                checked = form.webhookEnabled,
                onCheckedChange = { form = form.copy(webhookEnabled = it) },
            )
        }
        SecretRow(
            label = "Webhook-ID",
            isSet = secrets.webhookIdSet,
            onSet = { onSecretSet(SecretId.WEBHOOK_ID, it) },
            onClear = { onSecretClear(SecretId.WEBHOOK_ID) },
        )

        val message = validationError ?: errorMessage
        if (message != null) {
            Text(message, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = { validSettings?.let(onSave) },
            enabled = validSettings != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Speichern") }

        HorizontalDivider()
        Text("Orte", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        places.forEach { place ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(place.name, modifier = Modifier.weight(1f))
                TextButton(onClick = { renameTarget = place }) { Text("Umbenennen") }
                TextButton(onClick = { onPlaceDelete(place) }) { Text("Löschen") }
            }
        }
        OutlinedTextField(
            value = newPlaceName,
            onValueChange = { newPlaceName = it },
            label = { Text("Neuer Ort") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = {
                onPlaceAdd(newPlaceName.trim())
                newPlaceName = ""
            },
            enabled = newPlaceName.isNotBlank(),
        ) { Text("Ort hinzufügen") }
    }

    renameTarget?.let { target ->
        var name by remember(target) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Ort umbenennen") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) onPlaceRename(target, name.trim())
                        renameTarget = null
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Speichern") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun EntityField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Masked secret row. Shows only "gesetzt"/"nicht gesetzt"; the new value is typed into a password field
 * that starts empty and is cleared after saving.
 */
@Composable
private fun SecretRow(label: String, isSet: Boolean, onSet: (String) -> Unit, onClear: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                text = if (isSet) "$label: ••••••••  (gesetzt)" else "$label: nicht gesetzt",
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { editing = !editing }) { Text("Ändern") }
            if (isSet) TextButton(onClick = onClear) { Text("Löschen") }
        }
        if (editing) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Neuer Wert") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        onSet(input.trim())
                        input = ""
                        editing = false
                    },
                    enabled = input.isNotBlank(),
                ) { Text("Speichern") }
                TextButton(onClick = { input = ""; editing = false }) { Text("Abbrechen") }
            }
        }
    }
}

private fun NoiseLevel.germanLabel(): String = when (this) {
    NoiseLevel.OFF -> "Stufe Aus"
    NoiseLevel.REDUCED -> "Stufe Reduziert"
    NoiseLevel.NORMAL -> "Stufe Normal"
    NoiseLevel.PARTY -> "Stufe Party"
}
