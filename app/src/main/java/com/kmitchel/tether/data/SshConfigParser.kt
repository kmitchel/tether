package com.kmitchel.tether.data

/**
 * Parses and exports standard OpenSSH ~/.ssh/config host blocks.
 */
object SshConfigParser {

    data class ParsedForward(
        val type: PortForwardType,
        val bindHost: String,
        val bindPort: Int,
        val targetHost: String,
        val targetPort: Int,
    )

    data class ParsedHostBlock(
        val alias: String,
        val hostname: String,
        val port: Int = 22,
        val username: String = "root",
        val proxyJump: String? = null,
        val forwards: List<ParsedForward> = emptyList(),
    )

    fun parse(configText: String): List<ParsedHostBlock> {
        val blocks = mutableListOf<ParsedHostBlock>()
        var currentAlias: String? = null
        var hostname: String? = null
        var port = 22
        var user = "root"
        var proxyJump: String? = null
        var forwards = mutableListOf<ParsedForward>()

        fun flush() {
            val alias = currentAlias ?: return
            if (alias == "*" || alias.contains('*') || alias.contains('?')) return
            blocks.add(
                ParsedHostBlock(
                    alias = alias,
                    hostname = hostname ?: alias,
                    port = port,
                    username = user,
                    proxyJump = proxyJump,
                    forwards = forwards.toList(),
                ),
            )
        }

        for (rawLine in configText.lines()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val parts = line.split(Regex("\\s+|="), limit = 2)
            if (parts.size < 2) continue
            val key = parts[0].lowercase()
            val value = parts[1].trim()

            when (key) {
                "host" -> {
                    flush()
                    currentAlias = value.split(Regex("\\s+")).firstOrNull()
                    hostname = null
                    port = 22
                    user = "root"
                    proxyJump = null
                    forwards = mutableListOf()
                }
                "hostname" -> hostname = value
                "port" -> port = value.toIntOrNull()?.coerceIn(1, 65535) ?: 22
                "user" -> user = value
                "proxyjump" -> proxyJump = value.takeIf { it.isNotBlank() && it != "none" }
                "localforward" -> parseForwardSpec(PortForwardType.LOCAL, value)?.let { forwards.add(it) }
                "remoteforward" -> parseForwardSpec(PortForwardType.REMOTE, value)?.let { forwards.add(it) }
                "dynamicforward" -> parseDynamicForwardSpec(value)?.let { forwards.add(it) }
            }
        }
        flush()
        return blocks
    }

    fun export(hosts: List<HostProfile>, forwardsByHostId: Map<Long, List<PortForwardRule>> = emptyMap()): String {
        val hostsById = hosts.associateBy { it.id }
        val sb = StringBuilder()
        for (host in hosts) {
            val alias = host.alias.ifBlank { host.hostname }.replace(Regex("\\s+"), "-")
            sb.appendLine("Host $alias")
            sb.appendLine("    HostName ${host.hostname}")
            sb.appendLine("    User ${host.username}")
            if (host.port != 22) {
                sb.appendLine("    Port ${host.port}")
            }
            val jump = host.jumpHostId?.let { hostsById[it] }
            if (jump != null) {
                val jumpAlias = jump.alias.ifBlank { jump.hostname }.replace(Regex("\\s+"), "-")
                sb.appendLine("    ProxyJump $jumpAlias")
            }
            for (fw in forwardsByHostId[host.id].orEmpty()) {
                when (fw.type) {
                    PortForwardType.LOCAL ->
                        sb.appendLine("    LocalForward ${fw.bindHost}:${fw.bindPort} ${fw.targetHost}:${fw.targetPort}")
                    PortForwardType.REMOTE ->
                        sb.appendLine("    RemoteForward ${fw.bindHost}:${fw.bindPort} ${fw.targetHost}:${fw.targetPort}")
                    PortForwardType.DYNAMIC ->
                        sb.appendLine("    DynamicForward ${fw.bindHost}:${fw.bindPort}")
                }
            }
            sb.appendLine()
        }
        return sb.toString().trimEnd() + "\n"
    }

    private fun parseForwardSpec(type: PortForwardType, spec: String): ParsedForward? {
        val tokens = spec.split(Regex("\\s+"))
        if (tokens.size < 2) return null
        val (bindHost, bindPort) = parseHostPort(tokens[0], defaultHost = "127.0.0.1") ?: return null
        val (targetHost, targetPort) = parseHostPort(tokens[1], defaultHost = "127.0.0.1") ?: return null
        return ParsedForward(type, bindHost, bindPort, targetHost, targetPort)
    }

    private fun parseDynamicForwardSpec(spec: String): ParsedForward? {
        val token = spec.split(Regex("\\s+")).firstOrNull() ?: return null
        val (bindHost, bindPort) = parseHostPort(token, defaultHost = "127.0.0.1") ?: return null
        return ParsedForward(PortForwardType.DYNAMIC, bindHost, bindPort, "", 0)
    }

    private fun parseHostPort(raw: String, defaultHost: String): Pair<String, Int>? {
        val trimmed = raw.trim()
        val lastColon = trimmed.lastIndexOf(':')
        return if (lastColon >= 0) {
            val h = trimmed.substring(0, lastColon).ifBlank { defaultHost }
            val p = trimmed.substring(lastColon + 1).toIntOrNull() ?: return null
            if (p !in 1..65535) null else h to p
        } else {
            val p = trimmed.toIntOrNull() ?: return null
            if (p !in 1..65535) null else defaultHost to p
        }
    }
}
