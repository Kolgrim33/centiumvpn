package org.centium.vpn.tor

import org.centium.vpn.data.BridgeMode
import org.centium.vpn.data.BridgeType
import org.centium.vpn.data.CentiumConfig

/** One way of reaching the Tor network. */
enum class Route(val label: String) {
    DIRECT("Tor directly"),
    SNOWFLAKE("Snowflake"),
    OBFS4("obfs4 bridges"),
    CUSTOM("your bridges")
}

/** Decides which routes a connect attempt tries, in order. */
object ConnectStrategy {

    private val AUTOMATIC = listOf(Route.DIRECT, Route.SNOWFLAKE, Route.OBFS4)

    /**
     * What the Connect screen says while [route] is being tried. [previous] is the route that just
     * failed, and [previousBlocked] whether it never reached a relay.
     */
    fun progressMessage(route: Route, previous: Route?, previousBlocked: Boolean, online: Boolean): String {
        if (!online) return "No internet connection. Turn on Wi-Fi or mobile data."
        val wait = if (route == Route.SNOWFLAKE) " This can take a minute or two." else ""
        return when {
            previous == null -> "Connecting through ${route.label}.$wait"
            previous == Route.DIRECT && previousBlocked ->
                "Your network seems to be blocking Tor. Trying ${route.label}.$wait"
            else -> "Couldn't connect through ${previous.label}. Trying ${route.label}.$wait"
        }
    }

    /**
     * Names the network a route worked on. Wi-Fi names need location permission, so Wi-Fi is told
     * apart by its router details. Hashed so the preferences don't list where the phone has been.
     * shortcut: two routers with identical defaults share a memory; it only affects route order.
     */
    fun networkKey(carrier: String?, routerDetails: List<String>): String =
        (if (carrier != null) "mobile:$carrier" else "wifi:" + routerDetails.sorted().joinToString())
            .hashCode().toString()

    /**
     * Automatic tries direct, then Snowflake, then obfs4, starting with whichever worked last
     * on this network. Any explicit choice in Settings is the only route tried.
     */
    fun routes(config: CentiumConfig, lastWorking: Route?): List<Route> = when (config.bridgeMode) {
        BridgeMode.NONE -> listOf(Route.DIRECT)
        BridgeMode.CUSTOM -> listOf(Route.CUSTOM)
        BridgeMode.BUILTIN -> when (config.bridgeType) {
            BridgeType.SNOWFLAKE -> listOf(Route.SNOWFLAKE)
            BridgeType.OBFS4 -> listOf(Route.OBFS4)
            else -> automatic(lastWorking)
        }
        BridgeMode.AUTO -> automatic(lastWorking)
    }

    private fun automatic(lastWorking: Route?): List<Route> =
        if (lastWorking != null && lastWorking in AUTOMATIC) listOf(lastWorking) + (AUTOMATIC - lastWorking)
        else AUTOMATIC
}
