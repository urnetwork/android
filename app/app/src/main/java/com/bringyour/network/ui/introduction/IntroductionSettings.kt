package com.bringyour.network.ui.introduction

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.bringyour.network.ui.components.tabletReadableColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.navigation.NavController
import com.bringyour.network.ui.IntroRoute
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.R
import com.bringyour.network.ui.components.ProvideCellPicker
import com.bringyour.network.ui.components.ProvideControlModePicker
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.models.ProvideControlMode
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.TextPrimary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntroductionSettings(
    navController: NavController,
    dismiss: () -> Unit,
    provideControlMode: ProvideControlMode,
    setProvideControlMode: (ProvideControlMode) -> Unit,
    provideIndicatorColor: Color,
    allowProvideCell: Boolean,
    toggleProvideCell: () -> Unit,
) {

    Scaffold(
        topBar = {
            IntroductionTopBar(step = 3, onSkip = dismiss, onBack = { navController.popBackStack() })
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .tabletReadableColumn()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(KitSpace.l),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {


                Text(
                    stringResource(id = R.string.reliability_settings),
                    style = MaterialTheme.typography.headlineSmall
                )

                Spacer(modifier = Modifier.height(KitSpace.l))

                Text(
                    stringResource(id = R.string.provide_intro_lead),
                    style = KitType.title.copy(color = TextPrimary),
                    textAlign = TextAlign.Start
                )

                Spacer(modifier = Modifier.height(KitSpace.l))

                BulletPoint(stringResource(id = R.string.provide_intro_bullet_devices))

                Spacer(modifier = Modifier.height(KitSpace.l))

                BulletPoint(stringResource(id = R.string.provide_intro_bullet_people))

                Spacer(modifier = Modifier.height(KitSpace.xxl))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MainTintedBackgroundBase,
                            shape = KitShape.group
                        )
                        .padding(KitSpace.l)
                ) {

                    ProvideControlModePicker(
                        provideControlMode,
                        setProvideControlMode,
                        provideIndicatorColor
                    )

                }

                Spacer(modifier = Modifier.height(KitSpace.xxl))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MainTintedBackgroundBase,
                            shape = KitShape.group
                        )
                        // the switch's 48 dp touch target fills the rest of
                        // the 16 dp above and below
                        .padding(horizontal = KitSpace.l, vertical = KitSpace.xs)
                ) {

                    ProvideCellPicker(
                        allowProvideCell = allowProvideCell,
                        toggleProvideCell = toggleProvideCell
                    )
                }

            }

            Column {

                Spacer(modifier = Modifier.height(KitSpace.l))

                URButton(onClick = {
                    navController.navigate(IntroRoute.IntroductionReferral)
                }) { btnStyle ->
                    Text(
                        stringResource(id = R.string.next),
                        style = btnStyle
                    )
                }
            }
        }
    }
}