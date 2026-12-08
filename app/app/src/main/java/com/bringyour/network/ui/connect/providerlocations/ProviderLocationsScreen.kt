package com.bringyour.network.ui.connect.providerlocations

import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.components.isTabletWidth
import com.bringyour.network.ui.components.TabletLayout
import androidx.compose.foundation.layout.BoxWithConstraints
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import com.bringyour.network.ui.connect.EXTENDER_RING_GAP_DP
import com.bringyour.network.ui.connect.EXTENDER_RING_STROKE_DP
import com.bringyour.network.ui.connect.ExtenderRingGeometry
import com.bringyour.network.ui.connect.drawExtenderDot
import com.bringyour.network.ui.connect.extenderRingGeometry
import com.bringyour.network.ui.stats.ExtenderRing
import com.bringyour.network.ui.stats.IpFamilyColumn
import com.bringyour.network.ui.stats.tagResId
import com.bringyour.network.ui.theme.MainBorderBase
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.bringyour.network.R
import com.bringyour.network.ui.components.Identicon
import com.bringyour.network.ui.components.RowRemoveControl
import com.bringyour.network.ui.components.providerLocationRemoveControls
import com.bringyour.network.ui.components.SwipeToRevealRow
import com.bringyour.network.ui.indexedLazyListKey
import com.bringyour.network.ui.shared.viewmodels.PostQuantumIdentityViewModel
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.delay

/**
 * The connected providers and where they are. A screen rather than a bottom
 * sheet: the list is the point of the view, and a sheet dismisses itself on
 * the same downward drag used to scroll it. Dismissal is the explicit control
 * in the top bar, matching the contract details screen.
 *
 * The selected row offers "Stay on this exit", as the sdk decides it
 * ([ProviderLocationsViewModel.stayOnExit]), which hands the provider's client
 * id location, through the row's extender when the stay pins it, to
 * [onStayOnExit]. [stayingClientId] is the client id of the current location
 * when it is one: the sdk reads the location itself, and a change of it draws
 * the rows again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderLocationsScreen(
    navController: NavController,
    // a location's color on the page (themed), and as the sdk gives it, for
    // the globe's land
    getLocationColor: (String) -> Color,
    getLocationDataColor: (String) -> Color = getLocationColor,
    mockLocationSection: @Composable (() -> Unit)? = null,
    stayingClientId: String? = null,
    onStayOnExit: ((ConnectLocation) -> Unit)? = null,
    viewModel: ProviderLocationsViewModel = hiltViewModel(),
    postQuantumIdentityViewModel: PostQuantumIdentityViewModel = hiltViewModel(),
) {
    val rows by viewModel.providerLocations.collectAsState()
    val selectedClientId by viewModel.selectedClientId.collectAsState()
    val listState = rememberLazyListState()

    // providers with an identity-verified e2e session, keyed by the same
    // egress client id the rows carry — membership is the "end-to-end
    // encrypted" signal, and the value is the peer's identity identicon
    // rendered at badge size (see ProviderIdentityRowUi.identiconBadge)
    val pqIdenticonByClientId = remember(postQuantumIdentityViewModel.providerIdentities) {
        postQuantumIdentityViewModel.providerIdentities.associate {
            it.clientId to it.identiconBadge
        }
    }

    // Keep the selection on screen. It moves without the list being touched —
    // a wheel step on the globe, the default landing on the longest connected
    // provider, a removal handing it to the nearest — and a selection the user
    // cannot see is not a selection. Rows scrolled out of view are the only
    // ones worth moving for.
    LaunchedEffect(selectedClientId, rows) {
        val index = rows.indexOfFirst { it.clientId == selectedClientId }
        if (index < 0) {
            return@LaunchedEffect
        }
        val layout = listState.layoutInfo
        val visible = layout.visibleItemsInfo.any {
            it.index == index &&
                layout.viewportStartOffset <= it.offset &&
                it.offset + it.size <= layout.viewportEndOffset
        }
        if (!visible) {
            listState.animateScrollToItem(index)
        }
    }

    // the connected durations tick locally against the absolute connected-since
    // stamps, so a running clock costs one recomposition a second instead of an
    // sdk event per provider
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000)
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.provider_locations_title),
                        style = TopBarTitleTextStyle,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(id = R.string.back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
        containerColor = PageBackground,
    ) { innerPadding ->
        // The toggle and globe are fixed; only the list scrolls, in the space
        // left below them. The container's size decides how big the globe may
        // be (see providerGlobeWidth), so it never outgrows the sheet.
        BoxWithConstraints(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
        val globeWidth = providerGlobeWidth(
            maxWidth = maxWidth,
            maxHeight = maxHeight,
            contentWidth = if (isTabletWidth()) TabletLayout.contentWidth else null,
        )
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            mockLocationSection?.let {
                // the toggle sits in the same column as the globe and the rows
                Column(modifier = Modifier.tabletReadableColumn().padding(horizontal = 16.dp)) {
                    it()
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // On a phone the globe spans the screen width, outside the
            // horizontal padding the rows use; on a tablet it is capped to the
            // content column and to half the height, centered. The sphere is
            // scaled to fit and centered inside that box, so it never overflows.
            ProviderGlobe(
                rows = rows,
                selectedClientId = selectedClientId,
                onSelect = { viewModel.select(it) },
                onStep = { viewModel.step(it) },
                // the globe's marks sit on its land, a surface of their own
                getLocationColor = getLocationDataColor,
                modifier = Modifier
                    .width(globeWidth)
                    .align(Alignment.CenterHorizontally),
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (rows.isEmpty()) {
                // a stay pinned to an extender waits for the exit through it
                val waitingExtenderIp = if (onStayOnExit != null) {
                    remember(stayingClientId) { viewModel.stayingExtenderIp() }
                } else {
                    ""
                }
                Text(
                    if (waitingExtenderIp.isEmpty()) {
                        stringResource(R.string.provider_locations_empty)
                    } else {
                        stringResource(R.string.waiting_for_this_exit_through_extender, "\u2068$waitingExtenderIp\u2069")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                )
            }

            LazyColumn(
                modifier = Modifier
                    .tabletReadableColumn()
                    .fillMaxWidth()
                    .weight(1f),
                state = listState,
            ) {
                itemsIndexed(
                    rows,
                    key = { index, row ->
                        indexedLazyListKey("provider-location", index, row.clientId)
                    },
                ) { _, row ->
                    val stay = if (onStayOnExit != null) {
                        remember(row, selectedClientId, stayingClientId) { viewModel.stayOnExit(row) }
                    } else {
                        null
                    }
                    val rowContent: @Composable () -> Unit = {
                        ProviderLocationRowItem(
                            row = row,
                            selected = row.clientId == selectedClientId,
                            nowMillis = nowMillis,
                            getLocationColor = getLocationColor,
                            onSelect = { viewModel.select(row.clientId) },
                            stayState = stay?.state ?: Sdk.StayOnExitNone,
                            stayExtenderIp = stay?.extenderIp ?: "",
                            onStay = {
                                viewModel.stayOnExitLocation(row)?.let { location ->
                                    onStayOnExit?.invoke(location)
                                }
                            },
                            onRemove = if (RowRemoveControl.Button in providerLocationRemoveControls) {
                                { viewModel.removeProvider(row.clientId) }
                            } else {
                                null
                            },
                            pqIdenticon = pqIdenticonByClientId[row.clientId],
                        )
                    }
                    if (RowRemoveControl.Swipe in providerLocationRemoveControls) {
                        SwipeToRevealRow(
                            onAction = { viewModel.removeProvider(row.clientId) },
                            content = rowContent,
                        )
                    } else {
                        rowContent()
                    }
                    HorizontalDivider()
                }

                item {
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }
        }
    }
}

@Composable
private fun ProviderLocationRowItem(
    row: ProviderLocationRow,
    selected: Boolean,
    nowMillis: Long,
    getLocationColor: (String) -> Color,
    onSelect: () -> Unit,
    // a visible remove button at the end of the row, when non-null
    onRemove: (() -> Unit)? = null,
    // the provider's post-quantum identity identicon at badge size, non-null
    // only when the provider has an identity-verified end-to-end encrypted
    // session; rendered as a small badge to the right of the client id
    pqIdenticon: ImageBitmap? = null,
    // what the row shows for "Stay on this exit" (Sdk.StayOnExit*), and the
    // extender the stay goes through, "" for none
    stayState: String = Sdk.StayOnExitNone,
    stayExtenderIp: String = "",
    onStay: () -> Unit = {},
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val color = providerColor(row, getLocationColor)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
            .padding(horizontal = PROVIDER_ROW_PADDING, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // fixed-size column so rows stay aligned whether or not the provider
        // is selected — the selection ring is drawn inside this same box
        ProviderDot(row = row, color = color, selected = selected)

        // The same padding on both sides of the dot, so it reads as centered
        // in its column: the sheet edge and the detail text are each
        // PROVIDER_ROW_PADDING away from the dot box (which itself carries an
        // equal ring allowance around the dot).
        Spacer(modifier = Modifier.width(PROVIDER_ROW_PADDING))

        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.Start,
        ) {
            // the client id, tap to copy, with the provider's post-quantum
            // identity identicon as a trailing badge when an end-to-end
            // encrypted session is verified. The badge is skipped entirely
            // (not an empty placeholder) when there is no verified session —
            // absence is the "not e2e" state.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.clientId,
                    style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace),
                    color = if (selected) TextPrimary else TextFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // fill = false: a short id keeps the badge snug against the
                    // text; a long id ellipsizes instead of pushing it away
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clickable {
                            clipboardManager.setText(AnnotatedString(row.clientId))
                            Toast.makeText(context, R.string.client_id_copied, Toast.LENGTH_SHORT)
                                .show()
                        },
                )
                pqIdenticon?.let { image ->
                    Spacer(modifier = Modifier.width(6.dp))
                    val pqDescription = stringResource(R.string.post_quantum_encryption)
                    Identicon(
                        image = image,
                        size = PostQuantumIdentityViewModel.BADGE_IDENTICON_SIZE.dp,
                        modifier = Modifier.semantics { contentDescription = pqDescription },
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // the place, with the IP versions the provider carries as a small
            // tag after it (both / v4 / v6)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    placeLabel(row).ifEmpty { stringResource(R.string.provider_location_unknown) },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(modifier = Modifier.width(6.dp))
                IpFamilyTag(row)
            }

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                coordinatesLabel(row),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                formatConnectedDuration(context, row.connectedSinceMillis, nowMillis),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
            )

            // the extenders carrying the connection to this provider, one line
            // each with its ring color (EXTENDER.md K9): usually none, one
            // through an extender, briefly two across a transport migration
            row.extenders.forEach { extender ->
                key(extender.ip) {
                    Spacer(modifier = Modifier.height(2.dp))
                    ProviderExtenderLine(
                        extender = extender,
                        selected = selected,
                        onCopy = {
                            clipboardManager.setText(AnnotatedString(extender.ip))
                            Toast.makeText(context, R.string.extender_address_copied, Toast.LENGTH_SHORT)
                                .show()
                        },
                    )
                }
            }

            when (stayState) {
                Sdk.StayOnExitOffer -> {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        stringResource(
                            if (stayExtenderIp.isEmpty()) R.string.stay_on_this_exit_note
                            else R.string.stay_on_this_exit_extender_note
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    TextButton(
                        onClick = onStay,
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) {
                        Text(
                            stringResource(R.string.stay_on_this_exit),
                            color = Pink,
                        )
                    }
                }
                Sdk.StayOnExitStaying -> {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        if (stayExtenderIp.isEmpty()) {
                            stringResource(R.string.staying_on_this_exit)
                        } else {
                            // isolated, so an IPv6 address keeps its order in a
                            // right-to-left language
                            stringResource(R.string.staying_on_this_exit_through_extender, "\u2068$stayExtenderIp\u2069")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                else -> {}
            }
        }

        // swipe-to-reveal alone is unreachable for TalkBack, Switch Access and
        // keyboard users, and invisible to anyone who does not know to swipe
        onRemove?.let { remove ->
            IconButton(onClick = remove) {
                Icon(
                    Icons.Filled.Clear,
                    contentDescription = stringResource(id = R.string.remove),
                    tint = TextMuted,
                )
            }
        }
    }
}

// dot geometry, in dp: the ring is an outline PROVIDER_DOT_RING_GAP outside
// the solid dot's edge. The box is sized for the ring so the column width
// never changes with selection.
// The diameter matches the location circles in the choose-locations list
// (ProviderRow's CircleImage), so a country reads the same size everywhere.
// the row's horizontal padding, mirrored as the gap between the dot and the
// detail text so the dot sits centered in its column
private val PROVIDER_ROW_PADDING = 16.dp
private val PROVIDER_DOT_DIAMETER = 40.dp
private val PROVIDER_DOT_RING_GAP = 4.dp
private val PROVIDER_DOT_RING_STROKE = 1.5.dp
private val PROVIDER_DOT_BOX =
    PROVIDER_DOT_DIAMETER + (PROVIDER_DOT_RING_GAP + PROVIDER_DOT_RING_STROKE) * 2f
// the ring before an extender's address, drawn with K2's stroke
private val PROVIDER_EXTENDER_RING_SIZE = 10.dp

/**
 * A row's dot and its extender rings in px at [density]: the connect grid's
 * geometry (EXTENDER.md K2) at the dot's own size, which holds all three rings
 * at full stroke (K9).
 */
fun providerRowDotGeometry(row: ProviderLocationRow, density: Float): ExtenderRingGeometry =
    extenderRingGeometry(
        cellSizePx = PROVIDER_DOT_DIAMETER.value * density,
        extenderCount = row.extenderRingArgb.size,
        strokePx = EXTENDER_RING_STROKE_DP * density,
        gapPx = EXTENDER_RING_GAP_DP * density,
    )

@Composable
private fun ProviderDot(row: ProviderLocationRow, color: Color, selected: Boolean) {
    Canvas(modifier = Modifier.size(PROVIDER_DOT_BOX)) {
        val dotRadius = PROVIDER_DOT_DIAMETER.toPx() / 2f
        // a provider reached through extenders carries their rings, the
        // connect grid's glyph: they grow inward from the dot's edge, so a
        // ringed dot keeps its footprint and the selection ring stays put
        drawExtenderDot(
            center = center,
            geometry = providerRowDotGeometry(row, density),
            color = color,
            ringArgb = row.extenderRingArgb,
        )
        if (selected) {
            val stroke = PROVIDER_DOT_RING_STROKE.toPx()
            drawCircle(
                color = color,
                radius = dotRadius + PROVIDER_DOT_RING_GAP.toPx() + stroke / 2f,
                center = center,
                style = Stroke(width = stroke),
            )
        }
    }
}

/**
 * One extender on a provider row (EXTENDER.md K9): a small ring in the
 * extender's color, then its address, which is the extender's id, in the
 * client id's monospaced style. Tapping it copies the address.
 */
@Composable
private fun ProviderExtenderLine(
    extender: ProviderExtender,
    selected: Boolean,
    onCopy: () -> Unit,
) {
    val label = stringResource(R.string.extender_address_label, extender.ip)
    Row(
        modifier = Modifier
            // the row has no context menu, so the copy action's name is the
            // tap's label: "double tap to copy extender address"
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.copy_extender_address),
                onClick = onCopy,
            )
            // one element for assistive tech, read as "Extender <address>";
            // the click before this is outside what it clears, so it stays
            .clearAndSetSemantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExtenderRing(colorHex = extender.colorHex, diameter = PROVIDER_EXTENDER_RING_SIZE)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            extender.ip,
            style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace),
            color = if (selected) TextPrimary else TextFaint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The IP versions a provider carries, as a small muted tag: "both", "v4" or
 * "v6" from the sdk's label, the short form of the status row's columns.
 */
@Composable
private fun IpFamilyTag(row: ProviderLocationRow) {
    Text(
        stringResource(ipFamilyTagResId(row)),
        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
        color = TextMuted,
        maxLines = 1,
        modifier = Modifier
            .background(MainBorderBase, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** The label resource for a row's IP family tag; legacy and unknown read as v4. */
fun ipFamilyTagResId(row: ProviderLocationRow): Int =
    IpFamilyColumn.fromLabel(row.ipFamilyLabel).tagResId()

/** "City, Region, Country" — omitting whichever parts the server does not know. */
fun placeLabel(row: ProviderLocationRow): String =
    providerPlaceLabel(city = row.city, region = row.region, country = row.country)

/**
 * A provider's place as the provider list names it: its city, region and
 * country, those it has, in that order; empty when it has none. The speed
 * check's rows name their providers with it too.
 */
fun providerPlaceLabel(city: String, region: String, country: String): String =
    listOf(city, region, country)
        .filter { it.isNotEmpty() }
        .joinToString(", ")

/** "37.7749, -122.4194", or an em dash when the provider has no coordinates. */
fun coordinatesLabel(row: ProviderLocationRow): String {
    val lat = row.lat
    val lon = row.lon
    if (lat == null || lon == null) {
        return "—"
    }
    return String.format(java.util.Locale.US, "%.4f, %.4f", lat, lon)
}

@Composable
private fun formatConnectedDuration(
    context: android.content.Context,
    connectedSinceMillis: Long,
    nowMillis: Long,
): String {
    if (connectedSinceMillis <= 0) {
        return ""
    }
    val elapsedSeconds = ((nowMillis - connectedSinceMillis) / 1000).coerceAtLeast(0)
    val hours = elapsedSeconds / 3600
    val minutes = (elapsedSeconds % 3600) / 60
    val seconds = elapsedSeconds % 60
    return when {
        0 < hours -> context.getString(
            R.string.provider_connected_duration_hours,
            hours.toInt(),
            minutes.toInt(),
        )
        0 < minutes -> context.getString(
            R.string.provider_connected_duration_minutes,
            minutes.toInt(),
        )
        else -> context.getString(
            R.string.provider_connected_duration_seconds,
            seconds.toInt(),
        )
    }
}
