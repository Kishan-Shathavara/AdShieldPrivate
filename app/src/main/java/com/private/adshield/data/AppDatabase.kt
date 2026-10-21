package com.private.adshield.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "dns_logs")
data class DnsLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val appName: String,
    val packageName: String,
    val isBlocked: Boolean,
    val type: String = "DNS", // "DNS" or "YOUTUBE"
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_rules")
data class CustomRule(
    @PrimaryKey val domain: String,
    val isBlocked: Boolean // true = blacklist, false = whitelist
)

@Dao
interface AdShieldDao {
    @Insert
    suspend fun insertLog(log: DnsLog)

    @Query("SELECT * FROM dns_logs ORDER BY timestamp DESC LIMIT 300")
    fun getRecentLogs(): Flow<List<DnsLog>>

    @Query("SELECT COUNT(*) FROM dns_logs WHERE isBlocked = 1")
    fun getBlockedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM dns_logs WHERE isBlocked = 0")
    fun getAllowedCount(): Flow<Int>

    @Query("DELETE FROM dns_logs")
    suspend fun clearLogs()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRule(rule: CustomRule)

    @Delete
    suspend fun deleteRule(rule: CustomRule)

    @Query("SELECT * FROM custom_rules")
    fun getAllRules(): Flow<List<CustomRule>>

    @Query("SELECT * FROM custom_rules")
    suspend fun getAllRulesSync(): List<CustomRule>
}

@Database(entities = [DnsLog::class, CustomRule::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AdShieldDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "adshield_db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
