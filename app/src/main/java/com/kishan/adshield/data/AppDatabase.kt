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

@Entity(tableName = "blocklist_sources")
data class BlocklistSource(
    @PrimaryKey val url: String,
    val name: String,
    val isEnabled: Boolean = true,
    val ruleCount: Int = 0,
    val lastUpdated: Long = 0L
)

data class DomainStat(
    val domain: String,
    val count: Int
)

data class AppStat(
    val appName: String,
    val count: Int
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

    // Blocklist Sources
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSource(source: BlocklistSource)

    @Delete
    suspend fun deleteSource(source: BlocklistSource)

    @Query("SELECT * FROM blocklist_sources ORDER BY name ASC")
    fun getAllSources(): Flow<List<BlocklistSource>>

    @Query("SELECT * FROM blocklist_sources")
    suspend fun getAllSourcesSync(): List<BlocklistSource>

    @Query("UPDATE blocklist_sources SET ruleCount = :count, lastUpdated = :timestamp WHERE url = :url")
    suspend fun updateSourceRuleCount(url: String, count: Int, timestamp: Long)

    // Visual Analytics & Top Tracking Apps
    @Query("SELECT domain, COUNT(*) as count FROM dns_logs WHERE isBlocked = 1 GROUP BY domain ORDER BY count DESC LIMIT :limit")
    fun getTopBlockedDomains(limit: Int = 5): Flow<List<DomainStat>>

    @Query("SELECT appName, COUNT(*) as count FROM dns_logs WHERE isBlocked = 1 AND appName != 'Android System' GROUP BY appName ORDER BY count DESC LIMIT :limit")
    fun getTopTrackingApps(limit: Int = 5): Flow<List<AppStat>>
}

@Database(entities = [DnsLog::class, CustomRule::class, BlocklistSource::class], version = 3, exportSchema = false)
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
