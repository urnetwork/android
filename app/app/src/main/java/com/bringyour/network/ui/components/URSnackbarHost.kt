package com.bringyour.network.ui.components

import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bringyour.network.ui.theme.floatingEdge

/**
 * The app's one snack bar: Material's, in the theme's inverse colors (in the
 * light theme ink with the raised neutral's text, 15.9:1), with the light
 * theme's floating edge (light theme review, 2026-12-07).
 */
@Composable
fun URSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        val shape = SnackbarDefaults.shape
        Snackbar(
            snackbarData = data,
            modifier = Modifier.floatingEdge(shape),
            shape = shape,
        )
    }
}
