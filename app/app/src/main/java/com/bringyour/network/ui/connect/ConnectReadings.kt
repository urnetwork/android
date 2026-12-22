package com.bringyour.network.ui.connect

import com.bringyour.network.ui.connection_region.platformCountryName
import com.bringyour.network.ui.stats.IpFamilyPoint
import com.bringyour.sdk.ConnectGrid
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.Sdk

// What the connect screen draws of the sdk's connect view controller, as plain
// data. Each field of an sdk object is a call over JNI into Go, which waits
// when every Go P is busy: the screen read the selected location's ids at each
// composition, with the id and count of every fetched location, and the main
// thread held the input past its deadline there (Play Android vitals:
// anr-34504c02; factury crash/android A12).

/** One provider of the connect grid. The keys and the state are the sdk's. */
data class ConnectGridPointUi(
    val clientId: String,
    val x: Int,
    val y: Int,
    val state: String,
    val ipFamily: String,
    // the colors of the extenders carrying the provider (extenderRingArgbList)
    val extenderColorHexes: String,
)

/**
 * The connect grid: its side in cells, the providers in the window, and the
 * providers by client id. Equal grids are one: the sdk reports a grid as it
 * was at every window event, and drawing it again would start its dots'
 * animations over.
 */
data class ConnectGridUi(
    // 0 with no grid yet
    val width: Int,
    val windowCurrentSize: Int,
    val points: Map<String, ConnectGridPointUi>,
) {
    /** The same providers for the connect drawer's IP family status row. */
    val ipFamilyPoints: List<IpFamilyPoint> =
        points.values.map { IpFamilyPoint(state = it.state, ipFamily = it.ipFamily) }

    companion object {
        /** No controller, or none of its window yet. */
        val None = ConnectGridUi(width = 0, windowCurrentSize = 0, points = mapOf())
    }
}

/** The sdk's grid as plain data, read whole once. Off the main thread: ~8 calls a provider. */
internal fun connectGridUi(grid: ConnectGrid?): ConnectGridUi {
    if (grid == null) {
        return ConnectGridUi.None
    }
    val points = LinkedHashMap<String, ConnectGridPointUi>()
    grid.providerGridPointList?.let { list ->
        for (i in 0 until list.len()) {
            val point = list.get(i) ?: continue
            val clientId = point.clientId?.idStr ?: continue
            points[clientId] = ConnectGridPointUi(
                clientId = clientId,
                x = point.x,
                y = point.y,
                state = point.state.orEmpty(),
                ipFamily = point.ipFamily.orEmpty(),
                extenderColorHexes = point.extenderColorHexes.orEmpty(),
            )
        }
    }
    return ConnectGridUi(
        width = grid.width,
        windowCurrentSize = grid.windowCurrentSize,
        points = points,
    )
}

/**
 * The selected location: the sdk's handle, for a connect to it and its
 * favorite, and what the screen draws of it, read once where the selection
 * changes and not as the screen composes. Compared as the object it is: each
 * the sdk gives is a new value, and a location whose exclusions alone changed
 * has the fields of the one before.
 */
class SelectedLocationUi(
    // null only in a test, which has no native library
    val location: ConnectLocation?,
    // its id as text (locationKey)
    val id: String,
    val bestAvailable: Boolean,
    // the device's client id, of a selected network peer
    val clientId: String?,
    val isCountry: Boolean,
    val countryCode: String?,
    val serverName: String,
    // as it was when the location was selected (selectedProviderCount)
    val providerCount: Int,
    // it can be a favorite: best available can not
    val canFavorite: Boolean,
) {
    /** The location list's name for it: a country in the app's language. */
    fun displayName(): String = locationDisplayName(
        isCountry = isCountry,
        countryCode = countryCode,
        serverName = serverName,
        countryName = ::platformCountryName,
    )
}

/** The sdk's location as plain data, about ten calls, where the selection is reported. */
internal fun selectedLocationUi(location: ConnectLocation?): SelectedLocationUi? {
    if (location == null) {
        return null
    }
    val locationId = location.connectLocationId
    return SelectedLocationUi(
        location = location,
        id = locationId?.toString().orEmpty(),
        bestAvailable = locationId?.bestAvailable == true,
        clientId = locationId?.clientId?.idStr,
        isCountry = location.locationType == Sdk.LocationTypeCountry,
        countryCode = location.countryCode,
        serverName = location.name.orEmpty(),
        providerCount = location.providerCount,
        canFavorite = Sdk.canFavoriteLocation(location),
    )
}
