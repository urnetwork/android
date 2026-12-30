package com.bringyour.network.ui.components.overlays

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.InkOnBright

@Composable
fun OverlayContent(
    backgroundColor: Color,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                // the card's width in a wide window, a phone's full width
                .widthIn(max = 512.dp)
                .fillMaxWidth()
                // a short window (landscape, a cover screen, half a split)
                // scrolls the card instead of cutting it off
                .verticalScroll(rememberScrollState())
                .background(
                    backgroundColor,
                    shape = KitShape.group
                )
                .padding(KitSpace.xl)
        ) {

            Icon(
                painter = painterResource(id = R.drawable.globe_filled),
                contentDescription = null,
                tint = InkOnBright
            )

            Spacer(modifier = Modifier.height(KitSpace.xl))

            content()
        }
    }
}