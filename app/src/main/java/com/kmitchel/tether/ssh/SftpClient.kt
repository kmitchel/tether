package com.kmitchel.tether.ssh

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

data class SftpEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val permissions: String,
    val modifiedEpochSec: Long,
)

/**
 * Suspend-friendly SFTP client wrapping JSch [ChannelSftp].
 */
class SftpClient(private val session: Session) {

    private var channel: ChannelSftp? = null

    private suspend fun ensureConnected(): ChannelSftp = withContext(Dispatchers.IO) {
        val existing = channel
        if (existing != null && existing.isConnected) return@withContext existing
        val ch = session.openChannel("sftp") as ChannelSftp
        ch.connect(15_000)
        channel = ch
        ch
    }

    suspend fun pwd(): String = withContext(Dispatchers.IO) {
        ensureConnected().pwd()
    }

    suspend fun listDir(path: String): List<SftpEntry> = withContext(Dispatchers.IO) {
        val sftp = ensureConnected()
        val raw = sftp.ls(path)
        val entries = mutableListOf<SftpEntry>()
        val normalizedBase = if (path == "/") "" else path.trimEnd('/')
        for (item in raw) {
            val entry = item as? ChannelSftp.LsEntry ?: continue
            val name = entry.filename
            if (name == "." || name == "..") continue
            val attrs = entry.attrs
            entries.add(
                SftpEntry(
                    name = name,
                    path = "$normalizedBase/$name",
                    isDirectory = attrs.isDir,
                    sizeBytes = attrs.size,
                    permissions = attrs.permissionsString,
                    modifiedEpochSec = attrs.mTime.toLong(),
                ),
            )
        }
        entries.sortedWith(compareByDescending<SftpEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    suspend fun mkdir(path: String) = withContext(Dispatchers.IO) {
        ensureConnected().mkdir(path)
    }

    suspend fun rename(oldPath: String, newPath: String) = withContext(Dispatchers.IO) {
        ensureConnected().rename(oldPath, newPath)
    }

    suspend fun delete(path: String, isDirectory: Boolean) = withContext(Dispatchers.IO) {
        val sftp = ensureConnected()
        if (isDirectory) {
            sftp.rmdir(path)
        } else {
            sftp.rm(path)
        }
    }

    suspend fun upload(remotePath: String, input: InputStream) = withContext(Dispatchers.IO) {
        ensureConnected().put(input, remotePath)
    }

    suspend fun download(remotePath: String, output: OutputStream) = withContext(Dispatchers.IO) {
        ensureConnected().get(remotePath, output)
    }

    suspend fun readTextPreview(remotePath: String, maxBytes: Int = 65_536): String = withContext(Dispatchers.IO) {
        val sftp = ensureConnected()
        val out = ByteArrayOutputStream()
        sftp.get(remotePath).use { stream ->
            val buf = ByteArray(4096)
            var total = 0
            while (total < maxBytes) {
                val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
                if (read <= 0) break
                out.write(buf, 0, read)
                total += read
            }
        }
        out.toString(Charsets.UTF_8.name())
    }

    fun close() {
        runCatching { channel?.disconnect() }
        channel = null
    }
}
