package com.bringyour.network.ui.support

import androidx.compose.material3.Badge
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.bringyour.network.R
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.URNetworkTheme

/** The Support tab's badge: how many of support's replies the person has not read. */
@Composable
fun SupportTabBadge(unread: Int) {
    val description = pluralStringResource(id = R.plurals.support_unread, count = unread, unread)
    Badge(
        containerColor = Pink,
        contentColor = OnHueFill,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Text(supportBadgeText(unread, SupportScreenSettings.default()))
    }
}

@Preview
@Composable
private fun SupportTabBadgePreview() {
    URNetworkTheme {
        SupportTabBadge(unread = 3)
    }
}
