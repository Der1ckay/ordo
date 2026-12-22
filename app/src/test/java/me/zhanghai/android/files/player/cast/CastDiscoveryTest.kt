/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player.cast

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Looper
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The cast chooser's list: TVs and speakers appear as Android finds them on the network and go when they leave. */
@RunWith(RobolectricTestRunner::class)
class CastDiscoveryTest {
    private val nsd = RuntimeEnvironment.getApplication().getSystemService(NsdManager::class.java)
    private val lists = mutableListOf<List<CastDevice>>()
    private val discovery = CastDiscovery(RuntimeEnvironment.getApplication()) { lists += it }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun listeners() = shadowOf(nsd).getDiscoveryListeners("_googlecast._tcp").orEmpty()

    private fun listener() = listeners().single()

    private fun resolvers(info: NsdServiceInfo) = shadowOf(nsd).getResolveListeners(info).orEmpty()

    private fun service(name: String) = NsdServiceInfo().apply {
        serviceName = name
        serviceType = "_googlecast._tcp"
    }

    private fun resolved(name: String, friendly: String, host: String, capabilities: String = "5") =
        service(name).apply {
            @Suppress("DEPRECATION")
            this.host = InetAddress.getByName(host)
            port = 8009
            setAttribute("fn", friendly)
            setAttribute("id", "id-$name")
            setAttribute("ca", capabilities)
        }

    @Test
    fun devicesAreResolvedOneAfterAnotherAndLeaveAgain() {
        discovery.start()
        discovery.start()
        val listener = listener()
        val tv = service("Chromecast-1")
        val speaker = service("Speaker-2")
        listener.onServiceFound(tv)
        listener.onServiceFound(speaker)
        idle()
        // One resolve at a time: the speaker waits for the TV.
        assertEquals(1, resolvers(tv).size)
        assertTrue(resolvers(speaker).isEmpty())

        resolvers(tv).single()
            .onServiceResolved(resolved("Chromecast-1", "Living room", "192.168.2.40"))
        idle()
        assertEquals(listOf("Living room"), lists.last().map { it.name })
        val device = lists.last().single()
        assertEquals("192.168.2.40", device.host)
        assertEquals(8009, device.port)
        assertEquals("id-Chromecast-1", device.id)
        assertTrue(device.hasVideo)

        // The speaker's resolve failed once: the next one still goes on.
        resolvers(speaker).single().onResolveFailed(speaker, NsdManager.FAILURE_INTERNAL_ERROR)
        idle()
        listener.onServiceFound(speaker)
        idle()
        resolvers(speaker).last()
            .onServiceResolved(resolved("Speaker-2", "Kitchen", "192.168.2.41", capabilities = "4"))
        idle()
        assertEquals(listOf("Living room", "Kitchen"), lists.last().map { it.name })
        assertEquals(false, lists.last().last().hasVideo)

        listener.onServiceLost(tv)
        idle()
        assertEquals(listOf("Kitchen"), lists.last().map { it.name })
        // An unknown device leaving changes nothing.
        val count = lists.size
        listener.onServiceLost(service("Unknown"))
        idle()
        assertEquals(count, lists.size)

        discovery.stop()
        discovery.stop()
        assertTrue(listeners().isEmpty())
    }

    @Test
    fun aDeviceResolvedAfterStopIsNotListed() {
        discovery.start()
        val tv = service("Chromecast-1")
        listener().onServiceFound(tv)
        idle()
        val resolve = resolvers(tv).single()
        discovery.stop()
        resolve.onServiceResolved(resolved("Chromecast-1", "Living room", "192.168.2.40"))
        idle()
        assertTrue(lists.isEmpty())
    }
}
