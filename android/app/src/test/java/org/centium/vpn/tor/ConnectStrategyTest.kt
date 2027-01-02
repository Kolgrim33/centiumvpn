package org.centium.vpn.tor

import org.centium.vpn.data.BridgeMode
import org.centium.vpn.data.BridgeType
import org.centium.vpn.data.CentiumConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ConnectStrategyTest {

    private fun config(mode: BridgeMode, type: BridgeType = BridgeType.NONE) =
        CentiumConfig(bridgeMode = mode, bridgeType = type)

    @Test
    fun automaticTriesDirectThenSnowflakeThenObfs4() {
        assertEquals(
            listOf(Route.DIRECT, Route.SNOWFLAKE, Route.OBFS4),
            ConnectStrategy.routes(config(BridgeMode.AUTO), lastWorking = null)
        )
    }

    @Test
    fun automaticTriesWhatWorkedLastTimeFirst() {
        assertEquals(
            listOf(Route.SNOWFLAKE, Route.DIRECT, Route.OBFS4),
            ConnectStrategy.routes(config(BridgeMode.AUTO), lastWorking = Route.SNOWFLAKE)
        )
        assertEquals(
            listOf(Route.OBFS4, Route.DIRECT, Route.SNOWFLAKE),
            ConnectStrategy.routes(config(BridgeMode.AUTO), lastWorking = Route.OBFS4)
        )
    }

    @Test
    fun automaticIgnoresARememberedCustomRoute() {
        assertEquals(
            listOf(Route.DIRECT, Route.SNOWFLAKE, Route.OBFS4),
            ConnectStrategy.routes(config(BridgeMode.AUTO), lastWorking = Route.CUSTOM)
        )
    }

    @Test
    fun aChosenRouteIsTheOnlyOneTried() {
        assertEquals(listOf(Route.DIRECT), ConnectStrategy.routes(config(BridgeMode.NONE), Route.SNOWFLAKE))
        assertEquals(
            listOf(Route.SNOWFLAKE),
            ConnectStrategy.routes(config(BridgeMode.BUILTIN, BridgeType.SNOWFLAKE), null)
        )
        assertEquals(
            listOf(Route.OBFS4),
            ConnectStrategy.routes(config(BridgeMode.BUILTIN, BridgeType.OBFS4), null)
        )
        assertEquals(listOf(Route.CUSTOM), ConnectStrategy.routes(config(BridgeMode.CUSTOM), Route.DIRECT))
    }

    @Test
    fun aBuiltInChoiceWithNoUsableTransportFallsBackToAutomatic() {
        val auto = listOf(Route.DIRECT, Route.SNOWFLAKE, Route.OBFS4)
        assertEquals(auto, ConnectStrategy.routes(config(BridgeMode.BUILTIN, BridgeType.MEEK), null))
        assertEquals(auto, ConnectStrategy.routes(config(BridgeMode.BUILTIN, BridgeType.NONE), null))
    }

    @Test
    fun `networks are told apart by carrier, or by router on Wi-Fi`() {
        val econet = ConnectStrategy.networkKey("Econet", listOf("10.0.0.1"))
        assertEquals(econet, ConnectStrategy.networkKey("Econet", listOf("10.9.9.9")))
        assertNotEquals(econet, ConnectStrategy.networkKey("NetOne", listOf("10.0.0.1")))
        assertEquals(
            ConnectStrategy.networkKey(null, listOf("192.168.1.1", "campus")),
            ConnectStrategy.networkKey(null, listOf("campus", "192.168.1.1"))
        )
        assertNotEquals(
            ConnectStrategy.networkKey(null, listOf("192.168.1.1")),
            ConnectStrategy.networkKey(null, listOf("192.168.100.1"))
        )
    }

    @Test
    fun `only a direct route that never reached a relay is blamed on the network`() {
        fun says(previous: Route?, blocked: Boolean, online: Boolean = true) =
            ConnectStrategy.progressMessage(Route.OBFS4, previous, blocked, online)
        assertEquals("Connecting through obfs4 bridges.", says(null, false))
        assertEquals("Your network seems to be blocking Tor. Trying obfs4 bridges.", says(Route.DIRECT, true))
        assertEquals("Couldn't connect through Tor directly. Trying obfs4 bridges.", says(Route.DIRECT, false))
        assertEquals("Couldn't connect through Snowflake. Trying obfs4 bridges.", says(Route.SNOWFLAKE, true))
        assertEquals("No internet connection. Turn on Wi-Fi or mobile data.", says(null, false, online = false))
    }
}
