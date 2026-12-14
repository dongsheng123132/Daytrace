package com.example.context

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

private const val TAG = "DaytraceLocationMgr"

/**
 * Play Services FusedLocationProviderClient-backed LocationManager that tracks
 * battery-efficient GPS place trails for Daytrace life-context logging.
 */
class LocationManager(private val context: Context) {

    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context.applicationContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _currentPlace = MutableStateFlow<PlaceSnapshot?>(null)
    val currentPlace: StateFlow<PlaceSnapshot?> = _currentPlace.asStateFlow()

    private val _isTracking = MutableStateFlow(false)
    val isTracking: StateFlow<Boolean> = _isTracking.asStateFlow()

    private var activeCallback: LocationCallback? = null
    private var lastLoggedLocation: Location? = null
    private var lastLoggedPlaceName: String = ""
    private var onTrailPointListener: ((Location, PlaceSnapshot) -> Unit)? = null

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentPlace(): PlaceSnapshot? = withContext(Dispatchers.IO) {
        if (!hasLocationPermission()) return@withContext null

        val freshLocation: Location? = runCatching {
            suspendCancellableCoroutine { cont ->
                val cts = CancellationTokenSource()
                cont.invokeOnCancellation { cts.cancel() }
                fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                    .addOnSuccessListener { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }.getOrNull()

        val resolvedLocation = freshLocation ?: runCatching {
            suspendCancellableCoroutine { cont ->
                fusedClient.lastLocation
                    .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
            }
        }.getOrNull() ?: return@withContext _currentPlace.value

        val snapshot = toPlaceSnapshot(resolvedLocation)
        _currentPlace.value = snapshot
        snapshot
    }

    @SuppressLint("MissingPermission")
    fun startTrailTracking(
        intervalSeconds: Int = 120,
        ecoPowerMode: Boolean = true,
        onNewTrailPoint: (Location, PlaceSnapshot) -> Unit
    ) {
        if (!hasLocationPermission()) {
            Log.w(TAG, "Cannot start GPS trail tracking: missing location permission")
            return
        }
        stopTrailTracking()

        onTrailPointListener = onNewTrailPoint

        // Balanced power accuracy uses Wi-Fi + cell + low-duty GPS to avoid draining battery
        val intervalMs = (intervalSeconds.coerceIn(30, 600) * 1000L)
        val minDistanceMeters = if (ecoPowerMode) 80f else 40f

        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis((intervalMs / 2L).coerceAtLeast(15_000L))
            .setMinUpdateDistanceMeters(minDistanceMeters)
            .setMaxUpdateDelayMillis(intervalMs * 2L)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                scope.launch {
                    val snapshot = toPlaceSnapshot(location)
                    _currentPlace.value = snapshot
                    if (shouldRecordTrailPoint(location, snapshot.placeName)) {
                        lastLoggedLocation = location
                        lastLoggedPlaceName = snapshot.placeName
                        onTrailPointListener?.invoke(location, snapshot)
                    }
                }
            }
        }

        activeCallback = callback
        try {
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            _isTracking.value = true
            // Also seed initial waypoint immediately from lastLocation/currentLocation
            scope.launch {
                val initial = fetchCurrentPlace()
                if (initial != null && lastLoggedLocation == null) {
                    val synthetic = Location("fused").apply {
                        latitude = initial.latitude
                        longitude = initial.longitude
                        time = System.currentTimeMillis()
                    }
                    lastLoggedLocation = synthetic
                    lastLoggedPlaceName = initial.placeName
                    onTrailPointListener?.invoke(synthetic, initial)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to request FusedLocation updates", e)
            _isTracking.value = false
        }
    }

    fun stopTrailTracking() {
        activeCallback?.let { cb ->
            runCatching { fusedClient.removeLocationUpdates(cb) }
        }
        activeCallback = null
        onTrailPointListener = null
        _isTracking.value = false
    }

    private fun shouldRecordTrailPoint(newLoc: Location, newPlaceName: String): Boolean {
        val prev = lastLoggedLocation ?: return true
        val distanceMeters = prev.distanceTo(newLoc)
        val elapsedMs = newLoc.time - prev.time
        // Record if moved >= 80m, or geocoded place changed, or 20+ minutes elapsed as a dwell heartbeat
        return distanceMeters >= 80f ||
            (newPlaceName.isNotBlank() && newPlaceName != lastLoggedPlaceName) ||
            elapsedMs >= 20 * 60_000L
    }

    private fun toPlaceSnapshot(location: Location): PlaceSnapshot {
        val label = reverseGeocode(location.latitude, location.longitude)
        return PlaceSnapshot(
            latitude = location.latitude,
            longitude = location.longitude,
            placeName = label
        )
    }

    private fun reverseGeocode(lat: Double, lon: Double): String {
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
