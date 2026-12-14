package com.example

import android.app.Application
import com.example.ai.DaytraceAiSecretary
import com.example.audio.AudioPlayerController
import com.example.context.LocationManager
import com.example.context.StepCounterMonitor
import com.example.data.AppDatabase
import com.example.data.RecordingRepository
import com.example.data.UserPreferences
import com.example.server.LanSyncServer

class ShengXiaApp : Application() {

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val userPreferences: UserPreferences by lazy { UserPreferences(this) }
    val repository: RecordingRepository by lazy { RecordingRepository(this, database.recordingDao()) }
    val audioPlayer: AudioPlayerController by lazy { AudioPlayerController() }
    val lanSyncServer: LanSyncServer by lazy { LanSyncServer(repository) }
    val aiSecretary: DaytraceAiSecretary by lazy { DaytraceAiSecretary() }
    val stepCounter: StepCounterMonitor by lazy { StepCounterMonitor(this) }
    val locationManager: LocationManager by lazy { LocationManager(this) }
}
