package com.emptysol.aeroplayer.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueCollectionEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueCustomCollectionEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueCustomCollectionItemEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueDao
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueDatabaseMigrations
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueDownloadJobEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueEpisodeEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueMediaAliasEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueMediaEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueMediaExternalIdEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueMediaFtsEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueMetadataProvenanceEntity
import com.emptysol.aeroplayer.data.database.catalogue.CataloguePendingIdentityReviewEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueReleaseEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSearchHistoryEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSeasonEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSeriesEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceObservationEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceSyncRunEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceSyncStateEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueUserLibraryEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueWatchProgressEntity
import com.emptysol.aeroplayer.data.database.catalogue.MediaHubDao
import com.emptysol.aeroplayer.data.database.seanime.SeanimeAutoDownloadRuleEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeContinuityEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeLocalLibraryItemEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeMissedSequelEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeOfflineDao
import com.emptysol.aeroplayer.data.database.seanime.SeanimePlaylistEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimePlaylistEpisodeEntity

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
        CatalogueCollectionEntity::class,
        CatalogueMediaAliasEntity::class,
        CatalogueMediaExternalIdEntity::class,
        CatalogueSourceObservationEntity::class,
        CataloguePendingIdentityReviewEntity::class,
        CatalogueMetadataProvenanceEntity::class,
        CatalogueUserLibraryEntity::class,
        CatalogueWatchProgressEntity::class,
        CatalogueCustomCollectionEntity::class,
        CatalogueCustomCollectionItemEntity::class,
        CatalogueSourceSyncStateEntity::class,
        CatalogueSourceSyncRunEntity::class,
        CatalogueSearchHistoryEntity::class,
        SeanimeContinuityEntity::class,
        SeanimePlaylistEntity::class,
        SeanimePlaylistEpisodeEntity::class,
        SeanimeMissedSequelEntity::class,
        SeanimeAutoDownloadRuleEntity::class,
        SeanimeLocalLibraryItemEntity::class
    ],
    version = 30,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun historyDao(): HistoryDao
    abstract fun preferenceDao(): PreferenceDao
    abstract fun torrentDao(): TorrentDao
    abstract fun rssFeedDao(): RssFeedDao
    abstract fun catalogueDao(): CatalogueDao
    abstract fun mediaHubDao(): MediaHubDao
    abstract fun seanimeOfflineDao(): SeanimeOfflineDao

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
                    .addMigrations(
                        CatalogueDatabaseMigrations.MIGRATION_26_27,
                        CatalogueDatabaseMigrations.MIGRATION_27_28,
                        CatalogueDatabaseMigrations.MIGRATION_28_29,
                        CatalogueDatabaseMigrations.MIGRATION_29_30
                    )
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
                    .addMigrations(
                        CatalogueDatabaseMigrations.MIGRATION_26_27,
                        CatalogueDatabaseMigrations.MIGRATION_27_28,
                        CatalogueDatabaseMigrations.MIGRATION_28_29,
                        CatalogueDatabaseMigrations.MIGRATION_29_30
                    )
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
