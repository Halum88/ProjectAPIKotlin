package ge.bob.mapsapp

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

class MainActivity : AppCompatActivity() {

    private lateinit var mapView: MapView
    private var locationOverlay: MyLocationNewOverlay? = null
    private var locationManager: LocationManager? = null
    private var locationListener: LocationListener? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            startLocationTracking()
        } else {
            Toast.makeText(
                this,
                "Нужно разрешение на геолокацию для поиска позиции",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Configuration.getInstance().load(this, getSharedPreferences("osm_prefs", MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = packageName

        setContentView(R.layout.activity_main)

        mapView = findViewById(R.id.mapView)
        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(15.0)

        checkAndRequestLocation()
    }

    private fun checkAndRequestLocation() {
        val fineGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (fineGranted || coarseGranted) {
            startLocationTracking()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun startLocationTracking() {
        enableLocationOverlay()
        requestCurrentLocation()
    }

    private fun enableLocationOverlay() {
        if (locationOverlay != null) {
            locationOverlay?.enableMyLocation()
            return
        }

        val provider = GpsMyLocationProvider(this).apply {
            addLocationSource("network")
        }
        val overlay = MyLocationNewOverlay(provider, mapView).apply {
            enableMyLocation()
            enableFollowLocation()
            runOnFirstFix {
                val myPoint: GeoPoint? = myLocation
                if (myPoint != null) {
                    runOnUiThread {
                        moveToUserLocation(myPoint)
                    }
                }
            }
        }
        mapView.overlays.add(overlay)
        locationOverlay = overlay
        mapView.invalidate()
    }

    private fun requestCurrentLocation() {
        val hasFine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        val manager = getSystemService(LOCATION_SERVICE) as LocationManager
        locationManager = manager

        val providers = manager.getProviders(true)
        var bestLocation: Location? = null
        for (providerName in providers) {
            try {
                val loc = manager.getLastKnownLocation(providerName) ?: continue
                if (bestLocation == null || loc.accuracy < bestLocation.accuracy) {
                    bestLocation = loc
                }
            } catch (_: SecurityException) {
            }
        }
        if (bestLocation != null) {
            moveToUserLocation(GeoPoint(bestLocation.latitude, bestLocation.longitude))
        }

        val listener = LocationListener { location ->
            moveToUserLocation(GeoPoint(location.latitude, location.longitude))
        }
        locationListener = listener

        for (providerName in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (manager.isProviderEnabled(providerName)) {
                    manager.requestLocationUpdates(providerName, 1000L, 1f, listener)
                }
            } catch (_: SecurityException) {
            }
        }
    }

    private fun moveToUserLocation(point: GeoPoint) {
        mapView.controller.animateTo(point, 16.0, 1000L)
        mapView.overlays.removeAll { it is Marker }
        val userMarker = Marker(mapView).apply {
            position = point
            title = "Текущее положение"
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        mapView.overlays.add(userMarker)
        mapView.invalidate()
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        locationOverlay?.enableMyLocation()
        if (locationListener == null) {
            requestCurrentLocation()
        }
    }

    override fun onPause() {
        super.onPause()
        locationListener?.let { locationManager?.removeUpdates(it) }
        locationListener = null
        locationOverlay?.disableMyLocation()
        mapView.onPause()
    }
}