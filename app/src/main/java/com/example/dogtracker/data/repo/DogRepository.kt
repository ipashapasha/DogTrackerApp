package com.example.dogtracker.data.repo

import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.DogDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

class DogRepository(private val dogDao: DogDao) {
    /** The single dog of the MVP. Created on first launch, so it always exists. */
    fun observeDog(): Flow<Dog> = dogDao.observeFirst().filterNotNull()

    fun observeDogId(): Flow<Long> = observeDog().map { it.id }.distinctUntilChanged()

    suspend fun currentDogId(): Long =
        checkNotNull(dogDao.firstId()) { "The dog row is created with the database" }

    suspend fun updateDog(dog: Dog) = dogDao.update(dog)
}
