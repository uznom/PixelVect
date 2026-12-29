package com.example.data.repository

import com.example.data.database.CustomBrushEntity
import com.example.data.database.CustomPatternEntity
import com.example.data.database.PixelVectDao
import com.example.data.database.ProjectEntity
import com.example.data.database.RecentColorEntity
import com.example.data.model.CustomBrushPreset
import com.example.data.model.CustomPatternPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PixelVectRepository(private val dao: PixelVectDao) {
    val allProjects: Flow<List<ProjectEntity>> = dao.getAllProjects()
    val projectSummaries: Flow<List<ProjectEntity>> = dao.getAllProjectSummaries()
    val recentColors: Flow<List<RecentColorEntity>> = dao.getRecentColors()
    val allCustomBrushes: Flow<List<CustomBrushPreset>> = dao.getAllCustomBrushes().map { list ->
        list.map { it.toPreset() }
    }
    val allCustomPatterns: Flow<List<CustomPatternPreset>> = dao.getAllCustomPatterns().map { list ->
        list.map { it.toPreset() }
    }

    suspend fun getProjectById(id: String): ProjectEntity? {
        return dao.getProjectById(id)
    }

    suspend fun saveProject(project: ProjectEntity) {
        dao.insertProject(project)
    }

    suspend fun deleteProject(id: String) {
        dao.deleteProjectById(id)
    }

    suspend fun addRecentColor(argb: Int) {
        dao.insertRecentColor(RecentColorEntity(argbValue = argb, lastUsed = System.currentTimeMillis()))
        dao.pruneRecentColors()
    }

    suspend fun deleteRecentColor(argb: Int) {
        dao.deleteRecentColor(argb)
    }

    suspend fun saveCustomBrush(preset: CustomBrushPreset) {
        dao.insertCustomBrush(CustomBrushEntity.fromPreset(preset))
    }

    suspend fun deleteCustomBrush(id: String) {
        dao.deleteCustomBrushById(id)
    }

    suspend fun saveCustomPattern(preset: CustomPatternPreset) {
        dao.insertCustomPattern(CustomPatternEntity.fromPreset(preset))
    }

    suspend fun deleteCustomPattern(id: String) {
        dao.deleteCustomPatternById(id)
    }
}
