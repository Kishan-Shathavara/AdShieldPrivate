package com.kishan.adshield.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "dns_logs",
    indices = [Index("isBlocked"), Index("timestamp"), Index("reason")]
)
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

    @Insert
    suspend fun insertLogs(logs: List<DnsLog>)

    @Query("SELECT * FROM dns_logs ORDER BY timestamp DESC LIMIT 400")
    fun getRecentLogs(): Flow<List<DnsLog>>

    @Query("SELECT * FROM dns_logs WHERE reason = 'AI-DETECTED' ORDER BY timestamp DESC LIMIT 400")
    fun getRecentAiLogs(): Flow<List<DnsLog>>

    // Accessibility ad-skips are stored as isBlocked rows too; keep them out of DNS statistics.
    @Query("SELECT COUNT(*) FROM dns_logs WHERE isBlocked = 1 AND reason != 'ACCESSIBILITY-SKIP'")
    fun getBlockedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM dns_logs WHERE isBlocked = 0")
    fun getAllowedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM custom_rules WHERE source = 'AUTO-DETECTED'")
    fun getAutoDetectedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM dns_logs WHERE reason = 'ACCESSIBILITY-SKIP'")
    fun getYtSkippedCount(): Flow<Int>

    @Query("DELETE FROM dns_logs")
    suspend fun clearLogs()

    @Query("DELETE FROM dns_logs WHERE timestamp < :cutoff")
    suspend fun deleteLogsOlderThan(cutoff: Long)

    /** Hard cap so the table (and the live statistics queries) can never grow without bound. */
    @Query("DELETE FROM dns_logs WHERE id NOT IN (SELECT id FROM dns_logs ORDER BY id DESC LIMIT :keep)")
    suspend fun trimLogsTo(keep: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRule(rule: CustomRule)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRuleIgnore(rule: CustomRule)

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
    @Query("SELECT domain, COUNT(*) as count FROM dns_logs WHERE isBlocked = 1 AND reason != 'ACCESSIBILITY-SKIP' GROUP BY domain ORDER BY count DESC LIMIT 5")
    fun getTopBlockedDomains(): Flow<List<DomainStat>>

    @Query("SELECT appName, COUNT(*) as count FROM dns_logs WHERE isBlocked = 1 AND reason != 'ACCESSIBILITY-SKIP' AND appName != 'Android System' GROUP BY appName ORDER BY count DESC LIMIT 5")
    fun getTopTrackingApps(): Flow<List<AppStat>>
}

// NOTE: the database file keeps its historical name so existing installs keep their data.
// It is NOT encrypted - which is why backups are disabled in the manifest and logs are pruned.
@Database(
    entities = [DnsLog::class, CustomRule::class, BlocklistSource::class],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AdShieldDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /** 3 -> 4: indices that keep the live statistics queries fast. User rules/sources are preserved. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dns_logs_isBlocked` ON `dns_logs` (`isBlocked`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dns_logs_timestamp` ON `dns_logs` (`timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dns_logs_reason` ON `dns_logs` (`reason`)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "adshield_secure_db"
                )
                    .addMigrations(MIGRATION_3_4)
                    // Only truly ancient schemas are wiped; future bumps need a real Migration.
                    .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
