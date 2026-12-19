package de.sprobst.laermwerk.ui.permissions

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/** Permissions the app asks for at runtime, with the API level from which each one exists. */
enum class AppPermission(val manifestName: String, val minSdk: Int, val explanation: String) {
    RecordAudio(
        Manifest.permission.RECORD_AUDIO, 1,
        "Laermwerk braucht den Zugriff auf das Mikrofon, um den Schallpegel zu messen. " +
            "Die Aufnahme wird nicht gespeichert.",
    ),
    PostNotifications(
        Manifest.permission.POST_NOTIFICATIONS, Build.VERSION_CODES.TIRAMISU,
        "Waehrend einer Messung zeigt Laermwerk eine Benachrichtigung an, damit die Messung " +
            "auch bei ausgeschaltetem Bildschirm weiterlaeuft.",
    ),
    LocalNetwork(
        "android.permission.ACCESS_LOCAL_NETWORK", 37,
        "Fuer die Verbindung zu Home Assistant im lokalen Netzwerk braucht Laermwerk den " +
            "Zugriff auf Geraete im lokalen Netz.",
    ),
    ;

    /** True if the permission exists (and must be requested) on the running device. */
    fun isApplicable(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= minSdk
}

/** UI state of the gate for one permission. */
enum class GateState { Granted, NeedsRationale, PermanentlyDenied }

/**
 * Stateless explanation UI. [permanentlyDenied] switches the action from "request" to
 * "open app settings".
 */
@Composable
fun PermissionExplanation(
    permission: AppPermission,
    permanentlyDenied: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(permission.explanation)
        if (permanentlyDenied) {
            Text("Die Berechtigung wurde dauerhaft abgelehnt. Bitte in den App-Einstellungen aktivieren.")
            Button(onClick = onOpenSettings) { Text("App-Einstellungen oeffnen") }
        } else {
            Button(onClick = onRequest) { Text("Berechtigung erteilen") }
        }
    }
}

/**
 * Shows [content] once [permission] is granted (or not applicable on this API level), otherwise an
 * explanation with a request button. After a denial that the system will no longer prompt for,
 * the button leads to the app settings instead.
 */
@Composable
fun PermissionGate(
    permission: AppPermission,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    if (!permission.isApplicable()) {
        content()
        return
    }
    var granted by remember { mutableStateOf(isGranted(context, permission)) }
    var requestedOnce by remember { mutableStateOf(false) }
    var permanentlyDenied by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        requestedOnce = true
        val activity = context.findActivity()
        permanentlyDenied = !ok && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission.manifestName)
    }

    if (granted) {
        content()
    } else {
        PermissionExplanation(
            permission = permission,
            permanentlyDenied = requestedOnce && permanentlyDenied,
            onRequest = { launcher.launch(permission.manifestName) },
            onOpenSettings = { context.startActivity(appSettingsIntent(context)) },
            modifier = modifier,
        )
    }
}

fun isGranted(context: Context, permission: AppPermission): Boolean =
    !permission.isApplicable() ||
        ContextCompat.checkSelfPermission(context, permission.manifestName) == PackageManager.PERMISSION_GRANTED

fun appSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
