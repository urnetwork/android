package com.bringyour.network.ui.burner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme

/**
 * A Burner screen that is not built yet, as ui/shell/ComingScreen.kt draws an
 * area: its name, which address or category it is for, that it is coming, and
 * one line on what it will do. Nothing on it looks like data or like a
 * control that should work. [built] draws, under that line, a part of the
 * screen that is built (B10's In your own cloud).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BurnerComingScreen(
    route: BurnerRoute,
    onBack: () -> Unit,
    built: @Composable ColumnScope.() -> Unit = {},
) {
    // a screen that is built draws itself
    val coming = burnerComing(route) ?: return
    val subject = when (route) {
        is BurnerRoute.Search -> route.address
        is BurnerRoute.Group -> route.address
        is BurnerRoute.Category -> route.label
        else -> ""
    }
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(stringResource(id = coming.titleId), style = TopBarTitleTextStyle)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .background(PageBackground)
                .tabletReadableColumn()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            if (subject.isNotEmpty()) {
                Text(
                    subject,
                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
            Text(
                stringResource(id = R.string.coming_soon),
                style = MaterialTheme.typography.labelLarge,
                color = Pink,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(id = coming.lineId),
                style = MaterialTheme.typography.bodyLarge,
                color = TextMuted,
            )
            built()
        }
    }
}

@Preview
@Composable
private fun BurnerComingGroupPreview() {
    URNetworkTheme {
        BurnerComingScreen(route = BurnerRoute.Group("family@net.example"), onBack = {})
    }
}

@Preview
@Composable
private fun BurnerComingSearchPreview() {
    URNetworkTheme {
        BurnerComingScreen(route = BurnerRoute.Search("sam@net.example"), onBack = {})
    }
}
