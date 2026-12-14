package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordingDao {

    @Query("SELECT * FROM audio_segments ORDER BY startTimeMs DESC")
    fun observeAllSegments(): Flow<List<AudioSegmentEntity>>

    @Query("SELECT * FROM audio_segments WHERE isSealed = 1 ORDER BY sealedAtMs DESC, startTimeMs DESC")
    fun observeSealedEvidence(): Flow<List<AudioSegmentEntity>>

    @Query("SELECT * FROM timeline_gaps ORDER BY startTimeMs DESC")
    fun observeAllGaps(): Flow<List<TimelineGapEntity>>

    @Query("SELECT * FROM life_events ORDER BY timestampMs DESC")
    fun observeAllLifeEvents(): Flow<List<LifeEventEntity>>

    @Query("SELECT * FROM ai_briefings ORDER BY createdAtMs DESC")
    fun observeAllBriefings(): Flow<List<AiBriefingEntity>>

    @Query("SELECT * FROM location_trails ORDER BY timestampMs DESC")
    fun observeAllLocationTrails(): Flow<List<LocationTrailEntity>>

    @Query("SELECT * FROM speaker_profiles ORDER BY lastSeenMs DESC")
    fun observeAllSpeakerProfiles(): Flow<List<SpeakerProfileEntity>>

    @Query("SELECT * FROM audio_segments WHERE id = :id LIMIT 1")
    suspend fun getSegmentById(id: Long): AudioSegmentEntity?

    @Query("SELECT * FROM audio_segments WHERE sha256Hash = :hash LIMIT 1")
    suspend fun getSegmentByHash(hash: String): AudioSegmentEntity?

    @Query("SELECT * FROM audio_segments ORDER BY startTimeMs DESC LIMIT 1")
    suspend fun getLatestSegment(): AudioSegmentEntity?

    @Query("SELECT * FROM audio_segments WHERE isSealed = 0 AND sourceType = :sourceType AND endTimeMs < :cutoffTimeMs")
    suspend fun getExpiredUnsealedSegments(sourceType: String, cutoffTimeMs: Long): List<AudioSegmentEntity>

    @Query("SELECT * FROM audio_segments WHERE isSealed = 0 AND sourceType != 'CALL_IMPORT'")
    suspend fun getAllPurgeableBufferSegments(): List<AudioSegmentEntity>

    @Query("SELECT * FROM audio_segments WHERE transcriptStatus = 'PENDING' ORDER BY startTimeMs DESC")
    suspend fun getPendingAnalysisSegments(): List<AudioSegmentEntity>

    @Query("SELECT * FROM audio_segments ORDER BY startTimeMs DESC")
    suspend fun getAllSegmentsSnapshot(): List<AudioSegmentEntity>

    @Query("SELECT * FROM audio_segments WHERE startTimeMs >= :sinceMs ORDER BY startTimeMs DESC")
    suspend fun getSegmentsSince(sinceMs: Long): List<AudioSegmentEntity>

    @Query("SELECT * FROM life_events ORDER BY timestampMs DESC")
    suspend fun getAllLifeEventsSnapshot(): List<LifeEventEntity>

    @Query("SELECT * FROM life_events WHERE timestampMs >= :sinceMs ORDER BY timestampMs DESC")
    suspend fun getLifeEventsSince(sinceMs: Long): List<LifeEventEntity>

    @Query("SELECT * FROM location_trails ORDER BY timestampMs DESC")
    suspend fun getAllLocationTrailsSnapshot(): List<LocationTrailEntity>

    @Query("SELECT * FROM location_trails WHERE timestampMs >= :sinceMs ORDER BY timestampMs DESC")
    suspend fun getLocationTrailsSince(sinceMs: Long): List<LocationTrailEntity>

    @Query("SELECT * FROM speaker_profiles ORDER BY lastSeenMs DESC")
    suspend fun getAllSpeakerProfilesSnapshot(): List<SpeakerProfileEntity>

    @Query("SELECT * FROM speaker_profiles WHERE LOWER(displayName) = LOWER(:name) LIMIT 1")
    suspend fun findSpeakerByName(name: String): SpeakerProfileEntity?

    @Query("SELECT * FROM speaker_profiles WHERE voiceprintId = :voiceprintId LIMIT 1")
    suspend fun findSpeakerByVoiceprintId(voiceprintId: String): SpeakerProfileEntity?

    @Query("SELECT COUNT(*) FROM speaker_profiles")
    suspend fun countSpeakerProfiles(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegment(segment: AudioSegmentEntity): Long

    @Update
    suspend fun updateSegment(segment: AudioSegmentEntity)

    @Query("DELETE FROM audio_segments WHERE id = :id")
    suspend fun deleteSegmentById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGap(gap: TimelineGapEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLifeEvent(event: LifeEventEntity): Long

    @Query("DELETE FROM life_events WHERE id = :id")
    suspend fun deleteLifeEventById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBriefing(briefing: AiBriefingEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLocationTrail(trail: LocationTrailEntity): Long

    @Query("DELETE FROM location_trails WHERE id = :id")
    suspend fun deleteLocationTrailById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSpeakerProfile(profile: SpeakerProfileEntity): Long

    @Update
    suspend fun updateSpeakerProfile(profile: SpeakerProfileEntity)

    @Query("DELETE FROM speaker_profiles WHERE id = :id")
    suspend fun deleteSpeakerProfileById(id: Long)
}
