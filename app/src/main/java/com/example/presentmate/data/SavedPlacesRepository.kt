package com.example.presentmate.data

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest

class SavedPlacesRepository(private val savedPlaceDao: SavedPlaceDao) {

    private val auth: FirebaseAuth
        get() = FirebaseAuth.getInstance()

    private val userId: String
        get() = auth.currentUser?.uid ?: "unassigned"

    private val userIdFlow: Flow<String> = callbackFlow {
        val firebaseAuth = auth
        val listener = FirebaseAuth.AuthStateListener { currentAuth ->
            trySend(currentAuth.currentUser?.uid ?: "unassigned")
        }
        trySend(firebaseAuth.currentUser?.uid ?: "unassigned")
        firebaseAuth.addAuthStateListener(listener)
        awaitClose {
            firebaseAuth.removeAuthStateListener(listener)
        }
    }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun getAll(): Flow<List<SavedPlace>> {
        return userIdFlow.flatMapLatest { uid ->
            savedPlaceDao.getAll(uid)
        }
    }

    suspend fun insert(savedPlace: SavedPlace) {
        val placeToSave = savedPlace.copy(userId = userId)
        savedPlaceDao.insert(placeToSave)
    }

    suspend fun insertAndReturnId(savedPlace: SavedPlace): Long {
        val placeToSave = savedPlace.copy(userId = userId)
        return savedPlaceDao.insertAndReturnId(placeToSave)
    }

    suspend fun delete(savedPlace: SavedPlace) {
        savedPlaceDao.delete(savedPlace)
    }

    suspend fun getByName(name: String): SavedPlace? {
        return savedPlaceDao.getByName(name, userId)
    }
}
