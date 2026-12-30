package com.bringyour.network.ui.blocked_regions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.connect.FetchLocationsError
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.indexedLazyListKey
import com.bringyour.network.ui.components.CircleImage
import com.bringyour.network.ui.components.URSearchInput
import com.bringyour.sdk.ConnectLocation
import com.bringyour.network.ui.theme.PageBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddBlockedLocationSheet(
    sheetState: SheetState,
    dismiss: () -> Unit,
    // the sdk's candidates (BlockedLocationsSnapshot), matched by the search,
    // and what their list says over them (LocationsFeedNotice*)
    candidates: List<ConnectLocation>,
    candidatesNotice: String,
    setQuery: (String) -> Unit,
    retry: () -> Unit,
    onSelect: (ConnectLocation) -> Unit,
    getLocationColor: (String) -> Color,
) {

    val listState = rememberLazyListState()
    val keyboardController = LocalSoftwareKeyboardController.current
    var searchTextField by remember { mutableStateOf(TextFieldValue("")) }
    val updateSearch: (TextFieldValue) -> Unit = { query ->
        searchTextField = query
        setQuery(query.text)
    }

    FoldSafeModalBottomSheet(
        onDismissRequest = {
            dismiss()
            updateSearch(TextFieldValue(""))
                           },
        sheetState = sheetState,

        modifier = Modifier
            .padding(
                top = WindowInsets.systemBars
                    .asPaddingValues()
                    .calculateTopPadding()
            ),
        containerColor = PageBackground
    ) {

        LazyColumn(
            modifier = Modifier
                .fillMaxSize(),
            state = listState
        ) {

            item {
                Column {

                    Row (
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = KitSpace.l)
                    ) {
                        URSearchInput(
                            value = searchTextField,
                            onValueChange = { query ->
                                if (query.text != searchTextField.text) {
                                    updateSearch(query)
                                } else {
                                    searchTextField = query
                                }
                            },
                            onSearch = {
                                keyboardController?.hide()
                            },
                            placeholder = stringResource(id = R.string.search_placeholder),
                            keyboardController = keyboardController,
                            onClear = {
                                updateSearch(TextFieldValue(""))
                                keyboardController?.hide()
                            },
                        )
                    }

                    // the search field keeps 6 dp of its own below
                    Spacer(modifier = Modifier.height(KitSpace.l))

                }

            }

            // the sdk's notice over the candidates: loading, failed with a
            // retry, or no country matching
            item {
                when (candidatesNotice) {
                    Sdk.LocationsFeedNoticeLoading -> Box(
                        modifier = Modifier.fillMaxWidth().padding(KitSpace.l),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                    Sdk.LocationsFeedNoticeFailed -> Column(
                        modifier = Modifier.padding(horizontal = KitSpace.l)
                    ) {
                        FetchLocationsError(onRefresh = retry)
                    }
                    Sdk.LocationsFeedNoticeNoResults -> Text(
                        stringResource(id = R.string.no_locations_found),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextMuted,
                        modifier = Modifier.padding(horizontal = KitSpace.l),
                    )
                    else -> {}
                }
            }

            itemsIndexed(
                candidates,
                key = { index, location ->
                    indexedLazyListKey(
                        "blocked-location-candidate",
                        index,
                        location.connectLocationId.locationId
                    )
                }
            ) { _, location ->

                Column {

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clickable {
                                onSelect(location)
                                dismiss()
                                updateSearch(TextFieldValue(""))
                            }
                            .padding(horizontal = KitSpace.l),
                        verticalAlignment = Alignment.CenterVertically
                    ) {

                        CircleImage(
                            size = 40.dp,
                            imageResourceId = null,
                            backgroundColor = getLocationColor(location.countryCode),
                        )
                        Spacer(modifier = Modifier.width(KitSpace.l))

                        Text(
                            location.name,
                            style = MaterialTheme.typography.bodyLarge,
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                        )

                    }

                    HorizontalDivider()

                }

            }

        }
    }

}
