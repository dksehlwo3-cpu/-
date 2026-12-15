package com.mulddae.calendar.ui

import android.Manifest
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mulddae.calendar.data.FishingPoint
import com.mulddae.calendar.data.LocationHelper
import com.mulddae.calendar.domain.KhoaStations
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File

/**
 * 전체 화면 지도에서 포인트 위치 고르기.
 * 지도를 움직여 가운데 핀에 맞추거나 지도를 탭하면 그 위치로 이동합니다.
 * 지도: OpenStreetMap (API 키 불필요) + 선택적으로 OpenSeaMap 바다지도(등대·부표·항로) 겹침.
 */
@Composable
fun MapPickerDialog(
    initialLat: Double,
    initialLon: Double,
    existingPoints: List<FishingPoint>,
    seaMapOn: Boolean,
    onToggleSeaMap: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onPick: (Double, Double) -> Unit
) {
    val context = LocalContext.current
    var lat by remember { mutableDoubleStateOf(initialLat) }
    var lon by remember { mutableDoubleStateOf(initialLon) }
    var mapRef by remember { mutableStateOf<MapView?>(null) }
    var seaOn by remember { mutableStateOf(seaMapOn) }
    val seaOverlayHolder = remember { arrayOfNulls<TilesOverlay>(1) }
    var locating by remember { mutableStateOf(false) }

    fun moveToCurrent() {
        locating = true
        LocationHelper.requestCurrent(context) { loc ->
            locating = false
            if (loc == null) {
                Toast.makeText(context, "현재 위치를 찾지 못했습니다. 위치(GPS)를 켜고 다시 시도하세요.", Toast.LENGTH_SHORT).show()
            } else {
                mapRef?.controller?.animateTo(GeoPoint(loc.latitude, loc.longitude), 15.0, 600L)
            }
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) moveToCurrent()
        else Toast.makeText(context, "위치 권한이 없어 현재 위치를 쓸 수 없습니다.", Toast.LENGTH_SHORT).show()
    }

    DisposableEffect(Unit) {
        onDispose { mapRef?.onDetach() }
    }

    val nearest = KhoaStations.findNearest(lat, lon)
    val distKm = KhoaStations.haversineKm(lat, lon, nearest.lat, nearest.lon)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    createMapView(ctx, initialLat, initialLon, existingPoints).also { mv ->
                        mv.addMapListener(object : MapListener {
                            override fun onScroll(event: ScrollEvent?): Boolean {
                                lat = mv.mapCenter.latitude
                                lon = mv.mapCenter.longitude
                                return false
                            }

                            override fun onZoom(event: ZoomEvent?): Boolean {
                                lat = mv.mapCenter.latitude
                                lon = mv.mapCenter.longitude
                                return false
                            }
                        })
                        mapRef = mv
                    }
                },
                update = { mv ->
                    val existing = seaOverlayHolder[0]
                    if (seaOn && existing == null) {
                        val overlay = createSeaMapOverlay(mv.context)
                        seaOverlayHolder[0] = overlay
                        mv.overlays.add(overlay)
                        mv.invalidate()
                    } else if (!seaOn && existing != null) {
                        mv.overlays.remove(existing)
                        seaOverlayHolder[0] = null
                        mv.invalidate()
                    }
                }
            )

            // 가운데 핀 (핀 끝이 정확히 지도 중앙에 오도록 위로 올림)
            Text(
                text = "📍",
                fontSize = 38.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-20).dp)
            )

            // 상단 바
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "닫기") }
                Column(modifier = Modifier.weight(1f)) {
                    Text("지도에서 위치 선택", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "지도를 움직여 핀에 맞추거나 원하는 곳을 탭하세요",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilterChip(
                    selected = seaOn,
                    onClick = {
                        seaOn = !seaOn
                        onToggleSeaMap(seaOn)
                    },
                    label = { Text("바다지도", fontSize = 12.sp) }
                )
                Spacer(Modifier.width(6.dp))
            }

            // 하단 패널
            Card(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(10.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = String.format("%.5f, %.5f", lat, lon),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "가까운 조석 관측소: ${nearest.name} (${String.format("%.1f", distKm)}km) · ${nearest.seaRegion}",
                        fontSize = 12.sp,
                        color = if (distKm > 40) OceanColors.Poor else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (LocationHelper.hasPermission(context)) moveToCurrent()
                                else locationLauncher.launch(
                                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.MyLocation, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (locating) "찾는 중…" else "현재 위치")
                        }
                        Button(onClick = { onPick(lat, lon) }, modifier = Modifier.weight(1f)) {
                            Text("이 위치로 선택")
                        }
                    }
                    Text(
                        text = "지도 © OpenStreetMap 기여자" + if (seaOn) " · 바다지도 © OpenSeaMap" else "",
                        fontSize = 9.sp,
                        color = Color.Gray
                    )
                }
            }
        }
    }
}

private fun configureOsmdroid(ctx: Context) {
    val cfg = Configuration.getInstance()
    cfg.load(ctx, ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
    cfg.setUserAgentValue(ctx.packageName)
    // 앱 내부 저장소만 사용 (저장소 권한 불필요)
    cfg.setOsmdroidBasePath(File(ctx.filesDir, "osmdroid"))
    cfg.setOsmdroidTileCache(File(ctx.cacheDir, "osmdroid-tiles"))
}

private fun createMapView(
    ctx: Context,
    lat: Double,
    lon: Double,
    points: List<FishingPoint>
): MapView {
    configureOsmdroid(ctx)
    val mv = MapView(ctx)
    mv.setTileSource(TileSourceFactory.MAPNIK)
    mv.setMultiTouchControls(true)
    mv.setTilesScaledToDpi(true)
    mv.controller.setZoom(13.0)
    mv.controller.setCenter(GeoPoint(lat, lon))

    // 탭하면 그 위치로 이동
    mv.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
        override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
            if (p != null) mv.controller.animateTo(p)
            return true
        }

        override fun longPressHelper(p: GeoPoint?): Boolean = false
    }))

    // 이미 등록된 포인트 표시
    points.forEach { pt ->
        val marker = Marker(mv)
        marker.position = GeoPoint(pt.lat, pt.lon)
        marker.title = pt.name
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        mv.overlays.add(marker)
    }
    mv.onResume()
    return mv
}

private fun createSeaMapOverlay(ctx: Context): TilesOverlay {
    val seaSource = XYTileSource(
        "OpenSeaMap",
        3,
        18,
        256,
        ".png",
        arrayOf("https://tiles.openseamap.org/seamark/")
    )
    val provider = MapTileProviderBasic(ctx.applicationContext, seaSource)
    val overlay = TilesOverlay(provider, ctx.applicationContext)
    overlay.setLoadingBackgroundColor(android.graphics.Color.TRANSPARENT)
    overlay.setLoadingLineColor(android.graphics.Color.TRANSPARENT)
    return overlay
}
