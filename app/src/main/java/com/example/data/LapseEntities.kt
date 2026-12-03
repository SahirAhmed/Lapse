package com.example.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val folderName: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val reminderEnabled: Boolean = true,
    val intervalDays: Int = 1,
    val reminderHour: Int = 9,
    val reminderMinute: Int = 0,
    val focusSubject: String = ""
)

@Entity(
    tableName = "photo_entries",
    foreignKeys = [
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["collectionId"]),
        Index(value = ["collectionId", "orderIndex"])
    ]
)
data class PhotoEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val collectionId: Long,
    val contentUri: String,
    val displayName: String,
    val relativeFolder: String,
    val capturedAt: Long,
    val orderIndex: Int,
    val offsetXFraction: Float = 0f,
    val offsetYFraction: Float = 0f,
    val scale: Float = 1f,
    val isAligned: Boolean = false
)

data class CollectionSummary(
    @Embedded val collection: CollectionEntity,
    val photoCount: Int,
    val latestPhotoUri: String?,
    val firstPhotoAt: Long?,
    val lastPhotoAt: Long?
)
