package com.kmitchel.tether.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class TetherConverters {
    @TypeConverter
    fun fromAuthType(v: AuthType): String = v.name

    @TypeConverter
    fun toAuthType(v: String): AuthType = AuthType.valueOf(v)

    @TypeConverter
    fun fromKeyAlg(v: SshKeyAlgorithm): String = v.name

    @TypeConverter
    fun toKeyAlg(v: String): SshKeyAlgorithm = SshKeyAlgorithm.valueOf(v)

    @TypeConverter
    fun fromForwardType(v: PortForwardType): String = v.name

    @TypeConverter
    fun toForwardType(v: String): PortForwardType = PortForwardType.valueOf(v)
}

@Database(
    entities = [
        HostProfile::class,
        SshKeyRecord::class,
        KnownHostEntry::class,
        PortForwardRule::class,
        CommandSnippet::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(TetherConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun hostProfileDao(): HostProfileDao
    abstract fun sshKeyDao(): SshKeyDao
    abstract fun knownHostDao(): KnownHostDao
    abstract fun portForwardDao(): PortForwardDao
    abstract fun commandSnippetDao(): CommandSnippetDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "tether.db",
                ).build().also { instance = it }
            }
        }
    }
}
