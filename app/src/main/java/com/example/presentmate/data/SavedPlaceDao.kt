package com.example.presentmate.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedPlaceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(savedPlace: SavedPlace)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAndReturnId(savedPlace: SavedPlace): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(savedPlaces: List<SavedPlace>)

    @Delete
    suspend fun delete(savedPlace: SavedPlace)

    @Query("SELECT * FROM saved_places WHERE userId = :userId ORDER BY name ASC")
    fun getAll(userId: String): Flow<List<SavedPlace>>

    @Query("SELECT * FROM saved_places WHERE userId = :userId ORDER BY name ASC")
    suspend fun getAllNonFlow(userId: String): List<SavedPlace>

    @Query("SELECT * FROM saved_places WHERE name = :name AND userId = :userId")
    suspend fun getByName(name: String, userId: String): SavedPlace?
}
