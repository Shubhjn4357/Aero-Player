package com.emptysol.aeroplayer.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueCollectionEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueDao
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueDatabaseMigrations
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueDownloadJobEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueEpisodeEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueMediaEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueMediaFtsEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueReleaseEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSeasonEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSeriesEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceEntity

@Database(
    entities = [
        MediaEntity::class,
        HistoryEntity::class,
        PreferenceEntity::class,
        TorrentTaskEntity::class,
        RssFeedEntity::class,
        CatalogueSourceEntity::class,
        CatalogueMediaEntity::class,
        CatalogueMediaFtsEntity::class,
        CatalogueSeriesEntity::class,
        CatalogueSeasonEntity::class,
        CatalogueEpisodeEntity::class,
        CatalogueReleaseEntity::class,
        CatalogueDownloadJobEntity::class,
        CatalogueCollectionEntity::class
    ],
    version = 27,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun historyDao(): HistoryDao
    abstract fun preferenceDao(): PreferenceDao
    abstract fun torrentDao(): TorrentDao
    abstract fun rssFeedDao(): RssFeedDao
    abstract fun catalogueDao(): CatalogueDao

    companion object {
        private const val DB_NAME = "aero_player_main.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                // Clean up any legacy corrupted databases from prior schemas
                try {
                    appContext.deleteDatabase("vlc_player_ai_db")
                } catch (e: Throwable) {
                    e.printStackTrace()
                }

                try {
                    val instance = Room.databaseBuilder(
                        appContext,
                        AppDatabase::class.java,
                        DB_NAME
                    )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .setQueryExecutor(LayerDispatchers.roomQueryExecutor)
                    .setTransactionExecutor(LayerDispatchers.roomTransactionExecutor)
                    .addMigrations(CatalogueDatabaseMigrations.MIGRATION_26_27)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    INSTANCE = instance
                    instance
                } catch (e: Throwable) {
                    android.util.Log.e("AppDatabase", "Failed to build Room database, recreating: ${e.message}", e)
                    try {
                        appContext.deleteDatabase(DB_NAME)
                    } catch (delEx: Throwable) {
                        delEx.printStackTrace()
                    }
                    val freshInstance = Room.databaseBuilder(
                        appContext,
                        AppDatabase::class.java,
                        DB_NAME
                    )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .setQueryExecutor(LayerDispatchers.roomQueryExecutor)
                    .setTransactionExecutor(LayerDispatchers.roomTransactionExecutor)
                    .addMigrations(CatalogueDatabaseMigrations.MIGRATION_26_27)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    INSTANCE = freshInstance
                    freshInstance
                }
            }
        }
    }
}
