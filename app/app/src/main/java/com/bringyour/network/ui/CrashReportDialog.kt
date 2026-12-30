package com.bringyour.network.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URTextButton

/**
 * After a crash, over the main screen: whether to send its report
 * (CrashReports.kt). Back and a tap outside are Don't send.
 */
@Composable
fun CrashReportDialog() {
    val prompt = (LocalContext.current.applicationContext as? MainApplication)?.crashReportPrompt ?: return
    LaunchedEffect(prompt) {
        prompt.screenShown()
    }
    val showPrompt by prompt.showPrompt.collectAsState()
    if (showPrompt) {
        FoldSafeAlertDialog(
            onDismissRequest = { prompt.dontSend() },
            text = { Text(stringResource(id = R.string.crash_report_prompt)) },
            confirmButton = {
                URTextButton(onClick = { prompt.send() }) {
                    Text(stringResource(id = R.string.send))
                }
            },
            dismissButton = {
                URTextButton(onClick = { prompt.dontSend() }) {
                    Text(stringResource(id = R.string.dont_send))
                }
            },
        )
    }
}
