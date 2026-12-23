package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.TextPrimary

/**
 * What a network of the person's own becomes with the Team plan (A4). No
 * store sells it yet, so there is no price and no button: a seat's price is
 * only ever the store's own.
 */
@Composable
internal fun TeamPlanInformation() {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        KitNote(stringResource(R.string.coming_soon))
        Text(stringResource(R.string.team_create_features), style = KitType.body, color = TextPrimary)
        KitNote(stringResource(R.string.team_create_continuity))
        KitNote(stringResource(R.string.team_create_storage))
        KitNote(stringResource(R.string.team_create_credit))
        KitNote(stringResource(R.string.team_create_seats))
    }
}
