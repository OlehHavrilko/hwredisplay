package dev.hardwaredisplay.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Способ отображения значения в карточке панели. */
enum class WidgetKind {
    NUMBER,
    GAUGE,
    BAR,
    CHART,
    SPARK,
    ;

    companion object {
        fun parse(raw: String?): WidgetKind =
            entries.firstOrNull { it.name == raw } ?: NUMBER
    }
}

/** Оформление пресета: тёмное, чёрное (AMOLED) или светлое. */
enum class ThemeKind {
    DARK,
    AMOLED,
    LIGHT,
    ;

    companion object {
        fun parse(raw: String?): ThemeKind =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

const val GRID_COLUMNS = 4

const val DEFAULT_ACCENT = "#D4F86E"

@Entity(tableName = "hosts")
data class HostEntity(
    @PrimaryKey val hostId: String,
    val label: String,
    val ip: String,
    val port: Int,
    val certSha256: String,
    val clientId: String,
    val lastSeenUtc: Long?,
)

@Entity(
    tableName = "presets",
    foreignKeys = [
        ForeignKey(
            entity = HostEntity::class,
            parentColumns = ["hostId"],
            childColumns = ["hostId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("hostId")],
)
data class PresetEntity(
    @PrimaryKey val presetId: String,
    val hostId: String,
    val name: String,
    val position: Int,
    val theme: String = ThemeKind.DARK.name,
    val accent: String = DEFAULT_ACCENT,
    val fontScale: Float = 1f,
    val roomy: Boolean = false,
)

@Entity(
    tableName = "cards",
    foreignKeys = [
        ForeignKey(
            entity = PresetEntity::class,
            parentColumns = ["presetId"],
            childColumns = ["presetId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("presetId")],
)
data class CardEntity(
    @PrimaryKey val cardId: String,
    val presetId: String,
    val position: Int,
    val hostId: String,
    val sensorId: String,
    val deviceKind: String,
    val metricKey: String,
    val widget: String = WidgetKind.NUMBER.name,
    val span: Int = 2,
    val tall: Boolean = false,
    val accent: String? = null,
    val label: String? = null,
    val decimals: Int? = null,
    val unit: String? = null,
)

@Entity(
    tableName = "history",
    primaryKeys = ["hostId", "sensorId", "streamEpoch", "seq"],
    indices = [Index(value = ["hostId", "sensorId", "capturedAtUtc"])],
)
data class HistoryPointEntity(
    val hostId: String,
    val sensorId: String,
    val streamEpoch: String,
    val seq: Long,
    val capturedAtUtc: Long,
    val value: Double,
)

@Dao
interface HostDao {
    @Query("SELECT * FROM hosts ORDER BY label")
    fun observeAll(): Flow<List<HostEntity>>

    @Query("SELECT * FROM hosts WHERE hostId = :hostId")
    fun observe(hostId: String): Flow<HostEntity?>

    @Query("SELECT * FROM hosts WHERE hostId = :hostId")
    suspend fun get(hostId: String): HostEntity?

    @Query("SELECT * FROM hosts ORDER BY label")
    suspend fun all(): List<HostEntity>

    @Upsert
    suspend fun upsert(host: HostEntity)

    @Query("DELETE FROM hosts WHERE hostId = :hostId")
    suspend fun delete(hostId: String)
}

@Dao
interface PresetDao {
    @Query("SELECT * FROM presets WHERE hostId = :hostId ORDER BY position")
    fun observePresets(hostId: String): Flow<List<PresetEntity>>

    @Query("SELECT * FROM presets WHERE hostId = :hostId ORDER BY position")
    suspend fun presets(hostId: String): List<PresetEntity>

    @Query("SELECT * FROM presets WHERE presetId = :presetId")
    suspend fun preset(presetId: String): PresetEntity?

    @Query("SELECT * FROM presets WHERE presetId = :presetId")
    fun observePreset(presetId: String): Flow<PresetEntity?>

    @Query("SELECT * FROM cards WHERE presetId = :presetId ORDER BY position")
    fun observeCards(presetId: String): Flow<List<CardEntity>>

    @Query("SELECT * FROM cards WHERE presetId = :presetId ORDER BY position")
    suspend fun cards(presetId: String): List<CardEntity>

    @Query("SELECT * FROM cards WHERE presetId IN (SELECT presetId FROM presets WHERE hostId = :hostId)")
    suspend fun allCardsForHost(hostId: String): List<CardEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPreset(preset: PresetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCards(cards: List<CardEntity>)

    @Query("DELETE FROM cards WHERE presetId = :presetId")
    suspend fun clearCards(presetId: String)

    @Query("UPDATE presets SET name = :name WHERE presetId = :presetId")
    suspend fun rename(presetId: String, name: String)

    @Query("UPDATE presets SET theme = :theme, accent = :accent, fontScale = :fontScale, roomy = :roomy WHERE presetId = :presetId")
    suspend fun updateStyle(presetId: String, theme: String, accent: String, fontScale: Float, roomy: Boolean)

    @Query("DELETE FROM presets WHERE presetId = :presetId")
    suspend fun deletePreset(presetId: String)

    @Transaction
    suspend fun replaceCards(presetId: String, cards: List<CardEntity>) {
        clearCards(presetId)
        insertCards(cards)
    }
}

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(points: List<HistoryPointEntity>)

    @Query(
        "SELECT * FROM history WHERE hostId = :hostId AND sensorId = :sensorId AND capturedAtUtc >= :fromUtc " +
            "ORDER BY capturedAtUtc"
    )
    suspend fun range(hostId: String, sensorId: String, fromUtc: Long): List<HistoryPointEntity>

    @Query("SELECT COUNT(*) FROM history")
    suspend fun count(): Long

    @Query("DELETE FROM history WHERE capturedAtUtc < :beforeUtc")
    suspend fun deleteOlderThan(beforeUtc: Long)

    @Query(
        "DELETE FROM history WHERE rowid IN (" +
            "SELECT rowid FROM history ORDER BY capturedAtUtc LIMIT :excess)"
    )
    suspend fun deleteOldest(excess: Int)

    @Query("DELETE FROM history WHERE hostId = :hostId")
    suspend fun deleteForHost(hostId: String)
}

@Database(
    entities = [HostEntity::class, PresetEntity::class, CardEntity::class, HistoryPointEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun hosts(): HostDao
    abstract fun presets(): PresetDao
    abstract fun history(): HistoryDao

    companion object {
        /**
         * Раскладка первой версии знала только роль и вид карточки. Вторая версия добавляет
         * сетку, тип виджета и оформление, поэтому таблицы пресетов и карточек пересоздаются
         * с переносом данных: ПК и история остаются, привязки карточек не теряются.
         */
        private val MigrationOneToTwo = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE presets RENAME TO presets_v1")
                db.execSQL("ALTER TABLE cards RENAME TO cards_v1")

                // Индексы переезжают вместе с таблицей под старыми именами: без явного
                // удаления CREATE INDEX IF NOT EXISTS не создаст индекс для новой таблицы.
                db.execSQL("DROP INDEX IF EXISTS index_presets_hostId")
                db.execSQL("DROP INDEX IF EXISTS index_cards_presetId")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS presets (
                        presetId TEXT NOT NULL,
                        hostId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        theme TEXT NOT NULL,
                        accent TEXT NOT NULL,
                        fontScale REAL NOT NULL,
                        roomy INTEGER NOT NULL,
                        PRIMARY KEY(presetId),
                        FOREIGN KEY(hostId) REFERENCES hosts(hostId) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_presets_hostId ON presets(hostId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cards (
                        cardId TEXT NOT NULL,
                        presetId TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        hostId TEXT NOT NULL,
                        sensorId TEXT NOT NULL,
                        deviceKind TEXT NOT NULL,
                        metricKey TEXT NOT NULL,
                        widget TEXT NOT NULL,
                        span INTEGER NOT NULL,
                        tall INTEGER NOT NULL,
                        accent TEXT,
                        label TEXT,
                        decimals INTEGER,
                        unit TEXT,
                        PRIMARY KEY(cardId),
                        FOREIGN KEY(presetId) REFERENCES presets(presetId) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cards_presetId ON cards(presetId)")

                db.execSQL(
                    "INSERT INTO presets (presetId, hostId, name, position, theme, accent, fontScale, roomy) " +
                        "SELECT presetId, hostId, name, position, 'DARK', '$DEFAULT_ACCENT', 1.0, 0 FROM presets_v1"
                )
                db.execSQL(
                    "INSERT INTO cards (cardId, presetId, position, hostId, sensorId, deviceKind, metricKey, " +
                        "widget, span, tall, accent, label, decimals, unit) " +
                        "SELECT cardId, presetId, " +
                        "CASE role WHEN 'PRIMARY' THEN 0 WHEN 'COMPARE' THEN 100 + position ELSE position END, " +
                        "hostId, sensorId, deviceKind, metricKey, " +
                        "CASE view WHEN 'LINE' THEN 'CHART' ELSE 'NUMBER' END, " +
                        "CASE role WHEN 'PRIMARY' THEN 4 WHEN 'COMPARE' THEN 2 ELSE 2 END, " +
                        "CASE role WHEN 'PRIMARY' THEN 1 ELSE 0 END, NULL, NULL, NULL, NULL " +
                        "FROM cards_v1 ORDER BY presetId, position"
                )

                db.execSQL("DROP TABLE cards_v1")
                db.execSQL("DROP TABLE presets_v1")
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "hardwaredisplay.db")
                .addMigrations(MigrationOneToTwo)
                .build()
    }
}
