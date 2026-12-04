package com.kmitchel.tether.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface HostProfileDao {
    @Query("SELECT * FROM host_profiles ORDER BY lastConnectedAt DESC, alias ASC")
    fun observeAll(): Flow<List<HostProfile>>

    @Query("SELECT * FROM host_profiles ORDER BY lastConnectedAt DESC, alias ASC")
    suspend fun getAll(): List<HostProfile>

    @Query("SELECT * FROM host_profiles WHERE id = :id")
    suspend fun getById(id: Long): HostProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(host: HostProfile): Long

    @Delete
    suspend fun delete(host: HostProfile)

    @Query("UPDATE host_profiles SET lastConnectedAt = :timestamp WHERE id = :id")
    suspend fun updateLastConnected(id: Long, timestamp: Long)
}

@Dao
interface SshKeyDao {
    @Query("SELECT * FROM ssh_keys ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SshKeyRecord>>

    @Query("SELECT * FROM ssh_keys WHERE id = :id")
    suspend fun getById(id: Long): SshKeyRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(key: SshKeyRecord): Long

    @Delete
    suspend fun delete(key: SshKeyRecord)
}

@Dao
interface KnownHostDao {
    @Query("SELECT * FROM known_hosts ORDER BY hostPort ASC")
    fun observeAll(): Flow<List<KnownHostEntry>>

    @Query("SELECT * FROM known_hosts WHERE hostPort = :hostPort")
    suspend fun getByHostPort(hostPort: String): KnownHostEntry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: KnownHostEntry)

    @Query("DELETE FROM known_hosts WHERE hostPort = :hostPort")
    suspend fun deleteByHostPort(hostPort: String)
}

@Dao
interface PortForwardDao {
    @Query("SELECT * FROM port_forwards WHERE hostId = :hostId ORDER BY id ASC")
    fun observeForHost(hostId: Long): Flow<List<PortForwardRule>>

    @Query("SELECT * FROM port_forwards WHERE hostId = :hostId ORDER BY id ASC")
    suspend fun getForHost(hostId: Long): List<PortForwardRule>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: PortForwardRule): Long

    @Delete
    suspend fun delete(rule: PortForwardRule)

    @Query("DELETE FROM port_forwards WHERE hostId = :hostId")
    suspend fun deleteForHost(hostId: Long)
}

@Dao
interface CommandSnippetDao {
    @Query("SELECT * FROM command_snippets ORDER BY updatedAt DESC, title ASC")
    fun observeAll(): Flow<List<CommandSnippet>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(snippet: CommandSnippet): Long

    @Delete
    suspend fun delete(snippet: CommandSnippet)
}
