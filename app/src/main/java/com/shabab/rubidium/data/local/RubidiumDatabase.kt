package com.shabab.rubidium.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Slice 0 — Room database (W9.1's entities live here from the start).
 *
 * Only the battery-samples table exists so far: the battery monitor service
 * writes one row per significant battery change, and the real battery
 * repositories read history from it. Later slices add their own tables
 * (W9: alarms, data usage; W10: reports) by bumping [DATABASE_VERSION]
 * with a migration — never by wiping user data.
 */
@Entity(tableName = "battery_samples")
data class BatterySampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Wall-clock time of the sample. */
    val timestampEpochMs: Long,
    /** Battery level 0..100 at sample time. */
    val levelPercent: Int,
    val isCharging: Boolean,
    /** Cell temperature in °C, null when the broadcast has none. */
    val tempC: Float?,
    /** Terminal voltage in mV, -1 when the broadcast has none. */
    val voltageMv: Int,
    /** Instantaneous current in mA (negative = discharging), null when unknown. */
    val currentMa: Int?,
    /** Whether the screen was on at sample time (drives active/idle drain split). */
    val screenOn: Boolean,
    /**
     * W9.1 — `SystemClock.elapsedRealtime()` at sample time. Null on rows
     * written before W9.1 (their intervals fall back to wall-clock spans).
     */
    val elapsedRealtimeMs: Long? = null,
    /** W9.1 — `SystemClock.uptimeMillis()` at sample time (null pre-W9.1). */
    val uptimeMs: Long? = null,
    /** W9.1 — BATTERY_PROPERTY_CHARGE_COUNTER in µAh (null when the gauge hides it). */
    val chargeCounterUah: Int? = null,
    /** W9.1 — EXTRA_PLUGGED bitmask at sample time (null pre-W9.1). */
    val plugged: Int? = null,
    /** W9.1 — EXTRA_STATUS at sample time (null pre-W9.1). */
    val status: Int? = null
)

@Dao
interface BatterySampleDao {

    @Insert
    suspend fun insert(sample: BatterySampleEntity)

    /** Samples from [since] onwards, oldest first. Backed by a Flow so the battery stats screen updates live. */
    @Query("SELECT * FROM battery_samples WHERE timestampEpochMs >= :since ORDER BY timestampEpochMs ASC")
    fun observeSince(since: Long): Flow<List<BatterySampleEntity>>

    @Query("SELECT * FROM battery_samples ORDER BY timestampEpochMs DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<BatterySampleEntity>

    @Query("SELECT * FROM battery_samples ORDER BY timestampEpochMs DESC LIMIT 1")
    suspend fun lastSample(): BatterySampleEntity?

    @Query("SELECT * FROM battery_samples WHERE timestampEpochMs >= :since ORDER BY timestampEpochMs ASC")
    suspend fun since(since: Long): List<BatterySampleEntity>

    @Query(
        "SELECT * FROM battery_samples WHERE timestampEpochMs >= :from " +
            "AND timestampEpochMs <= :to ORDER BY timestampEpochMs ASC"
    )
    suspend fun between(from: Long, to: Long): List<BatterySampleEntity>

    @Query("DELETE FROM battery_samples WHERE timestampEpochMs < :before")
    suspend fun pruneOlderThan(before: Long)

    @Query("DELETE FROM battery_samples")
    suspend fun clearAll()
}

/**
 * W9.1 — one closed screen/plug interval. Closed by the engine when the
 * screen or plug state changes, on service stop, and on ACTION_SHUTDOWN.
 * `dElapsedMs` is wall-clock length; `dUptimeMs` is the uptime delta —
 * uptime freezes while suspended, so `dElapsedMs − dUptimeMs` inside a
 * SCREEN_OFF interval is deep-sleep time. `start/endLevelFrac` are 0..1
 * fractions (counter-based when the gauge reports one).
 */
@Entity(tableName = "battery_intervals")
data class BatteryIntervalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTs: Long,
    val endTs: Long,
    /** "SCREEN_ON" or "SCREEN_OFF". */
    val kind: String,
    /** True when a charger was connected for (essentially) the whole interval. */
    val plugged: Boolean,
    val startLevelFrac: Float,
    val endLevelFrac: Float,
    val dElapsedMs: Long,
    val dUptimeMs: Long,
    /** True when the fractions came from BATTERY_PROPERTY_CHARGE_COUNTER. */
    val levelFromCounter: Boolean
)

@Dao
interface BatteryIntervalDao {

    @Insert
    suspend fun insert(interval: BatteryIntervalEntity): Long

    @Query("SELECT * FROM battery_intervals WHERE endTs >= :since ORDER BY startTs ASC")
    suspend fun since(since: Long): List<BatteryIntervalEntity>

    /** Intervals overlapping [from, to] (history screen-on share, morning report). */
    @Query(
        "SELECT * FROM battery_intervals WHERE endTs >= :from " +
            "AND startTs <= :to ORDER BY startTs ASC"
    )
    suspend fun between(from: Long, to: Long): List<BatteryIntervalEntity>

    @Query("SELECT * FROM battery_intervals ORDER BY endTs DESC LIMIT 1")
    suspend fun lastInterval(): BatteryIntervalEntity?

    @Query("DELETE FROM battery_intervals WHERE endTs < :before")
    suspend fun pruneOlderThan(before: Long)

    @Query("DELETE FROM battery_intervals")
    suspend fun clearAll()
}

/**
 * W9.1 — window baselines. One row per kind; upsert replaces the previous
 * start. SINCE_BOOT is deliberately NOT stored here: it is always
 * `now − elapsedRealtime`, so deriving it at query time can never go
 * stale across a reboot (see docs/blockers.md, W9.1).
 */
@Entity(tableName = "battery_baselines")
data class BatteryBaselineEntity(
    @PrimaryKey val kind: String,
    val startTs: Long,
    val startElapsedMs: Long,
    val startUptimeMs: Long,
    val startLevelFrac: Float
)

@Dao
interface BatteryBaselineDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(baseline: BatteryBaselineEntity)

    @Query("SELECT * FROM battery_baselines WHERE kind = :kind")
    suspend fun get(kind: String): BatteryBaselineEntity?

    @Query("SELECT * FROM battery_baselines")
    suspend fun getAll(): List<BatteryBaselineEntity>

    @Query("DELETE FROM battery_baselines")
    suspend fun clearAll()
}

/**
 * W9.1 — one charge or discharge session. A session opens when the
 * charging state flips and closes on the opposite flip; `endTs` is null
 * while it is still open (a killed service resumes it from this row).
 * `chartPointsJson` holds the compact ≤120-point level curve
 * (`ts:frac;…`, see [com.shabab.rubidium.data.real.battery.engine.BatteryMathOps]),
 * filled in when the session closes from the samples inside it.
 * `avgPowerWatts` is the mean |current| × voltage over the session's
 * charging samples (charge sessions only, null otherwise).
 */
@Entity(tableName = "battery_sessions")
data class BatterySessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "CHARGE" or "DISCHARGE". */
    val kind: String,
    val startTs: Long,
    /** Null while the session is still open. */
    val endTs: Long?,
    val startLevelFrac: Float,
    /** Null while open; the level fraction at close. */
    val endLevelFrac: Float?,
    val avgPowerWatts: Float?,
    val chartPointsJson: String
)

@Dao
interface BatterySessionDao {

    @Insert
    suspend fun insert(session: BatterySessionEntity): Long

    @Query("UPDATE battery_sessions SET endTs = :endTs, endLevelFrac = :endLevelFrac, avgPowerWatts = :avgPowerWatts, chartPointsJson = :chartPointsJson WHERE id = :id")
    suspend fun closeSession(
        id: Long,
        endTs: Long,
        endLevelFrac: Float,
        avgPowerWatts: Float?,
        chartPointsJson: String
    )

    @Query("SELECT * FROM battery_sessions WHERE endTs IS NULL ORDER BY startTs DESC LIMIT 1")
    suspend fun openSession(): BatterySessionEntity?

    @Query(
        "SELECT * FROM battery_sessions WHERE kind = 'CHARGE' AND endTs IS NOT NULL " +
            "ORDER BY endTs DESC LIMIT 1"
    )
    suspend fun lastCompletedChargeSession(): BatterySessionEntity?

    @Query("SELECT * FROM battery_sessions ORDER BY startTs DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<BatterySessionEntity>

    /** Most recent completed charge sessions (health estimate input). */
    @Query(
        "SELECT * FROM battery_sessions WHERE kind = 'CHARGE' AND endTs IS NOT NULL " +
            "ORDER BY endTs DESC LIMIT :limit"
    )
    suspend fun recentCompletedCharge(limit: Int): List<BatterySessionEntity>

    /**
     * W9.6 — completed charge sessions overlapping [from, to] (the daily
     * snapshot's charge-session count for one local day). A session that
     * started before the day and ended inside it counts; an open session
     * does not (it has no end yet).
     */
    @Query(
        "SELECT * FROM battery_sessions WHERE kind = 'CHARGE' AND endTs IS NOT NULL " +
            "AND startTs < :to AND endTs >= :from ORDER BY startTs ASC"
    )
    suspend fun completedChargeBetween(from: Long, to: Long): List<BatterySessionEntity>

    @Query("SELECT * FROM battery_sessions WHERE id = :id")
    suspend fun getById(id: Long): BatterySessionEntity?

    /** Re-inserts a session with its original id (history Undo). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntity(session: BatterySessionEntity)

    @Query("DELETE FROM battery_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM battery_sessions")
    suspend fun clearAll()
}

/**
 * W3.4 — one row per thermal status change observed while the Thermal
 * module was visible. The event log spans the app lifetime (and
 * survives restarts) even though the PowerManager listener only runs
 * while the module is visible.
 */
@Entity(tableName = "thermal_events")
data class ThermalEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampEpochMs: Long,
    /** Severity level name before the change (e.g. "NONE"). */
    val fromSeverity: String,
    /** Severity level name after the change (e.g. "SEVERE"). */
    val toSeverity: String,
    /** Exact PowerManager name for Critical/Emergency/Shutdown, else null. */
    val exactStatusName: String?,
    /** Hottest zone's friendly name at the moment of the change. */
    val zoneName: String,
    val peakTempC: Float,
    /** Peak minus the hottest temp at the previous event (0 for the first). */
    val deltaC: Float
)

@Dao
interface ThermalEventDao {

    @Insert
    suspend fun insert(event: ThermalEventEntity)

    /** Newest first. */
    @Query("SELECT * FROM thermal_events ORDER BY timestampEpochMs DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<ThermalEventEntity>

    /** Keep only the newest [limit] rows. */
    @Query(
        "DELETE FROM thermal_events WHERE id NOT IN " +
            "(SELECT id FROM thermal_events ORDER BY timestampEpochMs DESC LIMIT :limit)"
    )
    suspend fun pruneKeepLatest(limit: Int)

    @Query("DELETE FROM thermal_events")
    suspend fun clearAll()
}

/**
 * W8.2 — one row per item moved to the app's trash
 * (`<volumeRoot>/.RubidiumTrash/<yyyyMMdd>/<uuid>_<name>`).
 * The trash dir is the truth on disk; this table is the index that lets
 * Undo restore to the exact original path and the daily purge find
 * expired items. 30-day retention; see [com.shabab.rubidium.data.real.files.FileIndexMath.TRASH_RETENTION_DAYS].
 */
@Entity(tableName = "trash_items")
data class TrashItemEntity(
    @PrimaryKey val id: String,
    val originalPath: String,
    val trashPath: String,
    val name: String,
    val sizeBytes: Long,
    val isDir: Boolean,
    val deletedAtMs: Long,
    val volumeRoot: String
)

@Dao
interface TrashDao {

    @Insert
    suspend fun insert(item: TrashItemEntity)

    @Insert
    suspend fun insertAll(items: List<TrashItemEntity>)

    @Query("SELECT * FROM trash_items WHERE id = :id")
    suspend fun getById(id: String): TrashItemEntity?

    @Query("SELECT * FROM trash_items ORDER BY deletedAtMs DESC")
    suspend fun getAll(): List<TrashItemEntity>

    @Query("SELECT * FROM trash_items WHERE deletedAtMs < :before")
    suspend fun olderThan(before: Long): List<TrashItemEntity>

    @Query("DELETE FROM trash_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM trash_items")
    suspend fun deleteAll()

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM trash_items")
    suspend fun totalSizeBytes(): Long
}

/**
 * W8.3 — one row per file whose hash was computed during a duplicate scan.
 * A row is reusable only while (sizeBytes, modifiedMillis) are unchanged
 * ([DuplicateMath.isCacheValid]); the repository deletes rows for paths
 * the latest scan no longer sees, so a deleted file's hash never haunts
 * a later scan.
 */
@Entity(tableName = "file_hash")
data class FileHashEntity(
    @PrimaryKey val path: String,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    /** Stage 2 partial hash (first/last 4 KB + size), null when never computed. */
    val partialHash: String?,
    /** Stage 3 full SHA-256, null when the file never survived stage 2. */
    val fullHash: String?
)

@Dao
interface FileHashDao {

    @Query("SELECT * FROM file_hash WHERE path = :path")
    suspend fun getByPath(path: String): FileHashEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<FileHashEntity>)

    @Query("SELECT path FROM file_hash")
    suspend fun getAllPaths(): List<String>

    @Query("DELETE FROM file_hash WHERE path IN (:paths)")
    suspend fun deleteByPaths(paths: List<String>)

    @Query("DELETE FROM file_hash")
    suspend fun clearAll()
}

/**
 * W8.5 — one row per screenshot whose perceptual hash was computed.
 * The row is reusable only while (sizeBytes, dateModifiedMillis) are
 * unchanged; a shot whose file changed is re-hashed on the next scan.
 * The id is the MediaStore content URI string (stable across rescans).
 */
@Entity(tableName = "shot_hash")
data class ShotHashEntity(
    @PrimaryKey val id: String,
    val sizeBytes: Long,
    val dateModifiedMillis: Long,
    /** The 64-bit dHash (see [com.shabab.rubidium.data.real.screenshots.ScreenshotMath]). */
    val dhash: Long,
    /** Luminance variance of the 32×32 decode (junk rule). */
    val variance: Double,
    /** Luminance mean of the 32×32 decode (junk rule). */
    val mean: Double
)

@Dao
interface ShotHashDao {

    @Query("SELECT * FROM shot_hash WHERE id = :id")
    suspend fun getById(id: String): ShotHashEntity?

    @Query("SELECT * FROM shot_hash")
    suspend fun getAll(): List<ShotHashEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ShotHashEntity>)

    @Query("SELECT id FROM shot_hash")
    suspend fun getAllIds(): List<String>

    @Query("DELETE FROM shot_hash WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM shot_hash")
    suspend fun clearAll()
}

/**
 * W8.5 — one row per screenshot moved by Organize, so the organize
 * Undo can restore the previous RELATIVE_PATH. Only the latest move
 * per shot is kept (an organize that moves a shot twice overwrites
 * the older row's meaning — the repository deletes the old row first).
 */
@Entity(tableName = "shot_move_log")
data class ShotMoveLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val shotId: String,
    val oldRelativePath: String,
    val newRelativePath: String,
    val movedAtMs: Long
)

@Dao
interface ShotMoveLogDao {

    @Insert
    suspend fun insert(item: ShotMoveLogEntity): Long

    @Query("SELECT * FROM shot_move_log WHERE shotId = :shotId ORDER BY movedAtMs DESC LIMIT 1")
    suspend fun latestByShotId(shotId: String): ShotMoveLogEntity?

    @Query("DELETE FROM shot_move_log WHERE shotId IN (:shotIds)")
    suspend fun deleteByShotIds(shotIds: List<String>)

    @Query("DELETE FROM shot_move_log")
    suspend fun clearAll()
}

/**
 * W9.4 — one cached completed day of device data totals.
 * The day key is the local-midnight epoch ms of the day (device zone);
 * today is never cached (its value is still growing — a partial
 * total cached today would be read back tomorrow as the full day).
 * A row is written only when the mobile query was NOT Limited: a
 * Limited day's mobile bytes read 0, which is not a real total.
 */
@Entity(tableName = "data_usage_day")
data class DataUsageDayEntity(
    /** Local-midnight epoch ms of the cached day. */
    @PrimaryKey val dayStartMs: Long,
    val wifiBytes: Long,
    val mobileBytes: Long
)

@Dao
interface DataUsageDayDao {

    @Query("SELECT * FROM data_usage_day WHERE dayStartMs = :dayStartMs")
    suspend fun get(dayStartMs: Long): DataUsageDayEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(day: DataUsageDayEntity)

    @Query("SELECT * FROM data_usage_day WHERE dayStartMs >= :from AND dayStartMs < :to ORDER BY dayStartMs ASC")
    suspend fun range(from: Long, to: Long): List<DataUsageDayEntity>

    @Query("DELETE FROM data_usage_day WHERE dayStartMs < :before")
    suspend fun pruneOlderThan(before: Long)

    @Query("DELETE FROM data_usage_day")
    suspend fun clearAll()
}

/**
 * W9.6 — one daily battery snapshot, written by DailyBatterySnapshotWorker.
 *
 * One row per local day (key = the day's local-midnight epoch ms, device
 * zone); the worker upserts, so a re-run on the same day replaces the
 * row instead of duplicating it. Daily aggregates are kept forever
 * (W9.1 retention: raw samples 14 days, intervals 90 days, daily rows
 * forever). `cyclesAdded` is null when the cycle count is unavailable
 * on this phone (EXTRA_CYCLE_COUNT, API 34) or this is the first row;
 * `cycleCountAtSnapshot` is the absolute count the delta was computed
 * from (internal anchor, not shown). `estCapacityUah` is the W9.3
 * session-median estimate in µAh, null until ≥ 2 valid charge sessions.
 */
@Entity(tableName = "battery_daily")
data class BatteryDailyEntity(
    /** Local-midnight epoch ms of the day (device zone). */
    @PrimaryKey val dayStartMs: Long,
    val startLevelPct: Int,
    val endLevelPct: Int,
    /** Completed charge sessions overlapping the day. */
    val chargeSessions: Int,
    /** Whole cycles added during the day, null when unknowable. */
    val cyclesAdded: Float?,
    val minTempC: Float?,
    val maxTempC: Float?,
    /** Median session capacity estimate in µAh, null until estimable. */
    val estCapacityUah: Long?,
    /** Clipped sums of the day's closed intervals, by kind. */
    val screenOnMs: Long,
    val screenOffMs: Long,
    /** Absolute cycle count at snapshot time (anchor for cyclesAdded). */
    val cycleCountAtSnapshot: Int?
)

@Dao
interface BatteryDailyDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: BatteryDailyEntity)

    @Query("SELECT * FROM battery_daily WHERE dayStartMs = :dayStartMs")
    suspend fun get(dayStartMs: Long): BatteryDailyEntity?

    /** Newest first (the Battery log's 30-day trend + entries). */
    @Query("SELECT * FROM battery_daily ORDER BY dayStartMs DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<BatteryDailyEntity>

    @Query("SELECT * FROM battery_daily WHERE dayStartMs >= :from AND dayStartMs < :to ORDER BY dayStartMs ASC")
    suspend fun range(from: Long, to: Long): List<BatteryDailyEntity>

    /** Latest row before [dayStartMs] (the cycle-count anchor lookup). */
    @Query("SELECT * FROM battery_daily WHERE dayStartMs < :dayStartMs ORDER BY dayStartMs DESC LIMIT 1")
    suspend fun latestBefore(dayStartMs: Long): BatteryDailyEntity?

    @Query("DELETE FROM battery_daily")
    suspend fun clearAll()
}

/**
 * W10.1 — one generated report, for the Report Builder history list.
 * `uri` is the FileProvider content URI of the cached file (null when
 * the file was never written, e.g. a text-only Copy); `fileName` is
 * the file's name inside cacheDir/reports/ so Delete can remove it
 * even after the URI is stale. `modules` is the comma-joined module
 * ids, in selection order.
 */
@Entity(tableName = "report_history")
data class ReportHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    /** LabReportFormat.name. */
    val format: String,
    val modules: String,
    val sizeBytes: Long,
    val includedSensitive: Boolean,
    val uri: String?,
    val fileName: String
)

@Dao
interface ReportHistoryDao {

    @Insert
    suspend fun insert(entry: ReportHistoryEntity): Long

    /** Newest first (the history list). */
    @Query("SELECT * FROM report_history ORDER BY ts DESC")
    fun observeAll(): Flow<List<ReportHistoryEntity>>

    @Query("SELECT * FROM report_history WHERE id = :id")
    suspend fun getById(id: Long): ReportHistoryEntity?

    @Query("DELETE FROM report_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM report_history")
    suspend fun clearAll()
}

/**
 * W10.2 — one backed-up app version (the Restore-tab index).
 *
 * One row per package+versionCode (enforced by the repository's
 * REPLACE insert, not by a unique index — a re-backup of the same
 * version replaces the row). [folderUri] is the backup folder: a
 * `content://` tree-document Uri for a SAF destination, or a plain
 * `file://`-less absolute path for an all-files-access destination.
 * The Restore tab lists from here AND re-scans the destination folder
 * for manifest.json files (to recover after a reinstall, when Room is
 * gone) and dedupes by package+versionCode.
 */
@Entity(tableName = "backup_index")
data class BackupIndexEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pkg: String,
    val label: String,
    val versionName: String,
    val versionCode: Int,
    val sizeBytes: Long,
    val createdAt: Long,
    val folderUri: String,
    val folderName: String,
    val hasSplits: Boolean
)

@Dao
interface BackupIndexDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: BackupIndexEntity): Long

    /** Newest first (the Restore tab). */
    @Query("SELECT * FROM backup_index ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BackupIndexEntity>>

    @Query("SELECT * FROM backup_index ORDER BY createdAt DESC")
    suspend fun all(): List<BackupIndexEntity>

    @Query("SELECT * FROM backup_index WHERE pkg = :pkg ORDER BY createdAt DESC")
    suspend fun forPackage(pkg: String): List<BackupIndexEntity>

    @Query("SELECT * FROM backup_index WHERE pkg = :pkg ORDER BY createdAt DESC LIMIT 1")
    suspend fun latestForPackage(pkg: String): BackupIndexEntity?

    @Query("SELECT * FROM backup_index WHERE id = :id")
    suspend fun getById(id: Long): BackupIndexEntity?

    @Query("DELETE FROM backup_index WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM backup_index WHERE pkg = :pkg AND versionCode = :versionCode")
    suspend fun deleteByPackageAndVersion(pkg: String, versionCode: Int)

    @Query("DELETE FROM backup_index")
    suspend fun clearAll()
}

/**
 * W11.1 — one privileged change (the audit log).
 *
 * Every `PrivilegedShell.exec` writes one row, success or failure.
 * [command] is the stable command name (`AllowedCommand.commandName`),
 * [args] the argv joined with spaces (argv elements never contain
 * spaces — the validator rejects them — so the join is unambiguous),
 * [result] is `ShellResult.summary()` (`exit=0` or
 * `exit=N: <first stderr line>`), and [undoCommand] the inverse
 * command's argv (same join) or null when the undo needs runtime
 * state. The table is pruned to the newest 500 rows on every insert.
 */
@Entity(tableName = "power_log")
data class PowerLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val command: String,
    val args: String,
    val result: String,
    val undoCommand: String?
)

@Dao
interface PowerLogDao {

    @Insert
    suspend fun insert(entry: PowerLogEntity): Long

    /** Newest first (the W11.2 History list). */
    @Query("SELECT * FROM power_log ORDER BY ts DESC LIMIT 500")
    fun observeAll(): Flow<List<PowerLogEntity>>

    @Query("SELECT * FROM power_log ORDER BY ts DESC LIMIT :limit")
    suspend fun latest(limit: Int): List<PowerLogEntity>

    @Query("DELETE FROM power_log WHERE id NOT IN (SELECT id FROM power_log ORDER BY ts DESC LIMIT 500)")
    suspend fun prune()

    @Query("DELETE FROM power_log")
    suspend fun clearAll()
}

@Database(
    entities = [BatterySampleEntity::class, ThermalEventEntity::class, TrashItemEntity::class, FileHashEntity::class, ShotHashEntity::class, ShotMoveLogEntity::class, BatteryIntervalEntity::class, BatteryBaselineEntity::class, BatterySessionEntity::class, DataUsageDayEntity::class, BatteryDailyEntity::class, ReportHistoryEntity::class, BackupIndexEntity::class, PowerLogEntity::class],
    version = RubidiumDatabase.DATABASE_VERSION,
    exportSchema = false
)
abstract class RubidiumDatabase : RoomDatabase() {

    abstract fun batterySampleDao(): BatterySampleDao

    abstract fun batteryIntervalDao(): BatteryIntervalDao

    abstract fun batteryBaselineDao(): BatteryBaselineDao

    abstract fun batterySessionDao(): BatterySessionDao

    abstract fun batteryDailyDao(): BatteryDailyDao

    abstract fun thermalEventDao(): ThermalEventDao

    abstract fun trashDao(): TrashDao

    abstract fun fileHashDao(): FileHashDao

    abstract fun shotHashDao(): ShotHashDao

    abstract fun shotMoveLogDao(): ShotMoveLogDao

    abstract fun dataUsageDayDao(): DataUsageDayDao

    abstract fun reportHistoryDao(): ReportHistoryDao

    abstract fun backupIndexDao(): BackupIndexDao

    abstract fun powerLogDao(): PowerLogDao

    companion object {
        const val DATABASE_VERSION = 11
        private const val DATABASE_NAME = "rubidium.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `thermal_events` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`timestampEpochMs` INTEGER NOT NULL, " +
                        "`fromSeverity` TEXT NOT NULL, " +
                        "`toSeverity` TEXT NOT NULL, " +
                        "`exactStatusName` TEXT, " +
                        "`zoneName` TEXT NOT NULL, " +
                        "`peakTempC` REAL NOT NULL, " +
                        "`deltaC` REAL NOT NULL)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `trash_items` (" +
                        "`id` TEXT NOT NULL, " +
                        "`originalPath` TEXT NOT NULL, " +
                        "`trashPath` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`isDir` INTEGER NOT NULL, " +
                        "`deletedAtMs` INTEGER NOT NULL, " +
                        "`volumeRoot` TEXT NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `file_hash` (" +
                        "`path` TEXT NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`modifiedMillis` INTEGER NOT NULL, " +
                        "`partialHash` TEXT, " +
                        "`fullHash` TEXT, " +
                        "PRIMARY KEY(`path`))"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `shot_hash` (" +
                        "`id` TEXT NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`dateModifiedMillis` INTEGER NOT NULL, " +
                        "`dhash` INTEGER NOT NULL, " +
                        "`variance` REAL NOT NULL, " +
                        "`mean` REAL NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `shot_move_log` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`shotId` TEXT NOT NULL, " +
                        "`oldRelativePath` TEXT NOT NULL, " +
                        "`newRelativePath` TEXT NOT NULL, " +
                        "`movedAtMs` INTEGER NOT NULL)"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Extend battery_samples with the W9.1 timing/gauge columns.
                // All nullable, so pre-W9.1 rows stay valid.
                db.execSQL("ALTER TABLE `battery_samples` ADD COLUMN `elapsedRealtimeMs` INTEGER")
                db.execSQL("ALTER TABLE `battery_samples` ADD COLUMN `uptimeMs` INTEGER")
                db.execSQL("ALTER TABLE `battery_samples` ADD COLUMN `chargeCounterUah` INTEGER")
                db.execSQL("ALTER TABLE `battery_samples` ADD COLUMN `plugged` INTEGER")
                db.execSQL("ALTER TABLE `battery_samples` ADD COLUMN `status` INTEGER")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `battery_intervals` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`startTs` INTEGER NOT NULL, " +
                        "`endTs` INTEGER NOT NULL, " +
                        "`kind` TEXT NOT NULL, " +
                        "`plugged` INTEGER NOT NULL, " +
                        "`startLevelFrac` REAL NOT NULL, " +
                        "`endLevelFrac` REAL NOT NULL, " +
                        "`dElapsedMs` INTEGER NOT NULL, " +
                        "`dUptimeMs` INTEGER NOT NULL, " +
                        "`levelFromCounter` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `battery_baselines` (" +
                        "`kind` TEXT NOT NULL, " +
                        "`startTs` INTEGER NOT NULL, " +
                        "`startElapsedMs` INTEGER NOT NULL, " +
                        "`startUptimeMs` INTEGER NOT NULL, " +
                        "`startLevelFrac` REAL NOT NULL, " +
                        "PRIMARY KEY(`kind`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `battery_sessions` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`kind` TEXT NOT NULL, " +
                        "`startTs` INTEGER NOT NULL, " +
                        "`endTs` INTEGER, " +
                        "`startLevelFrac` REAL NOT NULL, " +
                        "`endLevelFrac` REAL, " +
                        "`avgPowerWatts` REAL, " +
                        "`chartPointsJson` TEXT NOT NULL)"
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // W9.4: per-day device data-total cache (completed days only).
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `data_usage_day` (" +
                        "`dayStartMs` INTEGER NOT NULL, " +
                        "`wifiBytes` INTEGER NOT NULL, " +
                        "`mobileBytes` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`dayStartMs`))"
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // W9.6: one daily battery snapshot row per local day.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `battery_daily` (" +
                        "`dayStartMs` INTEGER NOT NULL, " +
                        "`startLevelPct` INTEGER NOT NULL, " +
                        "`endLevelPct` INTEGER NOT NULL, " +
                        "`chargeSessions` INTEGER NOT NULL, " +
                        "`cyclesAdded` REAL, " +
                        "`minTempC` REAL, " +
                        "`maxTempC` REAL, " +
                        "`estCapacityUah` INTEGER, " +
                        "`screenOnMs` INTEGER NOT NULL, " +
                        "`screenOffMs` INTEGER NOT NULL, " +
                        "`cycleCountAtSnapshot` INTEGER, " +
                        "PRIMARY KEY(`dayStartMs`))"
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // W10.1: report history (one row per generated report).
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `report_history` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`ts` INTEGER NOT NULL, " +
                        "`format` TEXT NOT NULL, " +
                        "`modules` TEXT NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`includedSensitive` INTEGER NOT NULL, " +
                        "`uri` TEXT, " +
                        "`fileName` TEXT NOT NULL)"
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // W10.2: backup index (one row per backed-up app version).
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `backup_index` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`pkg` TEXT NOT NULL, " +
                        "`label` TEXT NOT NULL, " +
                        "`versionName` TEXT NOT NULL, " +
                        "`versionCode` INTEGER NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`folderUri` TEXT NOT NULL, " +
                        "`folderName` TEXT NOT NULL, " +
                        "`hasSplits` INTEGER NOT NULL)"
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // W11.1: power audit log (one row per privileged exec).
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `power_log` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`ts` INTEGER NOT NULL, " +
                        "`command` TEXT NOT NULL, " +
                        "`args` TEXT NOT NULL, " +
                        "`result` TEXT NOT NULL, " +
                        "`undoCommand` TEXT)"
                )
            }
        }

        @Volatile
        private var instance: RubidiumDatabase? = null

        fun get(context: Context): RubidiumDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RubidiumDatabase::class.java,
                    DATABASE_NAME
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11).build().also { instance = it }
            }
    }
}
