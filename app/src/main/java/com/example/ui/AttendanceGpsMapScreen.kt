package com.example.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.model.AttendanceGpsMapEngine
import com.example.model.AttendanceRecord
import com.example.model.GpsMapLayerMode
import com.example.model.GpsMapPeriodMode
import com.example.model.GpsMapPoint
import com.example.model.GpsMapPointFilter
import com.example.model.GpsMapZone
import com.example.model.GpsObservationBadgeType
import com.example.model.GpsObservationSummary
import com.example.model.Project
import com.example.model.StaticTileCoord
import com.example.model.WorkerProfile
import com.example.model.currentTodayDateKey
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

private object StaticMapTileDiskCache {
  private val memCache = LruCache<String, ImageBitmap>(96)

  private fun cacheKey(layer: GpsMapLayerMode, z: Int, x: Int, y: Int): String =
    "${layer.name}_${z}_${x}_${y}"

  suspend fun loadTile(
    context: Context,
    layer: GpsMapLayerMode,
    tile: StaticTileCoord,
    forceRefresh: Boolean,
  ): Pair<ImageBitmap?, Boolean> = withContext(Dispatchers.IO) {
    val key = cacheKey(layer, tile.z, tile.x, tile.y)
    if (!forceRefresh) {
      memCache.get(key)?.let { return@withContext it to true }
    }
    val dir = File(context.cacheDir, "map_tiles_v1/${layer.name.lowercase()}").apply { mkdirs() }
    val file = File(dir, "${tile.z}_${tile.x}_${tile.y}.img")

    if (!forceRefresh && file.exists() && file.length() > 100L) {
      val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
      if (bmp != null) {
        memCache.put(key, bmp)
        return@withContext bmp to true
      }
    }

    val urlStr = AttendanceGpsMapEngine.buildStaticTileUrl(layer, tile.z, tile.x, tile.y)
    val bytes = runCatching {
      val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
        connectTimeout = 5000
        readTimeout = 6000
        requestMethod = "GET"
        setRequestProperty("User-Agent", "AvanceWTG-CoreTec-Android/1.0")
      }
      try {
        if (conn.responseCode in 200..299) conn.inputStream.readBytes() else null
      } finally {
        conn.disconnect()
      }
    }.getOrNull()

    if (bytes != null && bytes.size > 100) {
      runCatching { file.writeBytes(bytes) }
      val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
      if (bmp != null) {
        memCache.put(key, bmp)
        return@withContext bmp to false
      }
    }
    null to false
  }
}

private data class RenderedMapPin(
  val point: GpsMapPoint,
  val x: Float,
  val y: Float,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttendanceGpsMapScreen(
  activeProjects: List<Project>,
  allRecords: List<AttendanceRecord>,
  workerProfiles: List<WorkerProfile>,
  initialProjectId: String?,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val places = remember(activeProjects) { AttendanceGpsMapEngine.buildAvailablePlaces(activeProjects) }

  var selectedPlaceKey by remember(places, initialProjectId) {
    val preferred = initialProjectId?.let { "PROJECT:$it" }
    mutableStateOf(
      places.firstOrNull { it.key == preferred }?.key
        ?: places.firstOrNull()?.key
        ?: "BODEGA",
    )
  }
  var periodMode by remember { mutableStateOf(GpsMapPeriodMode.WEEK) }
  var anchorDateKey by remember { mutableStateOf(currentTodayDateKey()) }
  var layerMode by remember(selectedPlaceKey) {
    mutableStateOf(places.firstOrNull { it.key == selectedPlaceKey }?.defaultLayer ?: GpsMapLayerMode.SATELLITE)
  }
  var pointFilter by remember { mutableStateOf(GpsMapPointFilter.ALL) }
  var normalRadiusKm by remember(selectedPlaceKey) {
    mutableStateOf<Double?>(places.firstOrNull { it.key == selectedPlaceKey }?.defaultRadiusKm)
  }
  var selectedUserKey by remember { mutableStateOf("") }
  var selectedPointId by remember { mutableStateOf("") }
  var showLines by remember { mutableStateOf(true) }
  var noGpsExpanded by remember { mutableStateOf(false) }
  var tileRefreshSeq by remember { mutableIntStateOf(0) }

  val snapshot = remember(
    allRecords,
    activeProjects,
    workerProfiles,
    selectedPlaceKey,
    periodMode,
    anchorDateKey,
    normalRadiusKm,
    pointFilter,
    selectedUserKey,
  ) {
    AttendanceGpsMapEngine.buildSnapshot(
      records = allRecords,
      projects = activeProjects,
      workerProfiles = workerProfiles,
      placeKey = selectedPlaceKey,
      periodMode = periodMode,
      anchorDateKey = anchorDateKey,
      normalRadiusKm = normalRadiusKm,
      pointFilter = pointFilter,
      selectedUserKey = selectedUserKey,
    )
  }

  val inspectedPoint = remember(snapshot.allPoints, selectedPointId) {
    snapshot.allPoints.firstOrNull { it.id == selectedPointId }
  }

  fun openExternalMaps(url: String) {
    runCatching {
      context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
  }

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("platinum_gps_map_screen"),
    contentPadding = PaddingValues(14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            IconButton(
              onClick = onBack,
              modifier = Modifier.testTag("gps_map_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Volver a Asistencia",
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Mapa GPS de Marcaciones",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = "Platinum · Fondo estático cacheado",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = MaterialTheme.colorScheme.primaryContainer,
            ) {
              Text(
                text = "Platinum",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }

          // Project + Bodega horizontal chips
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            places.forEach { pl ->
              FilterChip(
                selected = snapshot.activePlace?.key == pl.key,
                onClick = {
                  selectedPlaceKey = pl.key
                  selectedUserKey = ""
                  selectedPointId = ""
                },
                label = { Text(pl.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("gps_place_chip_${pl.key}"),
              )
            }
          }

          // Period mode: Day / Week / Month
          SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            GpsMapPeriodMode.entries.forEachIndexed { idx, mode ->
              SegmentedButton(
                selected = periodMode == mode,
                onClick = {
                  periodMode = mode
                  selectedPointId = ""
                },
                shape = SegmentedButtonDefaults.itemShape(idx, GpsMapPeriodMode.entries.size),
                modifier = Modifier.testTag("gps_period_${mode.name.lowercase()}"),
              ) {
                Text(mode.label, maxLines = 1)
              }
            }
          }

          // Period navigation
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(
                onClick = {
                  anchorDateKey = AttendanceGpsMapEngine.shiftAnchorDate(anchorDateKey, periodMode, -1)
                  selectedPointId = ""
                },
                modifier = Modifier.testTag("gps_period_prev_button"),
              ) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Periodo anterior")
              }
              Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = snapshot.period.label,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = "${snapshot.allPoints.size} pts GPS · ${snapshot.outlierZones.sumOf { it.points.size }} fuera de zona · ${snapshot.noGpsRecords.size} sin GPS",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(
                onClick = {
                  anchorDateKey = AttendanceGpsMapEngine.shiftAnchorDate(anchorDateKey, periodMode, 1)
                  selectedPointId = ""
                },
                modifier = Modifier.testTag("gps_period_next_button"),
              ) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Periodo siguiente")
              }
            }
          }

          // Layer + Filter chips
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            GpsMapLayerMode.entries.forEach { lm ->
              FilterChip(
                selected = layerMode == lm,
                onClick = { layerMode = lm },
                label = { Text(lm.label) },
                modifier = Modifier.testTag("gps_layer_${lm.name.lowercase()}"),
              )
            }
            GpsMapPointFilter.entries.forEach { pf ->
              FilterChip(
                selected = pointFilter == pf,
                onClick = {
                  pointFilter = pf
                  selectedPointId = ""
                },
                label = { Text(pf.label) },
              )
            }
            FilterChip(
              selected = showLines,
              onClick = { showLines = !showLines },
              label = { Text("Rutas Ing→Sal") },
            )
          }

          // Normal zone radius selector + Today shortcut
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Radio zona:",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AttendanceGpsMapEngine.RADIUS_OPTIONS_KM.forEach { r ->
              FilterChip(
                selected = kotlin.math.abs(snapshot.normalRadiusKm - r) < 0.05,
                onClick = {
                  normalRadiusKm = r
                  selectedPointId = ""
                },
                label = { Text(if (r < 1.0) "${(r * 1000).roundToInt()} m" else "${r.toString().removeSuffix(".0")} km") },
              )
            }
            FilledTonalButton(
              onClick = {
                anchorDateKey = currentTodayDateKey()
                selectedPointId = ""
              },
              modifier = Modifier
                .height(48.dp)
                .testTag("gps_today_button"),
            ) {
              Text("Hoy")
            }
          }
        }
      }
    }

    // Main Normal Zone Map
    item {
      val normalZone = snapshot.normalZone
      if (normalZone == null) {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              Icons.Rounded.Map,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(32.dp),
            )
            Text(
              text = "Sin coordenadas GPS en este periodo",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "Cambia a Semanal o Mensual, o revisa la sección de registros sin GPS abajo.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Zona Normal · ${snapshot.activePlace?.label.orEmpty()}",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = "${normalZone.points.size} puntos en ${AttendanceGpsMapEngine.formatDistanceShort(snapshot.normalRadiusKm)} · ● Ingreso · ◆ Salida",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              OutlinedButton(
                onClick = { openExternalMaps(normalZone.googleMapsUrl) },
                modifier = Modifier.height(48.dp),
              ) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Maps")
              }
            }

            StaticCachedGpsMapCanvas(
              zone = normalZone,
              layerMode = layerMode,
              normalRadiusKm = snapshot.normalRadiusKm,
              isNormalZone = true,
              selectedUserKey = snapshot.selectedUserKey,
              selectedPointId = selectedPointId,
              showLines = showLines,
              refreshSeq = tileRefreshSeq,
              onRefreshTiles = { tileRefreshSeq += 1 },
              onTapPoint = { selectedPointId = it.id },
              modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .testTag("gps_main_map_canvas"),
            )

            Text(
              text = "Halo rojo: Fuera de fecha · Halo ámbar: Manual · Halo celeste: Admin",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (snapshot.users.isNotEmpty()) {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                FilterChip(
                  selected = snapshot.selectedUserKey.isBlank(),
                  onClick = { selectedUserKey = "" },
                  label = { Text("Todos (${snapshot.users.size})") },
                )
                snapshot.users.forEach { u ->
                  FilterChip(
                    selected = snapshot.selectedUserKey == u.userKey,
                    onClick = {
                      selectedUserKey = if (selectedUserKey == u.userKey) "" else u.userKey
                      selectedPointId = ""
                    },
                    leadingIcon = {
                      Box(
                        modifier = Modifier
                          .size(11.dp)
                          .clip(CircleShape)
                          .background(Color(u.colorArgb)),
                      )
                    },
                    label = { Text("${u.displayName} (${u.pointCount})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  )
                }
              }
            }
          }
        }
      }
    }

    // Inspected point detail sheet
    if (inspectedPoint != null) {
      item {
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("gps_inspected_point_card"),
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier = Modifier
                  .size(14.dp)
                  .clip(CircleShape)
                  .background(Color(inspectedPoint.colorArgb)),
              )
              Spacer(Modifier.width(8.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = inspectedPoint.displayName,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = "${inspectedPoint.displayDate} · ${if (inspectedPoint.isExit) "Salida ◆" else "Ingreso ●"} ${inspectedPoint.timeHhMm.ifBlank { "--:--" }}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(onClick = { selectedPointId = "" }) {
                Icon(Icons.Rounded.Close, contentDescription = "Cerrar detalle")
              }
            }
            Text(
              text = "Coords: ${String.format("%.5f, %.5f", inspectedPoint.lat, inspectedPoint.lon)} · Distancia al centro: ${AttendanceGpsMapEngine.formatDistanceShort(inspectedPoint.distanceFromNormalKm)}",
              style = MaterialTheme.typography.bodySmall,
            )
            ObservationBadgesRow(inspectedPoint.observations)
            if (inspectedPoint.note.isNotBlank()) {
              Text(
                text = "Nota: ${inspectedPoint.note}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Button(
              onClick = { openExternalMaps(inspectedPoint.googleMapsUrl) },
              modifier = Modifier.height(48.dp),
            ) {
              Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Abrir coordenada en Google Maps")
            }
          }
        }
      }
    }

    // Secondary Maps for distant outliers
    if (snapshot.outlierZones.isNotEmpty()) {
      item {
        Text(
          text = "Mapas adicionales · Marcaciones fuera de zona (${snapshot.outlierZones.size})",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.tertiary,
        )
      }
      items(snapshot.outlierZones, key = { it.id }) { oz ->
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("gps_outlier_card_${oz.zoneIndex}"),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "${oz.title} · a ${AttendanceGpsMapEngine.formatDistanceShort(oz.distanceFromNormalKm)}",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = "${oz.points.size} puntos · ${String.format("%.4f, %.4f", oz.centerLat, oz.centerLon)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              OutlinedButton(
                onClick = { openExternalMaps(oz.googleMapsUrl) },
                modifier = Modifier.height(48.dp),
              ) {
                Text("Maps")
              }
            }

            StaticCachedGpsMapCanvas(
              zone = oz,
              layerMode = layerMode,
              normalRadiusKm = 0.0,
              isNormalZone = false,
              selectedUserKey = snapshot.selectedUserKey,
              selectedPointId = selectedPointId,
              showLines = false,
              refreshSeq = tileRefreshSeq,
              onRefreshTiles = { tileRefreshSeq += 1 },
              onTapPoint = { selectedPointId = it.id },
              modifier = Modifier
                .fillMaxWidth()
                .height(195.dp),
            )

            oz.points.forEach { pt ->
              Surface(
                onClick = { selectedPointId = pt.id },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Box(
                      modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(pt.colorArgb)),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                      text = pt.displayName,
                      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                      modifier = Modifier.weight(1f),
                    )
                    Text(
                      text = "${pt.displayDate} · ${if (pt.isExit) "Sal" else "Ing"} ${pt.timeHhMm}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  ObservationBadgesRow(pt.observations)
                }
              }
            }
          }
        }
      }
    }

    // No-GPS records collapsible audit tray
    if (snapshot.noGpsRecords.isNotEmpty()) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Surface(
              onClick = { noGpsExpanded = !noGpsExpanded },
              color = Color.Transparent,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("gps_nogps_toggle"),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Registros sin coordenadas GPS (${snapshot.noGpsRecords.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  )
                  Text(
                    text = "Manuales, fuera de fecha o registrados por administrativo",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Icon(
                  imageVector = if (noGpsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                  contentDescription = if (noGpsExpanded) "Ocultar" else "Mostrar",
                )
              }
            }
            if (noGpsExpanded) {
              Spacer(Modifier.height(8.dp))
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                snapshot.noGpsRecords.forEach { nr ->
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Column(
                      modifier = Modifier.padding(10.dp),
                      verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Box(
                          modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(nr.colorArgb)),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                          text = nr.displayName,
                          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                          modifier = Modifier.weight(1f),
                        )
                        Text(
                          text = "${nr.displayDate} · ${nr.entryTime.ifBlank { "--:--" }}–${nr.exitTime.ifBlank { "--:--" }}",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                      ObservationBadgesRow(nr.observations)
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ObservationBadgesRow(obs: GpsObservationSummary) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    if (!obs.hasAnyObservation) {
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
      ) {
        Text(
          text = "GPS directo normal",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
      }
    } else {
      obs.badges.forEach { b ->
        val (bg, fg) = when (b.type) {
          GpsObservationBadgeType.MANUAL ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
          GpsObservationBadgeType.OUT_OF_DATE ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
          GpsObservationBadgeType.ADMIN ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
          GpsObservationBadgeType.GROUP ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        }
        Surface(shape = RoundedCornerShape(999.dp), color = bg) {
          Text(
            text = b.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun StaticCachedGpsMapCanvas(
  zone: GpsMapZone,
  layerMode: GpsMapLayerMode,
  normalRadiusKm: Double,
  isNormalZone: Boolean,
  selectedUserKey: String,
  selectedPointId: String,
  showLines: Boolean,
  refreshSeq: Int,
  onRefreshTiles: () -> Unit,
  onTapPoint: (GpsMapPoint) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val bgSurface = MaterialTheme.colorScheme.surfaceVariant
  val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
  val primaryRingColor = MaterialTheme.colorScheme.primary

  var canvasSize by remember { mutableStateOf(IntSize.Zero) }
  var loadedTiles by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
  var tileStatusLabel by remember { mutableStateOf("Cargando…") }

  val viewport = remember(zone.bbox, canvasSize) {
    if (canvasSize.width > 0 && canvasSize.height > 0) {
      AttendanceGpsMapEngine.computeStaticTileViewport(
        bbox = zone.bbox,
        canvasWidth = canvasSize.width.toFloat(),
        canvasHeight = canvasSize.height.toFloat(),
      )
    } else {
      null
    }
  }

  LaunchedEffect(viewport, layerMode, refreshSeq) {
    val vp = viewport ?: return@LaunchedEffect
    if (layerMode == GpsMapLayerMode.VECTOR) {
      loadedTiles = emptyMap()
      tileStatusLabel = "Vectorial · 0 KB"
      return@LaunchedEffect
    }
    var fromCacheCount = 0
    val results = coroutineScope {
      vp.tiles.map { t ->
        async {
          val (bmp, fromCache) = StaticMapTileDiskCache.loadTile(
            context = context,
            layer = layerMode,
            tile = t,
            forceRefresh = refreshSeq > 0,
          )
          Triple("${t.z}_${t.x}_${t.y}", bmp, fromCache)
        }
      }.awaitAll()
    }
    val map = LinkedHashMap<String, ImageBitmap>()
    for ((k, bmp, fromCache) in results) {
      if (bmp != null) {
        map[k] = bmp
        if (fromCache) fromCacheCount += 1
      }
    }
    loadedTiles = map
    tileStatusLabel = when {
      map.isEmpty() -> "Offline · Vectorial (0 KB)"
      fromCacheCount == map.size -> "${layerMode.label} · Caché local (0 KB)"
      else -> "${layerMode.label} · Guardado en caché"
    }
  }

  val renderedPins = remember(viewport, zone.points, selectedPointId) {
    val vp = viewport ?: return@remember emptyList<RenderedMapPin>()
    val placed = mutableListOf<RenderedMapPin>()
    val ordered = zone.points.sortedBy { if (it.id == selectedPointId) 1 else 0 }
    for (pt in ordered) {
      var (px, py) = vp.project(pt.lat, pt.lon)
      var overlap = 0
      for (prev in placed) {
        if (hypot((prev.x - px).toDouble(), (prev.y - py).toDouble()) < 16.0) overlap += 1
      }
      if (overlap > 0) {
        val angle = overlap * 2.39996
        val spread = 14f + min(overlap, 6) * 4f
        px += (cos(angle) * spread).toFloat()
        py += (sin(angle) * spread).toFloat()
      }
      px = px.coerceIn(18f, (vp.width - 18f).coerceAtLeast(18f))
      py = py.coerceIn(18f, (vp.height - 24f).coerceAtLeast(18f))
      placed += RenderedMapPin(pt, px, py)
    }
    placed
  }

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(14.dp))
      .background(bgSurface)
      .onSizeChanged { canvasSize = it },
  ) {
    Canvas(
      modifier = Modifier
        .fillMaxSize()
        .pointerInput(renderedPins) {
          detectTapGestures { offset ->
            val nearest = renderedPins
              .map { pin -> pin to hypot((pin.x - offset.x).toDouble(), (pin.y - offset.y).toDouble()) }
              .filter { it.second <= 42.0 }
              .minByOrNull { it.second }
              ?.first
            if (nearest != null) onTapPoint(nearest.point)
          }
        },
    ) {
      val vp = viewport ?: return@Canvas
      val hasImagery = loadedTiles.isNotEmpty()
      if (hasImagery) {
        for (t in vp.tiles) {
          val bmp = loadedTiles["${t.z}_${t.x}_${t.y}"] ?: continue
          drawImage(
            image = bmp,
            dstOffset = IntOffset(t.drawX.roundToInt(), t.drawY.roundToInt()),
            dstSize = IntSize(256, 256),
          )
        }
      } else {
        val step = 64f
        var gx = step
        while (gx < size.width) {
          drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1.5f)
          gx += step
        }
        var gy = step
        while (gy < size.height) {
          drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1.5f)
          gy += step
        }
      }

      if (isNormalZone && normalRadiusKm > 0.0) {
        val (cx, cy) = vp.project(zone.centerLat, zone.centerLon)
        val radiusPx = ((normalRadiusKm * 1000.0) / vp.metersPerPixel.coerceAtLeast(0.1)).toFloat()
        if (radiusPx in 16f..(size.width * 1.6f)) {
          drawCircle(
            color = primaryRingColor.copy(alpha = 0.08f),
            radius = radiusPx,
            center = Offset(cx, cy),
          )
          drawCircle(
            color = if (hasImagery) Color(0xFF6EE7B7) else primaryRingColor,
            radius = radiusPx,
            center = Offset(cx, cy),
            style = Stroke(
              width = 3f,
              pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)),
            ),
          )
        }
      }

      if (showLines) {
        for (seg in zone.segments) {
          val dimmed = selectedUserKey.isNotBlank() && seg.userKey != selectedUserKey
          val (x1, y1) = vp.project(seg.from.lat, seg.from.lon)
          val (x2, y2) = vp.project(seg.to.lat, seg.to.lon)
          drawLine(
            color = Color(seg.colorArgb).copy(alpha = if (dimmed) 0.16f else 0.78f),
            start = Offset(x1, y1),
            end = Offset(x2, y2),
            strokeWidth = 3f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
          )
        }
      }

      for (pin in renderedPins) {
        val pt = pin.point
        val isSelected = pt.id == selectedPointId
        val dimmed = selectedUserKey.isNotBlank() && pt.userKey != selectedUserKey && !isSelected
        val alpha = if (dimmed) 0.24f else 1f
        val r = if (isSelected) 16f else if (pt.isExit) 11.5f else 12.5f
        val center = Offset(pin.x, pin.y)

        if (pt.observations.isOutOfDate || pt.observations.isManual || pt.observations.isRegisteredByAdmin) {
          val haloColor = when {
            pt.observations.isOutOfDate -> Color(0xFFEF4444)
            pt.observations.isManual -> Color(0xFFF59E0B)
            else -> Color(0xFF38BDF8)
          }
          drawCircle(
            color = haloColor.copy(alpha = alpha),
            radius = r + 6f,
            center = center,
            style = Stroke(width = if (isSelected) 5f else 3.5f),
          )
        }

        if (isSelected) {
          drawCircle(
            color = Color.White,
            radius = r + 10f,
            center = center,
            style = Stroke(width = 4f),
          )
        }

        val fillColor = Color(pt.colorArgb).copy(alpha = alpha)
        val borderColor = Color.White.copy(alpha = alpha)
        if (pt.isExit) {
          val diamond = Path().apply {
            moveTo(pin.x, pin.y - r)
            lineTo(pin.x + r, pin.y)
            lineTo(pin.x, pin.y + r)
            lineTo(pin.x - r, pin.y)
            close()
          }
          drawPath(diamond, color = fillColor)
          drawPath(diamond, color = borderColor, style = Stroke(width = 3f))
        } else {
          drawCircle(color = fillColor, radius = r, center = center)
          drawCircle(color = borderColor, radius = r, center = center, style = Stroke(width = 3f))
        }
      }
    }

    // Top HUD pill + cache refresh button
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(8.dp)
        .align(Alignment.TopCenter),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color(0xC8090F0C),
      ) {
        Text(
          text = tileStatusLabel,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = Color.White,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
      }
      if (layerMode != GpsMapLayerMode.VECTOR) {
        IconButton(
          onClick = onRefreshTiles,
          modifier = Modifier.testTag("gps_refresh_tiles_button"),
        ) {
          Surface(
            shape = CircleShape,
            color = Color(0xC8090F0C),
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = "Actualizar fondo en caché",
              tint = Color.White,
              modifier = Modifier
                .padding(6.dp)
                .size(18.dp),
            )
          }
        }
      }
    }
  }
}
