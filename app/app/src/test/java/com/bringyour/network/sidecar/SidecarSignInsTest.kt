package com.bringyour.network.sidecar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SidecarSignInsTest {
    @Test
    fun queuedTeamWorkCannotUseTheSharedApiForTheNextSignIn() {
        val signIns = SidecarSignIns<Device>()
        val shared = TeamApi("first member")
        val first = Device(shared)
        val second = Device(shared)
        val sentAs = mutableListOf<String>()
        signIns.set(first)
        val old = checkNotNull(signIns.bind(first, { true }, Device::api))
        fun send(binding: SidecarSignInBinding<TeamApi>) {
            binding.api()?.let { sentAs.add(it.member) }
        }
        val queued = { send(old) }

        signIns.set(null)
        shared.member = "second member"
        signIns.set(second)
        val current = checkNotNull(signIns.bind(second, { true }, Device::api))
        signIns.end(first)
        queued()
        send(current)
        assertFalse(old.current)
        assertNull(old.api())
        assertSame(shared, current.api())
        assertEquals(listOf("second member"), sentAs)

        signIns.set(second)
        assertFalse(current.current)
        assertTrue(checkNotNull(signIns.bind(second, { true }, Device::api)).current)
    }

    @Test
    fun fillChoiceCannotCrossALoginOnTheSameDeviceOrAProcessRestart() {
        val signIns = SidecarSignIns<Device>()
        val device = Device(TeamApi("owner"))
        signIns.set(device)
        fun binding() = checkNotNull(signIns.bind(device, { true }, Device::api))
        val chooser = binding()
        val pending = chooser.fillGeneration
        assertTrue(binding().acceptsFill(pending))
        assertFalse(binding().acceptsFill(null))
        signIns.end(device)
        assertFalse(chooser.acceptsFill(pending))
        signIns.set(device)
        val fresh = binding()
        assertFalse(fresh.acceptsFill(pending))
        assertTrue(fresh.acceptsFill(fresh.fillGeneration))
        val restarted = SidecarSignIns<Device>()
        restarted.set(device)
        val next = checkNotNull(restarted.bind(device, { true }, Device::api))
        assertFalse(next.acceptsFill(fresh.fillGeneration))
    }

    private class TeamApi(var member: String)
    private class Device(val api: TeamApi)
}
