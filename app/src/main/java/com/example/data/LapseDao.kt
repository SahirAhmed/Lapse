package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LapseDao {

    @Query(
        """
        SELECT c.*,
               COUNT(p.id) AS photoCount,
               (SELECT p2.contentUri FROM photo_entries p2
                WHERE p2.collectionId = c.id
                ORDER BY p2.orderIndex DESC, p2.id DESC LIMIT 1) AS latestPhotoUri,
               MIN(p.capturedAt) AS firstPhotoAt,
               MAX(p.capturedAt) AS lastPhotoAt
        FROM collections c
        LEFT JOIN photo_entries p ON c.id = p.collectionId
        GROUP BY c.id
        ORDER BY c.createdAt DESC
        """
    )
    fun observeCollectionSummaries(): Flow<List<CollectionSummary>>

    @Query("SELECT * FROM collections WHERE id = :collectionId")
    fun observeCollection(collectionId: Long): Flow<CollectionEntity?>

    @Query("SELECT * FROM collections WHERE id = :collectionId")
    suspend fun getCollectionById(collectionId: Long): CollectionEntity?

    @Query("SELECT * FROM collections WHERE reminderEnabled = 1")
    suspend fun getCollectionsWithReminders(): List<CollectionEntity>

    @Query("SELECT folderName FROM collections")
    suspend fun getAllFolderNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Update
    suspend fun updateCollection(collection: CollectionEntity)

    @Query("UPDATE collections SET focusSubject = :subject WHERE id = :collectionId")
    suspend fun updateFocusSubject(collectionId: Long, subject: String)

    @Query("DELETE FROM collections WHERE id = :collectionId")
    suspend fun deleteCollectionById(collectionId: Long)

    @Query(
        """
        SELECT * FROM photo_entries
        WHERE collectionId = :collectionId
        ORDER BY orderIndex ASC, id ASC
        """
    )
    fun observePhotosForCollection(collectionId: Long): Flow<List<PhotoEntryEntity>>

    @Query(
        """
        SELECT * FROM photo_entries
        WHERE collectionId = :collectionId
        ORDER BY orderIndex ASC, id ASC
        """
    )
    suspend fun getPhotosForCollectionOnce(collectionId: Long): List<PhotoEntryEntity>

    @Query("SELECT COALESCE(MAX(orderIndex), -1) FROM photo_entries WHERE collectionId = :collectionId")
    suspend fun getMaxOrderIndex(collectionId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhoto(photo: PhotoEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhotos(photos: List<PhotoEntryEntity>)

    @Query("UPDATE photo_entries SET orderIndex = orderIndex + :shift WHERE collectionId = :collectionId")
    suspend fun shiftOrderIndices(collectionId: Long, shift: Int)

    @Query("UPDATE photo_entries SET orderIndex = :newOrder WHERE id = :photoId")
    suspend fun updatePhotoOrder(photoId: Long, newOrder: Int)

    @Query("UPDATE photo_entries SET capturedAt = :capturedAt WHERE id = :photoId")
    suspend fun updatePhotoTimestamp(photoId: Long, capturedAt: Long)

    @Query(
        """
        UPDATE photo_entries
        SET offsetXFraction = :offsetX,
            offsetYFraction = :offsetY,
            scale = :scale,
            isAligned = :isAligned
        WHERE id = :photoId
        """
    )
    suspend fun updatePhotoAlignment(
        photoId: Long,
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        isAligned: Boolean
    )

    @Query(
        """
        UPDATE photo_entries
        SET offsetXFraction = 0,
            offsetYFraction = 0,
            scale = 1,
            isAligned = 0
        WHERE collectionId = :collectionId
        """
    )
    suspend fun resetCollectionAlignment(collectionId: Long)

    @Query("DELETE FROM photo_entries WHERE id = :photoId")
    suspend fun deletePhotoById(photoId: Long)

    @Transaction
    suspend fun prependPhotos(collectionId: Long, newPhotos: List<PhotoEntryEntity>) {
        if (newPhotos.isEmpty()) return
        shiftOrderIndices(collectionId, newPhotos.size)
        val indexed = newPhotos.mapIndexed { idx, entry ->
            entry.copy(orderIndex = idx)
        }
        insertPhotos(indexed)
    }

    @Transaction
    suspend fun appendPhotos(collectionId: Long, newPhotos: List<PhotoEntryEntity>) {
        if (newPhotos.isEmpty()) return
        val start = getMaxOrderIndex(collectionId) + 1
        val indexed = newPhotos.mapIndexed { idx, entry ->
            entry.copy(orderIndex = start + idx)
        }
        insertPhotos(indexed)
    }

    @Transaction
    suspend fun swapPhotoOrder(first: PhotoEntryEntity, second: PhotoEntryEntity) {
        updatePhotoOrder(first.id, second.orderIndex)
        updatePhotoOrder(second.id, first.orderIndex)
    }

    @Transaction
    suspend fun normalizePhotoOrder(collectionId: Long) {
        val photos = getPhotosForCollectionOnce(collectionId)
        photos.forEachIndexed { idx, photo ->
            if (photo.orderIndex != idx) {
                updatePhotoOrder(photo.id, idx)
            }
        }
    }
}
