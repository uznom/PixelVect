package com.example.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PixelVectDao {
    @Query("SELECT * FROM projects ORDER BY modifiedAt DESC")
    fun getAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT id, name, modifiedAt, createdAt, widthPx, heightPx, thumbnailPath, '' AS layersJson FROM projects ORDER BY modifiedAt DESC")
    fun getAllProjectSummaries(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProjectById(id: String)

    @Query("SELECT * FROM recent_colors ORDER BY lastUsed DESC LIMIT 32")
    fun getRecentColors(): Flow<List<RecentColorEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecentColor(color: RecentColorEntity)

    @Query("DELETE FROM recent_colors WHERE argbValue = :argbValue")
    suspend fun deleteRecentColor(argbValue: Int)

    @Query("DELETE FROM recent_colors WHERE argbValue NOT IN (SELECT argbValue FROM recent_colors ORDER BY lastUsed DESC LIMIT 32)")
    suspend fun pruneRecentColors()

    @Query("SELECT * FROM custom_brushes ORDER BY createdAt DESC")
    fun getAllCustomBrushes(): Flow<List<CustomBrushEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomBrush(brush: CustomBrushEntity)

    @Query("DELETE FROM custom_brushes WHERE id = :id")
    suspend fun deleteCustomBrushById(id: String)

    @Query("SELECT * FROM custom_patterns ORDER BY createdAt DESC")
    fun getAllCustomPatterns(): Flow<List<CustomPatternEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomPattern(pattern: CustomPatternEntity)

    @Query("DELETE FROM custom_patterns WHERE id = :id")
    suspend fun deleteCustomPatternById(id: String)
}
