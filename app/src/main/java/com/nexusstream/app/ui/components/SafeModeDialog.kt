package com.nexusstream.app.ui.components

import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.nexusstream.app.data.CrashReporter
import com.nexusstream.app.data.UpdateChecker
import kotlinx.coroutines.launch

/**
 * Shown once after the app crashed twice in a row right after starting (often a broken update):
 * says caches were cleared, and offers the newest release, which may already carry the fix.
 * Deliberately plain Material, so it does not depend on the app's own theme code.
 */
@Composable
fun SafeModeDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val versionName = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("yt-mini restarted in safe mode") },
        text = {
            Text(
                (status ?: "The app closed unexpectedly twice right after starting, so it cleared its caches " +
                    "and started fresh. Your library, downloads and settings are kept. " +
                    "If it keeps happening, a newer version may fix it.")
            )
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                status = "Checking for a newer version..."
                scope.launch {
                    val latest = UpdateChecker.fetchLatest().getOrNull()
                    when {
                        latest == null -> {
                            status = "Couldn't reach GitHub. Try again from Settings > Check for updates."
                            busy = false
                        }
                        !UpdateChecker.isNewer(versionName, latest.tag) -> {
                            status = "You already have the newest version ($versionName). " +
                                "You can share the crash report from Settings."
                            busy = false
                        }
                        !UpdateChecker.ensureInstallAllowed(context) -> {
                            status = "Allow yt-mini to install apps, then tap Update again."
                            busy = false
                        }
                        else -> {
                            val result = UpdateChecker.downloadAndInstall(context, latest) { p ->
                                status = "Downloading ${latest.tag}... ${(p * 100).toInt()}%"
                            }
                            status = result.fold(
                                onSuccess = { "Follow Android's installer to finish the update." },
                                onFailure = { FriendlyError.orFallback(it, "Couldn't download the update") }
                            )
                            busy = false
                        }
                    }
                }
            }) { Text("Update") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = {
                val report = CrashReporter.lastReport(context)
                if (report != null) {
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report),
                                "Share crash report"
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                onDismiss()
            }) { Text(if (CrashReporter.lastReport(context) != null) "Share report" else "OK") }
        }
    )
}
