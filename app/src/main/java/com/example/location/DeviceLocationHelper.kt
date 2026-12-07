package com.example.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

data class DeviceCoordinates(
  val latitude: Double,
  val longitude: Double,
  val accuracyMeters: Float? = null,
)

object DeviceLocationHelper {

  val locationPermissions: Array<String> = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
  )

  fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED
    return fine || coarse
  }

  @SuppressLint("MissingPermission")
  suspend fun fetchBestCurrentLocation(
    context: Context,
    timeoutMs: Long = 6000L,
  ): DeviceCoordinates? {
    if (!hasLocationPermission(context)) return null
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val lastKnown = getBestLastKnownLocation(lm)
    val twoMinutesMs = 2L * 60L * 1000L
    if (lastKnown != null && (System.currentTimeMillis() - lastKnown.time) <= twoMinutesMs) {
      return lastKnown.toDeviceCoordinates()
    }

    val freshLocation = withTimeoutOrNull(timeoutMs) {
      requestSingleFreshLocation(context, lm)
    }
    return (freshLocation ?: lastKnown)?.toDeviceCoordinates()
  }

  @SuppressLint("MissingPermission")
  private fun getBestLastKnownLocation(lm: LocationManager): Location? {
    val providers = buildList {
      if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
      if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
      add(LocationManager.PASSIVE_PROVIDER)
    }
    var best: Location? = null
    providers.forEach { provider ->
      val candidate = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: return@forEach
      if (!candidate.latitude.isFinite() || !candidate.longitude.isFinite()) return@forEach
      if (best == null || candidate.time > best!!.time) {
        best = candidate
      }
    }
    return best
  }

  @SuppressLint("MissingPermission")
  private suspend fun requestSingleFreshLocation(
    context: Context,
    lm: LocationManager,
  ): Location? {
    val provider = when {
      lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
      lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
      else -> return null
    }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        runCatching {
          lm.getCurrentLocation(provider, signal, context.mainExecutor) { loc ->
            if (cont.isActive) {
              val valid = loc?.takeIf { it.latitude.isFinite() && it.longitude.isFinite() }
              cont.resume(valid)
            }
          }
        }.onFailure {
          if (cont.isActive) cont.resume(null)
        }
      }
    } else {
      suspendCancellableCoroutine { cont ->
        val listener = object : LocationListener {
          override fun onLocationChanged(location: Location) {
            runCatching { lm.removeUpdates(this) }
            if (cont.isActive) {
              val valid = location.takeIf { it.latitude.isFinite() && it.longitude.isFinite() }
              cont.resume(valid)
            }
          }

          @Deprecated("Deprecated in Java")
          override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
          override fun onProviderEnabled(provider: String) {}
          override fun onProviderDisabled(provider: String) {}
        }
        cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
        runCatching {
          @Suppress("DEPRECATION")
          lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        }.onFailure {
          if (cont.isActive) cont.resume(null)
        }
      }
    }
  }

  private fun Location.toDeviceCoordinates(): DeviceCoordinates? {
    if (!latitude.isFinite() || !longitude.isFinite()) return null
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    return DeviceCoordinates(
      latitude = latitude,
      longitude = longitude,
      accuracyMeters = if (hasAccuracy()) accuracy else null,
    )
  }
}
