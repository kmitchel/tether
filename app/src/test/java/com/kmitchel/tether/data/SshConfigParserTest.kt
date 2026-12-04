package com.kmitchel.tether.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SshConfigParserTest {

    @Test
    fun `parses hosts, proxyjump, and port forwards`() {
        val cfg = """
            # Global wildcard should be ignored
            Host *
                ServerAliveInterval 60

            Host bastion
                HostName bastion.example.com
                User ops
                Port 2222

            Host app-prod
                HostName 10.0.1.50
                User deploy
                ProxyJump bastion
                LocalForward 127.0.0.1:8080 localhost:80
                RemoteForward 9000 127.0.0.1:3000
                DynamicForward 1080
        """.trimIndent()

        val parsed = SshConfigParser.parse(cfg)
        assertEquals(2, parsed.size)

        assertEquals("bastion", parsed[0].alias)
        assertEquals("bastion.example.com", parsed[0].hostname)
        assertEquals("ops", parsed[0].username)
        assertEquals(2222, parsed[0].port)

        val app = parsed[1]
        assertEquals("app-prod", app.alias)
        assertEquals("10.0.1.50", app.hostname)
        assertEquals("deploy", app.username)
        assertEquals("bastion", app.proxyJump)
        assertEquals(3, app.forwards.size)
        assertEquals(PortForwardType.LOCAL, app.forwards[0].type)
        assertEquals(8080, app.forwards[0].bindPort)
        assertEquals(PortForwardType.REMOTE, app.forwards[1].type)
        assertEquals(9000, app.forwards[1].bindPort)
        assertEquals(PortForwardType.DYNAMIC, app.forwards[2].type)
        assertEquals(1080, app.forwards[2].bindPort)
    }

    @Test
    fun `exports hosts and forwards back to OpenSSH config`() {
        val hosts = listOf(
            HostProfile(id = 1, alias = "bastion", hostname = "bastion.icr4sh.com", port = 22, username = "kmitchel"),
            HostProfile(id = 2, alias = "internal", hostname = "10.0.0.5", port = 2202, username = "admin", jumpHostId = 1),
        )
        val forwards = mapOf(
            2L to listOf(
                PortForwardRule(hostId = 2, type = PortForwardType.LOCAL, bindHost = "127.0.0.1", bindPort = 5432, targetHost = "127.0.0.1", targetPort = 5432),
            ),
        )
        val exported = SshConfigParser.export(hosts, forwards)
        val reparsed = SshConfigParser.parse(exported)
        assertEquals(2, reparsed.size)
        assertEquals("bastion", reparsed[1].proxyJump)
        assertEquals(2202, reparsed[1].port)
        assertEquals(1, reparsed[1].forwards.size)
    }
}
