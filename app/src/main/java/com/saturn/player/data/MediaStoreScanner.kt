package com.saturn.player.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Incremental MediaStore scanner populating Room with audio files and metadata. */
class MediaStoreScanner(
    private val context: Context,
    private val db: SaturnDatabase
) {
    suspend fun scanIncremental(): Int = withContext(Dispatchers.IO) {
        val dao = db.trackDao()
        val lastScan = dao.getScanState()?.lastScanEpochSec ?: 0L
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DATA
        )

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val seenUris = mutableSetOf<String>()
        val toUpsert = mutableListOf<TrackEntity>()
        val albumArtBase = Uri.parse("content://media/external/audio/albumart")

        val cursor = try {
            context.contentResolver.query(
                collection,
                projection.toTypedArray(),
                selection,
                null,
                "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
            )
        } catch (_: SecurityException) {
            return@withContext 0
        } ?: return@withContext 0

        cursor.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val trackCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val yearCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val modCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val dataCol = c.getColumnIndex(MediaStore.Audio.Media.DATA)

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val uri = ContentUris.withAppendedId(collection, id).toString()
                seenUris.add(uri)

                val dateMod = c.getLong(modCol)
                if (lastScan > 0L && dateMod <= lastScan) {
                    continue
                }

                val existing = dao.findByUri(uri)
                val dataPath = if (dataCol >= 0) c.getString(dataCol) ?: "" else ""
                val folder = if (dataPath.isNotBlank()) File(dataPath).parent ?: "" else ""
                var title = c.getString(titleCol).orEmpty()
                var artist = c.getString(artistCol).orEmpty()
                var album = c.getString(albumCol).orEmpty()
                var genre = ""
                var sampleRate = 0
                var bitDepth = 0

                // Fallback to MediaMetadataRetriever for missing tags / audio format details
                if (title.isBlank() || artist.isBlank() || artist == "<unknown>") {
                    readRetrieverMetadata(Uri.parse(uri)) { t, ar, al, g, sr ->
                        if (title.isBlank() && !t.isNullOrBlank()) title = t
                        if ((artist.isBlank() || artist == "<unknown>") && !ar.isNullOrBlank()) artist = ar
                        if (album.isBlank() && !al.isNullOrBlank()) album = al
                        if (!g.isNullOrBlank()) genre = g
                        if (sr > 0) sampleRate = sr
                    }
                }

                val albumId = c.getLong(albumIdCol)
                val artUri = if (albumId > 0L) ContentUris.withAppendedId(albumArtBase, albumId).toString() else null

                toUpsert.add(
                    TrackEntity(
                        id = existing?.id ?: 0L,
                        uri = uri,
                        title = title.ifBlank { File(dataPath).nameWithoutExtension.ifBlank { "Track $id" } },
                        artist = if (artist == "<unknown>") "" else artist,
                        album = if (album == "<unknown>") "" else album,
                        genre = genre,
                        folderPath = folder,
                        durationMs = c.getLong(durCol),
                        trackNumber = c.getInt(trackCol) % 1000,
                        year = c.getInt(yearCol),
                        mimeType = c.getString(mimeCol).orEmpty(),
                        sampleRate = sampleRate,
                        bitDepth = bitDepth,
                        artUri = artUri,
                        dateAdded = c.getLong(addedCol),
                        dateModified = dateMod,
                        isFavourite = existing?.isFavourite ?: false
                    )
                )
            }
        }

        if (toUpsert.isNotEmpty()) {
            dao.upsertAll(toUpsert)
        }

        // Prune tracks removed from device storage
        val storedUris = dao.allUris()
        for (u in storedUris) {
            if (u.startsWith("content://") && u !in seenUris) {
                dao.deleteByUri(u)
            }
        }

        dao.setScanState(ScanStateEntity(lastScanEpochSec = System.currentTimeMillis() / 1000L))
        toUpsert.size
    }

    private fun readRetrieverMetadata(
        uri: Uri,
        onResult: (title: String?, artist: String?, album: String?, genre: String?, sampleRate: Int) -> Unit
    ) {
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(context, uri)
            val title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val genre = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
            val sr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 0
            onResult(title, artist, album, genre, sr)
        } catch (_: Exception) {
            // Ignore unreadable metadata silently
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }
    }
}
