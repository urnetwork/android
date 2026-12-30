package com.bringyour.network.ui.introduction

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.theme.TextPrimary

@Composable
fun BulletPoint(
    text: String
) {

    // the dot sits on the first line, and a bullet that wraps stays left-aligned
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {

        Box(
            modifier = Modifier
                .padding(top = KitSpace.s)
                .size(KitSpace.dot)
                .clip(KitShape.full)
                .background(Green)
        )

        Spacer(modifier = Modifier.width(KitSpace.s))

        Text(
            text,
            style = KitType.body.copy(color = TextPrimary)
        )
    }

}