package app.phazr

import app.phazr.data.AppDns
import app.phazr.data.DnsMode
import app.phazr.data.Settings
import app.phazr.data.json
import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class DnsReadTest {
    private val calls = mutableListOf<DnsMode>()
    private fun fake(mode: DnsMode) = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            calls += mode
            if (hostname == "missing.example") throw UnknownHostException(hostname)
            return listOf(InetAddress.getLoopbackAddress())
        }
    }
    private val dns = AppDns(fake(DnsMode.System), ::fake)

    @Test fun oldLibraryDefaultsToSystemAndSelectionCanChange() {
        assertEquals(DnsMode.System, json.decodeFromString<Settings>("{}").dns)
        dns.lookup("music.example")
        for (mode in listOf(DnsMode.Cloudflare, DnsMode.Google, DnsMode.System)) {
            dns.configure(mode, "")
            dns.lookup("music.example")
        }
        assertEquals(listOf(DnsMode.System, DnsMode.Cloudflare, DnsMode.Google, DnsMode.System), calls)
    }

    @Test fun internalAddressesStayOnTheDeviceResolver() {
        dns.configure(DnsMode.Google, "https://music.example:8000/subsonic")
        val names = listOf("localhost", "nas", "nas.LOCAL.", "printer.lan", "box.home.arpa",
            "192.168.1.4", "::1", "private.internal", "music.example")
        names.forEach { dns.lookup(it) }
        assertEquals(List(names.size) { DnsMode.System }, calls)
    }

    @Test fun failureDoesNotDiscloseNameToAnotherResolver() {
        dns.configure(DnsMode.Cloudflare, "")
        try {
            dns.lookup("missing.example")
            fail("Expected the selected resolver's failure")
        } catch (_: UnknownHostException) { }
        assertEquals(listOf(DnsMode.Cloudflare), calls)
    }
}
