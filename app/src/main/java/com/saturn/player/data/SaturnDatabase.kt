package com.saturn.player.data

import android.content.Context
import androidx.room.ColumnInfo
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
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["uri"], unique = true),
        Index(value = ["album"]),
        Index(value = ["artist"]),
        Index(value = ["genre"]),
        Index(value = ["folder_path"])
    ]
)
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String = "",
    @ColumnInfo(name = "folder_path") val folderPath: String = "",
    @ColumnInfo(name = "duration_ms") val durationMs: Long = 0L,
    @ColumnInfo(name = "track_number") val trackNumber: Int = 0,
    val year: Int = 0,
    @ColumnInfo(name = "mime_type") val mimeType: String = "",
    @ColumnInfo(name = "sample_rate") val sampleRate: Int = 0,
    @ColumnInfo(name = "bit_depth") val bitDepth: Int = 0,
    @ColumnInfo(name = "art_uri") val artUri: String? = null,
    @ColumnInfo(name = "date_added") val dateAdded: Long = 0L,
    @ColumnInfo(name = "date_modified") val dateModified: Long = 0L,
    @ColumnInfo(name = "is_favourite") val isFavourite: Boolean = false
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_items",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("playlist_id"), Index("track_id")]
)
data class PlaylistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    @ColumnInfo(name = "track_id") val trackId: Long,
    val position: Int
)

@Entity(tableName = "play_stats")
data class PlayStatsEntity(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "play_count") val playCount: Int = 0,
    @ColumnInfo(name = "last_played_at") val lastPlayedAt: Long = 0L
)

@Entity(tableName = "scan_state")
data class ScanStateEntity(
    @PrimaryKey val key: String = "mediastore",
    @ColumnInfo(name = "last_scan_epoch_sec") val lastScanEpochSec: Long = 0L
)

data class TrackWithStats(
    val id: Long,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    @ColumnInfo(name = "folder_path") val folderPath: String,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "track_number") val trackNumber: Int,
    val year: Int,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "sample_rate") val sampleRate: Int,
    @ColumnInfo(name = "bit_depth") val bitDepth: Int,
    @ColumnInfo(name = "art_uri") val artUri: String?,
    @ColumnInfo(name = "date_added") val dateAdded: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "is_favourite") val isFavourite: Boolean,
    @ColumnInfo(name = "play_count") val playCount: Int
) {
    fun toModel(): Track = Track(
        id = id,
        uri = uri,
        title = title,
        artist = artist,
        album = album,
        genre = genre,
        folderPath = folderPath,
        durationMs = durationMs,
        trackNumber = trackNumber,
        year = year,
        mimeType = mimeType,
        sampleRate = sampleRate,
        bitDepth = bitDepth,
        artUri = artUri,
        dateAdded = dateAdded,
        dateModified = dateModified,
        isFavourite = isFavourite,
        playCount = playCount
    )
}

@Dao
interface TrackDao {
    @Query(
        """
        SELECT t.*, COALESCE(s.play_count, 0) AS play_count
        FROM tracks t
        LEFT JOIN play_stats s ON s.track_id = t.id
        ORDER BY t.title COLLATE NOCASE ASC
        """
    )
    fun observeAll(): Flow<List<TrackWithStats>>

    @Query(
        """
        SELECT t.*, COALESCE(s.play_count, 0) AS play_count
        FROM tracks t
        LEFT JOIN play_stats s ON s.track_id = t.id
        ORDER BY t.date_added DESC LIMIT :limit
        """
    )
    fun observeRecentlyAdded(limit: Int = 20): Flow<List<TrackWithStats>>

    @Query(
        """
        SELECT t.*, COALESCE(s.play_count, 0) AS play_count
        FROM tracks t
        INNER JOIN play_stats s ON s.track_id = t.id
        WHERE s.play_count > 0
        ORDER BY s.play_count DESC, s.last_played_at DESC LIMIT :limit
        """
    )
    fun observeMostPlayed(limit: Int = 20): Flow<List<TrackWithStats>>

    @Query(
        """
        SELECT t.*, COALESCE(s.play_count, 0) AS play_count
        FROM tracks t
        LEFT JOIN play_stats s ON s.track_id = t.id
        WHERE t.is_favourite = 1
        ORDER BY t.title COLLATE NOCASE ASC
        """
    )
    fun observeFavourites(): Flow<List<TrackWithStats>>

    @Query("SELECT * FROM tracks WHERE uri = :uri LIMIT 1")
    suspend fun findByUri(uri: String): TrackEntity?

    @Query("SELECT uri FROM tracks")
    suspend fun allUris(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: TrackEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query("UPDATE tracks SET is_favourite = :fav WHERE id = :trackId")
    suspend fun setFavourite(trackId: Long, fav: Boolean)

    @Query("DELETE FROM tracks WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)

    @Query("SELECT * FROM play_stats WHERE track_id = :trackId LIMIT 1")
    suspend fun getStats(trackId: Long): PlayStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStats(stats: PlayStatsEntity)

    suspend fun incrementPlayCount(trackId: Long) {
        val prev = getStats(trackId)
        upsertStats(
            PlayStatsEntity(
                trackId = trackId,
                playCount = (prev?.playCount ?: 0) + 1,
                lastPlayedAt = System.currentTimeMillis()
            )
        )
    }

    @Query("SELECT * FROM scan_state WHERE `key` = 'mediastore' LIMIT 1")
    suspend fun getScanState(): ScanStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setScanState(state: ScanStateEntity)
}

@Dao
interface PlaylistDao {
    @Query(
        """
        SELECT p.id, p.name, COUNT(i.id) AS trackCount
        FROM playlists p
        LEFT JOIN playlist_items i ON i.playlist_id = p.id
        GROUP BY p.id
        ORDER BY p.name COLLATE NOCASE ASC
        """
    )
    fun observePlaylists(): Flow<List<PlaylistSummary>>

    @Query(
        """
        SELECT t.*, COALESCE(s.play_count, 0) AS play_count
        FROM playlist_items i
        INNER JOIN tracks t ON t.id = i.track_id
        LEFT JOIN play_stats s ON s.track_id = t.id
        WHERE i.playlist_id = :playlistId
        ORDER BY i.position ASC
        """
    )
    fun observePlaylistTracks(playlistId: Long): Flow<List<TrackWithStats>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: PlaylistItemEntity): Long

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_items WHERE playlist_id = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int

    @Query("DELETE FROM playlist_items WHERE playlist_id = :playlistId")
    suspend fun clearPlaylistItems(playlistId: Long)

    @Query("DELETE FROM playlist_items WHERE playlist_id = :playlistId AND track_id = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long)

    suspend fun addTrack(playlistId: Long, trackId: Long) {
        val nextPos = maxPosition(playlistId) + 1
        insertItem(PlaylistItemEntity(playlistId = playlistId, trackId = trackId, position = nextPos))
    }

    suspend fun replaceOrder(playlistId: Long, orderedTrackIds: List<Long>) {
        clearPlaylistItems(playlistId)
        orderedTrackIds.forEachIndexed { idx, tid ->
            insertItem(PlaylistItemEntity(playlistId = playlistId, trackId = tid, position = idx))
        }
    }
}

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        PlayStatsEntity::class,
        ScanStateEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SaturnDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao

    companion object {
        @Volatile
        private var INSTANCE: SaturnDatabase? = null

        fun get(context: Context): SaturnDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SaturnDatabase::class.java,
                    "saturn_library.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
