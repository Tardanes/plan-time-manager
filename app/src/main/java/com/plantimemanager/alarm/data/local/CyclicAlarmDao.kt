package com.plantimemanager.alarm.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CyclicAlarmDao {

    @Query("SELECT * FROM cyclic_alarms ORDER BY isEnabled DESC, COALESCE(nextTriggerAtMillis, 9223372036854775807) ASC, createdAtMillis ASC")
    fun observeAll(): Flow<List<CyclicAlarmEntity>>

    @Query("SELECT * FROM cyclic_alarms ORDER BY createdAtMillis ASC")
    suspend fun getAll(): List<CyclicAlarmEntity>

    @Query("SELECT * FROM cyclic_alarms WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CyclicAlarmEntity?

    @Query("SELECT * FROM cyclic_alarms WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<CyclicAlarmEntity>

    @Query("SELECT * FROM cyclic_alarms WHERE isRinging = 1 ORDER BY id ASC")
    suspend fun getRinging(): List<CyclicAlarmEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CyclicAlarmEntity): Long

    @Update
    suspend fun update(entity: CyclicAlarmEntity)

    @Update
    suspend fun updateAll(entities: List<CyclicAlarmEntity>)

    @Query("DELETE FROM cyclic_alarms WHERE id = :id")
    suspend fun deleteById(id: Long)
}
