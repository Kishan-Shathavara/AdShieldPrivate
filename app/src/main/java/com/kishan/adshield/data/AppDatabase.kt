package com.kishan.adshield.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "dns_logs")
data class DnsLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val appName: String,
    val packageName: String = "",
    val isBlocked: Boolean,
    val reason: String = "BLOCKLIST",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_rules")
data class CustomRule(
    @PrimaryKey val domain: String,
    val isBlocked: Boolean,
    val source: String = "USER"
)

@Dao
interface AdShieldDao {
    @Insert
    suspend fun insertLog(log: DnsLog)

    @Query("SELECT * FROM dns_logs ORDER BY timestamp DESC LIMIT 400")
    fun getRecentLogs(): Flow<List<DnsLog>>

    @Query("SELECT COUNT(*) FROM dns_logs WHERE isBlocked = 1")
    fun getBlockedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM dns_logs WHERE isBlocked = 0")
    fun getAllowedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM custom_rules WHERE source = 'AUTO-DETECTED'")
    fun getAutoDetectedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM dns_logs WHERE reason = 'ACCESSIBILITY-SKIP'")
    fun getYtSkippedCount(): Flow<Int>

    @Query("DELETE FROM dns_logs")
    suspend fun clearLogs()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRule(rule: CustomRule)

    @Delete
    suspend fun deleteRule(rule: CustomRule)

    @Query("SELECT * FROM custom_rules ORDER BY source ASC, domain ASC")
    fun getAllRules(): Flow<List<CustomRule>>

    @Query("SELECT * FROM custom_rules")
    suspend fun getAllRulesSync(): List<CustomRule>

    @Query("DELETE FROM custom_rules WHERE source = 'AUTO-DETECTED'")
    suspend fun deleteAutoDetectedRules()
}

@Database(entities = [DnsLog::class, CustomRule::class], version = 2, exportSchema = false)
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
                    "adshield_secure_db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
