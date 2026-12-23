package com.v2ray.ang.fmt

import android.util.Base64
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.MockedStatic
import org.mockito.Mockito
import org.mockito.Mockito.mockStatic
import java.util.Base64 as JavaBase64

class SshFmtTest {

    private lateinit var mockBase64: MockedStatic<Base64>

    @BeforeEach
    fun setUp() {
        mockBase64 = mockStatic(Base64::class.java)
        mockBase64.`when`<ByteArray> {
            Base64.decode(Mockito.anyString(), Mockito.anyInt())
        }.thenAnswer { invocation ->
            val input = (invocation.arguments[0] as String).replace('+', '-').replace('/', '_')
            JavaBase64.getUrlDecoder().decode(input)
        }
        mockBase64.`when`<String> {
            Base64.encodeToString(Mockito.any(), Mockito.anyInt())
        }.thenAnswer { invocation ->
            val input = invocation.arguments[0] as ByteArray
            val flags = invocation.arguments[1] as Int
            val encoder = if ((flags and Base64.URL_SAFE) != 0) {
                JavaBase64.getUrlEncoder()
            } else {
                JavaBase64.getEncoder()
            }
            val result = encoder.encodeToString(input)
            if ((flags and Base64.NO_WRAP) != 0) {
                result.replace("\r", "").replace("\n", "")
            } else {
                result
            }
        }
    }

    @AfterEach
    fun tearDown() {
        mockBase64.close()
    }

    // ── tunnel-app account format (host:port@user:pass) ─────────────────────────

    @Test
    fun parseAccountWithPort() {
        val profile = SshFmt.parse("sgg1.seni-sanggar.my.id:80@cutee:123")

        assertNotNull(profile)
        profile!!
        assertEquals(EConfigType.SSH, profile.configType)
        assertEquals("sgg1.seni-sanggar.my.id", profile.server)
        assertEquals("80", profile.serverPort)
        assertEquals("cutee", profile.username)
        assertEquals("123", profile.password)
        assertEquals("none", profile.remarks)
    }

    @Test
    fun parseAccountWithPort443AndRemark() {
        val profile = SshFmt.parse("sgg1.seni-sanggar.my.id:443@cutee:123#SSH SG 01")

        assertNotNull(profile)
        profile!!
        assertEquals("sgg1.seni-sanggar.my.id", profile.server)
        assertEquals("443", profile.serverPort)
        assertEquals("cutee", profile.username)
        assertEquals("123", profile.password)
        assertEquals("SSH SG 01", profile.remarks)
    }

    @Test
    fun parseAccountWithoutPortDefaultsTo22() {
        val profile = SshFmt.parse("ssh.example.com@riswan:rahasia")

        assertNotNull(profile)
        profile!!
        assertEquals("ssh.example.com", profile.server)
        assertEquals("22", profile.serverPort)
        assertEquals("riswan", profile.username)
        assertEquals("rahasia", profile.password)
    }

    @Test
    fun parseAccountWithoutPasswordFails() {
        assertNull(SshFmt.parse("ssh.example.com:22@cutee"))
    }

    @Test
    fun parseAccountWithoutUserFails() {
        assertNull(SshFmt.parse("ssh.example.com:22@:123"))
    }

    @Test
    fun parseAccountWithoutAtFails() {
        assertNull(SshFmt.parse("ssh.example.com:22:cutee:123"))
    }

    // ── URI format (ssh://...) ───────────────────────────────────────────────────

    @Test
    fun parseValidSshWithCredentials() {
        val uri = "ssh://user:pass@1.2.3.4:22#MySSH"
        val profile = SshFmt.parse(uri)

        assertNotNull(profile)
        profile!!
        assertEquals(EConfigType.SSH, profile.configType)
        assertEquals("1.2.3.4", profile.server)
        assertEquals("22", profile.serverPort)
        assertEquals("user", profile.username)
        assertEquals("pass", profile.password)
        assertEquals("MySSH", profile.remarks)
    }

    @Test
    fun parseValidSshWithoutCredentials() {
        val uri = "ssh://1.2.3.4:22#NoAuth"
        val profile = SshFmt.parse(uri)

        assertNotNull(profile)
        profile!!
        assertEquals("1.2.3.4", profile.server)
        assertEquals("22", profile.serverPort)
        assertEquals(null, profile.username)
        assertEquals(null, profile.password)
        assertEquals("NoAuth", profile.remarks)
    }

    @Test
    fun parseUriWithoutPortFails() {
        val uri = "ssh://1.2.3.4#NoPort"
        val profile = SshFmt.parse(uri)

        assertNull(profile)
    }

    @Test
    fun parseUriInvalidPortReturnsNull() {
        val uri = "ssh://user:pass@ssh.example.com:0#Bad"
        val profile = SshFmt.parse(uri)

        assertNull(profile)
    }

    // ── extended format: account | payload | proxy ──────────────────────────────

    @Test
    fun parseAccountWithPayloadAndProxy() {
        val payload = "HEAD / HTTP/1.1[crlf]Host: edu.ruangguru.com[crlf][crlf]" +
                "PATCH / HTTP/1.1[crlf]Host: [host][crlf]Upgrade: websocket[crlf][crlf]" +
                "[split]HTTP/ 1[crlf][crlf]"
        val line = "sgg1.seni-sanggar.my.id:80@cutee:123#XL Edukasi Jabar | $payload | 104.18.106.64:80"

        val profile = SshFmt.parse(line)

        assertNotNull(profile)
        profile!!
        assertEquals("sgg1.seni-sanggar.my.id", profile.server)
        assertEquals("80", profile.serverPort)
        assertEquals("cutee", profile.username)
        assertEquals("123", profile.password)
        assertEquals("XL Edukasi Jabar", profile.remarks)
        assertEquals(payload, profile.sshPayload)
        assertEquals("104.18.106.64:80", profile.sshProxy)
    }

    @Test
    fun parseAccountWithPayloadOnlyKeepsGlobalProxy() {
        val line = "ssh.example.com:443@riswan:rahasia#Config Bug | GET wss://BUG.COM/ HTTP/1.1[crlf]Host: [host][crlf][crlf]"

        val profile = SshFmt.parse(line)

        assertNotNull(profile)
        profile!!
        assertEquals("GET wss://BUG.COM/ HTTP/1.1[crlf]Host: [host][crlf][crlf]", profile.sshPayload)
        assertEquals(null, profile.sshProxy)
    }

    @Test
    fun parseAccountWithProxyOnlyKeepsGlobalPayload() {
        val line = "ssh.example.com@riswan:rahasia#Proxy Sendiri | | live.iflix.com:443"

        val profile = SshFmt.parse(line)

        assertNotNull(profile)
        profile!!
        assertEquals(null, profile.sshPayload)
        assertEquals("live.iflix.com:443", profile.sshProxy)
    }

    @Test
    fun parsePlainAccountHasNoPayloadSegments() {
        val profile = SshFmt.parse("sgg1.seni-sanggar.my.id:80@cutee:123#SSH - SG 01")

        assertNotNull(profile)
        profile!!
        assertEquals(null, profile.sshPayload)
        assertEquals(null, profile.sshProxy)
    }

    @Test
    fun payloadProxyRoundTripKeepsSegments() {
        val payload = "HEAD / HTTP/1.1[crlf]Host: io.ruangguru.com[crlf][crlf][split]HTTP/ 1[crlf][crlf]"
        val original = ProfileItem.create(EConfigType.SSH).apply {
            server = "sgg1.seni-sanggar.my.id"
            serverPort = "80"
            username = "cutee"
            password = "123"
            remarks = "XL Edukasi Jatim"
            sshPayload = payload
            sshProxy = "104.17.3.81:80"
        }

        val exportedLine = SshFmt.toUri(original)
        val reparsed = SshFmt.parse(exportedLine)

        assertNotNull(reparsed)
        reparsed!!
        assertEquals(original.remarks, reparsed.remarks)
        assertEquals(payload, reparsed.sshPayload)
        assertEquals("104.17.3.81:80", reparsed.sshProxy)
    }

    // ── round trip ───────────────────────────────────────────────────────────────

    @Test
    fun sshAccountRoundTrip() {
        val original = ProfileItem.create(EConfigType.SSH).apply {
            server = "ssh.example.com"
            serverPort = "22"
            username = "riswan"
            password = "secretpassword"
            remarks = "SSH RoundTrip"
        }

        val exportedLine = SshFmt.toUri(original)
        val reparsed = SshFmt.parse(exportedLine)

        assertNotNull(reparsed)
        reparsed!!
        assertEquals(original.server, reparsed.server)
        assertEquals(original.serverPort, reparsed.serverPort)
        assertEquals(original.username, reparsed.username)
        assertEquals(original.password, reparsed.password)
        assertEquals(original.remarks, reparsed.remarks)
    }

    @Test
    fun sshUriRoundTrip() {
        val original = ProfileItem.create(EConfigType.SSH).apply {
            server = "ssh.example.com"
            serverPort = "22"
            username = "riswan"
            password = "secretpassword"
            remarks = "SSH RoundTrip"
        }

        val exportedUri = "ssh://${original.username}:${original.password}@${original.server}:${original.serverPort}#${original.remarks}"
        val reparsed = SshFmt.parse(exportedUri)

        assertNotNull(reparsed)
        reparsed!!
        assertEquals(original.server, reparsed.server)
        assertEquals(original.serverPort, reparsed.serverPort)
        assertEquals(original.username, reparsed.username)
        assertEquals(original.password, reparsed.password)
        assertEquals(original.remarks, reparsed.remarks)
    }
}
