package com.example.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class GeoPointResult(
  val latitude: Double,
  val longitude: Double,
  val provider: String = "",
)

fun hasLocationPermission(context: Context): Boolean {
  val fine = ContextCompat.checkSelfPermission(
    context,
    Manifest.permission.ACCESS_FINE_LOCATION
  ) == PackageManager.PERMISSION_GRANTED
  val coarse = ContextCompat.checkSelfPermission(
    context,
    Manifest.permission.ACCESS_COARSE_LOCATION
  ) == PackageManager.PERMISSION_GRANTED
  return fine || coarse
}

@SuppressLint("MissingPermission")
suspend fun fetchBestCurrentLocation(
  context: Context,
  timeoutMs: Long = 5000L,
): GeoPointResult? {
  if (!hasLocationPermission(context)) return null
  val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    ?: return null

  val now = System.currentTimeMillis()
  val recentLastKnown = listOf(
    LocationManager.GPS_PROVIDER,
    LocationManager.NETWORK_PROVIDER,
    LocationManager.PASSIVE_PROVIDER,
  ).mapNotNull { provider ->
    runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
  }.filter { loc ->
    (now - loc.time) <= 180_000L && loc.latitude != 0.0 && loc.longitude != 0.0
  }.maxByOrNull { it.time }

  val activeProviders = buildList {
    if (runCatching { locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
      add(LocationManager.GPS_PROVIDER)
    }
    if (runCatching { locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
      add(LocationManager.NETWORK_PROVIDER)
    }
  }

  for (provider in activeProviders) {
    val fresh = withTimeoutOrNull(timeoutMs) {
      requestSingleFix(context, locationManager, provider)
    }
    if (fresh != null && (fresh.latitude != 0.0 || fresh.longitude != 0.0)) {
      return GeoPointResult(
        latitude = fresh.latitude,
        longitude = fresh.longitude,
        provider = fresh.provider.orEmpty(),
      )
    }
  }

  if (recentLastKnown != null) {
    return GeoPointResult(
      latitude = recentLastKnown.latitude,
      longitude = recentLastKnown.longitude,
      provider = recentLastKnown.provider.orEmpty(),
    )
  }

  val anyLastKnown = listOf(
    LocationManager.GPS_PROVIDER,
    LocationManager.NETWORK_PROVIDER,
    LocationManager.PASSIVE_PROVIDER,
  ).mapNotNull { provider ->
    runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
  }.maxByOrNull { it.time }

  return anyLastKnown?.takeIf { it.latitude != 0.0 || it.longitude != 0.0 }?.let {
    GeoPointResult(
      latitude = it.latitude,
      longitude = it.longitude,
      provider = it.provider.orEmpty(),
    )
  }
}

@SuppressLint("MissingPermission")
private suspend fun requestSingleFix(
  context: Context,
  locationManager: LocationManager,
  provider: String,
): Location? = suspendCancellableCoroutine { cont ->
  val signal = CancellationSignal()
  cont.invokeOnCancellation { signal.cancel() }
  runCatching {
    LocationManagerCompat.getCurrentLocation(
      locationManager,
      provider,
      signal,
      ContextCompat.getMainExecutor(context),
    ) { location ->
      if (cont.isActive) {
        cont.resume(location)
      }
    }
  }.onFailure {
    if (cont.isActive) cont.resume(null)
  }
}
