package com.example.context

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.Locale

data class PlaceSnapshot(
    val latitude: Double,
    val longitude: Double,
    val placeName: String
)

object LocationContextProvider {

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentPlaceSnapshot(context: Context): PlaceSnapshot? = withContext(Dispatchers.IO) {
        if (!hasLocationPermission(context)) return@withContext null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@withContext null

        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var bestLocation: Location? = null
        for (provider in providers) {
            val loc = runCatching {
                if (lm.isProviderEnabled(provider)) lm.getLastKnownLocation(provider) else null
            }.getOrNull()
            if (loc != null && (bestLocation == null || loc.time > bestLocation.time)) {
                bestLocation = loc
            }
        }
        val finalLoc = bestLocation ?: return@withContext null
        val placeLabel = reverseGeocode(context, finalLoc.latitude, finalLoc.longitude)
        PlaceSnapshot(
            latitude = finalLoc.latitude,
            longitude = finalLoc.longitude,
            placeName = placeLabel
        )
    }

    private fun reverseGeocode(context: Context, lat: Double, lon: Double): String {
        val fallback = String.format(Locale.US, "%.4f, %.4f", lat, lon)
        if (!Geocoder.isPresent()) return fallback
        return try {
            val geocoder = Geocoder(context, Locale.getDefault())
            @Suppress("DEPRECATION")
            val addresses = geocoder.getFromLocation(lat, lon, 1)
            val addr = addresses?.firstOrNull() ?: return fallback
            val parts = listOfNotNull(
                addr.featureName?.takeIf { it.length > 2 && !it.all(Char::isDigit) },
                addr.subLocality,
                addr.locality
            ).distinct()
            parts.joinToString(", ").ifBlank { addr.getAddressLine(0) ?: fallback }
        } catch (_: Exception) {
            fallback
        }
    }
}

class StepCounterMonitor(private val context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val stepSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)

    private var baselineSteps: Float? = null

    private val _sessionSteps = MutableStateFlow(0)
    val sessionSteps: StateFlow<Int> = _sessionSteps.asStateFlow()

    private val _hardwareSupported = MutableStateFlow(stepSensor != null)
    val hardwareSupported: StateFlow<Boolean> = _hardwareSupported.asStateFlow()

    fun hasActivityPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun start() {
        val sensor = stepSensor ?: return
        if (!hasActivityPermission()) return
        runCatching {
            sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop() {
        runCatching { sensorManager?.unregisterListener(this) }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val total = event?.values?.firstOrNull() ?: return
        val base = baselineSteps
        if (base == null) {
            baselineSteps = total
            _sessionSteps.value = 0
        } else {
            _sessionSteps.value = (total - base).toInt().coerceAtLeast(0)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
