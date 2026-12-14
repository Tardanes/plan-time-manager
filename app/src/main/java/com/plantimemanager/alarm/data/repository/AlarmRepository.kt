package com.plantimemanager.alarm.data.repository

import com.plantimemanager.alarm.data.local.CyclicAlarmDao
import com.plantimemanager.alarm.data.local.CyclicAlarmEntity
import com.plantimemanager.alarm.domain.model.CyclicAlarm
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AlarmRepository(
    private val dao: CyclicAlarmDao
) {
    fun observeAll(): Flow<List<CyclicAlarm>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun getAll(): List<CyclicAlarm> =
        dao.getAll().map { it.toDomain() }

    suspend fun getById(id: Long): CyclicAlarm? =
        dao.getById(id)?.toDomain()

    suspend fun getByIds(ids: List<Long>): List<CyclicAlarm> =
        if (ids.isEmpty()) emptyList() else dao.getByIds(ids).map { it.toDomain() }

    suspend fun getRinging(): List<CyclicAlarm> =
        dao.getRinging().map { it.toDomain() }

    suspend fun insert(alarm: CyclicAlarm): Long =
        dao.insert(CyclicAlarmEntity.fromDomain(alarm))

    suspend fun update(alarm: CyclicAlarm) {
        dao.update(CyclicAlarmEntity.fromDomain(alarm))
    }

    suspend fun updateAll(alarms: List<CyclicAlarm>) {
        if (alarms.isNotEmpty()) {
            dao.updateAll(alarms.map { CyclicAlarmEntity.fromDomain(it) })
        }
    }

    suspend fun deleteById(id: Long) {
        dao.deleteById(id)
    }
}
