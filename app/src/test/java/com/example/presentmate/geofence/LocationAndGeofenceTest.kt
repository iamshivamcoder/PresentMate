package com.example.presentmate.geofence

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.presentmate.SearchHistoryRepository
import com.example.presentmate.data.GeofencePreferencesRepository
import com.example.presentmate.data.SavedPlaceDao
import com.example.presentmate.data.SavedPlacesRepository
import com.example.presentmate.db.AttendanceDao
import com.example.presentmate.db.AttendanceRecord
import com.example.presentmate.db.PresentMateDatabase
import com.example.presentmate.di.GeofenceBroadcastReceiverEntryPoint
import com.example.presentmate.di.getEntryPoint
import com.example.presentmate.util.MainDispatcherRule
import com.example.presentmate.utils.LocationUtils
import com.example.presentmate.viewmodel.LocationPickerViewModel
import com.example.presentmate.viewmodel.LocationViewModel
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.firebase.auth.FirebaseAuth
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.util.GeoPoint
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocationAndGeofenceTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var app: Application
    private lateinit var attendanceDao: AttendanceDao

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(GEOFENCE_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences(SEARCH_HISTORY_PREFS, Context.MODE_PRIVATE).edit().clear().commit()

        attendanceDao = mockk(relaxed = true)

        mockkStatic(FirebaseAuth::class)
        val mockAuth = mockk<FirebaseAuth>(relaxed = true) {
            every { currentUser } returns mockk(relaxed = true) {
                every { uid } returns TEST_UID
            }
        }
        every { FirebaseAuth.getInstance() } returns mockAuth

        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Log.e(any(), any()) } returns 0
        every { Log.e(any(), any(), any()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun mockExitReceiverEntryPoint() {
        val entryPoint = mockk<GeofenceBroadcastReceiverEntryPoint>()
        every { entryPoint.attendanceDao() } returns attendanceDao
        every { entryPoint.applicationScope() } returns CoroutineScope(mainDispatcherRule.testDispatcher)

        mockkStatic(::getEntryPoint)
        every { getEntryPoint(any()) } returns entryPoint

        mockkObject(GeofenceNotificationUtils)
        every { GeofenceNotificationUtils.dismissExitConfirmation(any()) } just runs
    }

    private fun mockLocationVmEnvironment(
        locationEnabled: Boolean,
        fineGranted: Boolean,
        backgroundGranted: Boolean
    ) {
        val mockDb = mockk<PresentMateDatabase>(relaxed = true)
        val mockSavedPlaceDao = mockk<SavedPlaceDao>(relaxed = true)
        every { mockDb.savedPlaceDao() } returns mockSavedPlaceDao
        every { mockSavedPlaceDao.getAll(any()) } returns flowOf(emptyList())
        mockkObject(PresentMateDatabase.Companion)
        every { PresentMateDatabase.getDatabase(any()) } returns mockDb

        mockkObject(LocationUtils)
        every { LocationUtils.isLocationEnabled(any()) } returns locationEnabled

        mockkStatic(ContextCompat::class)
        every { ContextCompat.checkSelfPermission(any(), any()) } answers {
            val permission = secondArg<String>()
            when (permission) {
                Manifest.permission.ACCESS_FINE_LOCATION ->
                    if (fineGranted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
                Manifest.permission.ACCESS_BACKGROUND_LOCATION ->
                    if (backgroundGranted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
                else -> PackageManager.PERMISSION_GRANTED
            }
        }

        mockkObject(GeofenceUtils)
        every { GeofenceUtils.createGeofencePendingIntent(any()) } returns mockk(relaxed = true)

        mockkConstructor(GeofenceManager::class)
        every { anyConstructed<GeofenceManager>().addGeofence(any(), any(), any(), any(), any()) } just runs
        every { anyConstructed<GeofenceManager>().removeGeofence(any()) } just runs
    }

    @Test
    fun geofencePrefs_doubleLatLonRoundtripPreservesFullPrecision() {
        val preciseLat = 19.076090123456789
        val preciseLon = 72.877426987654321
        // Confirm Float would truncate these coordinates
        assertNotEquals(preciseLat, preciseLat.toFloat().toDouble(), 0.0)
        assertNotEquals(preciseLon, preciseLon.toFloat().toDouble(), 0.0)

        GeofencePreferencesRepository.setGeofenceLocationDouble(app, preciseLat, preciseLon)

        assertEquals(preciseLat, GeofencePreferencesRepository.getGeofenceLatitudeDouble(app), 0.0)
        assertEquals(preciseLon, GeofencePreferencesRepository.getGeofenceLongitudeDouble(app), 0.0)
    }

    @Test
    fun geofencePrefs_stateFieldsClearSelectedPlaceAndRevisionIncrements() {
        val initialRevision = GeofencePreferencesRepository.revision.value

        assertNull(GeofencePreferencesRepository.isInsideGeofence(app))
        assertEquals(0L, GeofencePreferencesRepository.getLastTransitionTimeMs(app))
        assertNull(GeofencePreferencesRepository.getLastTransitionPlaceName(app))
        assertFalse(GeofencePreferencesRepository.isAutoEndOnExitEnabled(app))

        GeofencePreferencesRepository.setInsideGeofence(app, true)
        GeofencePreferencesRepository.setLastTransitionTimeMs(app, 123_456_789L)
        GeofencePreferencesRepository.setLastTransitionPlaceName(app, "Central Library")
        GeofencePreferencesRepository.setAutoEndOnExitEnabled(app, true)
        GeofencePreferencesRepository.saveGeofenceSelection(
            context = app,
            placeId = 7,
            placeName = "Central Library",
            latitude = 19.07609012345,
            longitude = 72.87742698765,
            radius = 250f,
            enabled = true
        )

        assertEquals(true, GeofencePreferencesRepository.isInsideGeofence(app))
        assertEquals(123_456_789L, GeofencePreferencesRepository.getLastTransitionTimeMs(app))
        assertEquals("Central Library", GeofencePreferencesRepository.getLastTransitionPlaceName(app))
        assertTrue(GeofencePreferencesRepository.isAutoEndOnExitEnabled(app))
        assertEquals(initialRevision + 5, GeofencePreferencesRepository.revision.value)

        GeofencePreferencesRepository.clearSelectedPlace(app)

        assertEquals(-1, GeofencePreferencesRepository.getGeofencePlaceId(app))
        assertEquals("Work Location", GeofencePreferencesRepository.getGeofencePlaceName(app))
        assertEquals(0.0, GeofencePreferencesRepository.getGeofenceLatitudeDouble(app), 0.0)
        assertEquals(0.0, GeofencePreferencesRepository.getGeofenceLongitudeDouble(app), 0.0)
        assertFalse(GeofencePreferencesRepository.isGeofenceEnabled(app))
        assertNull(GeofencePreferencesRepository.isInsideGeofence(app))
        assertEquals(initialRevision + 6, GeofencePreferencesRepository.revision.value)
    }

    @Test
    fun geofenceExitActionReceiver_end_closesMatchingSessionAtClampedExitTimeAndDismisses() {
        mockExitReceiverEntryPoint()
        val ongoing = AttendanceRecord(id = 42, userId = TEST_UID, date = 1_000L, timeIn = 5_000L, timeOut = null)
        every { attendanceDao.getOngoingSession(TEST_UID) } returns ongoing

        val updatedSlot = slot<AttendanceRecord>()
        val firstLatch = CountDownLatch(1)
        coEvery { attendanceDao.updateRecord(capture(updatedSlot)) } answers { firstLatch.countDown() }

        // Normal exit after timeIn
        val normalIntent = Intent(GeofenceNotificationUtils.ACTION_GEOFENCE_EXIT_END).apply {
            putExtra(GeofenceNotificationUtils.EXTRA_RECORD_ID, 42)
            putExtra(GeofenceNotificationUtils.EXTRA_EXIT_TIME_MS, 9_000L)
            putExtra(GeofenceNotificationUtils.EXTRA_PLACE_NAME, "Library")
        }
        GeofenceExitActionReceiver().onReceive(app, normalIntent)
        assertTrue("Expected updateRecord for normal exit", firstLatch.await(5, TimeUnit.SECONDS))
        assertEquals(9_000L, updatedSlot.captured.timeOut)

        // Exit time earlier than timeIn must clamp >= timeIn
        val clampLatch = CountDownLatch(1)
        coEvery { attendanceDao.updateRecord(capture(updatedSlot)) } answers { clampLatch.countDown() }
        val earlyIntent = Intent(GeofenceNotificationUtils.ACTION_GEOFENCE_EXIT_END).apply {
            putExtra(GeofenceNotificationUtils.EXTRA_RECORD_ID, 42)
            putExtra(GeofenceNotificationUtils.EXTRA_EXIT_TIME_MS, 2_000L)
            putExtra(GeofenceNotificationUtils.EXTRA_PLACE_NAME, "Library")
        }
        GeofenceExitActionReceiver().onReceive(app, earlyIntent)
        assertTrue("Expected updateRecord for clamped exit", clampLatch.await(5, TimeUnit.SECONDS))
        assertEquals(5_000L, updatedSlot.captured.timeOut)

        verify(exactly = 2) { GeofenceNotificationUtils.dismissExitConfirmation(any()) }
    }

    @Test
    fun geofenceExitActionReceiver_end_ignoresMismatchedRecordIdAndAlreadyClosedSession() {
        mockExitReceiverEntryPoint()
        val ongoing = AttendanceRecord(id = 42, userId = TEST_UID, date = 1_000L, timeIn = 5_000L, timeOut = null)
        every { attendanceDao.getOngoingSession(TEST_UID) } returns ongoing

        val mismatchLatch = CountDownLatch(1)
        every { Log.d("GeofenceExitAction", "No matching ongoing session for recordId=99") } answers {
            mismatchLatch.countDown()
            0
        }
        val mismatchIntent = Intent(GeofenceNotificationUtils.ACTION_GEOFENCE_EXIT_END).apply {
            putExtra(GeofenceNotificationUtils.EXTRA_RECORD_ID, 99)
            putExtra(GeofenceNotificationUtils.EXTRA_EXIT_TIME_MS, 9_000L)
        }
        GeofenceExitActionReceiver().onReceive(app, mismatchIntent)
        assertTrue("Expected mismatch branch", mismatchLatch.await(5, TimeUnit.SECONDS))

        every { attendanceDao.getOngoingSession(TEST_UID) } returns null
        val closedLatch = CountDownLatch(1)
        every { Log.d("GeofenceExitAction", "No matching ongoing session for recordId=42") } answers {
            closedLatch.countDown()
            0
        }
        val closedIntent = Intent(GeofenceNotificationUtils.ACTION_GEOFENCE_EXIT_END).apply {
            putExtra(GeofenceNotificationUtils.EXTRA_RECORD_ID, 42)
            putExtra(GeofenceNotificationUtils.EXTRA_EXIT_TIME_MS, 9_000L)
        }
        GeofenceExitActionReceiver().onReceive(app, closedIntent)
        assertTrue("Expected closed branch", closedLatch.await(5, TimeUnit.SECONDS))

        verify(exactly = 2) { GeofenceNotificationUtils.dismissExitConfirmation(any()) }
        coVerify(exactly = 0) { attendanceDao.updateRecord(any()) }
    }

    @Test
    fun geofenceExitActionReceiver_stillHere_keepsSessionOpenAndDismissesNotification() {
        mockExitReceiverEntryPoint()
        val latch = CountDownLatch(1)
        every { Log.d("GeofenceExitAction", match { it.contains("keeping session active") }) } answers {
            latch.countDown()
            0
        }

        val intent = Intent(GeofenceNotificationUtils.ACTION_GEOFENCE_EXIT_STILL_HERE).apply {
            putExtra(GeofenceNotificationUtils.EXTRA_RECORD_ID, 42)
            putExtra(GeofenceNotificationUtils.EXTRA_PLACE_NAME, "Library")
        }
        GeofenceExitActionReceiver().onReceive(app, intent)
        assertTrue("Expected still-here branch", latch.await(5, TimeUnit.SECONDS))

        verify(exactly = 1) { GeofenceNotificationUtils.dismissExitConfirmation(any()) }
        verify(exactly = 0) { attendanceDao.getOngoingSession(any()) }
        coVerify(exactly = 0) { attendanceDao.updateRecord(any()) }
    }

    @Test
    fun searchHistoryRepository_jsonRoundtripDedupOrderingMaxLimitAndLegacyMigration() {
        val repo = SearchHistoryRepository(app)
        assertEquals(emptyList<String>(), repo.getSearchHistory())

        // Ordering (most recent first) & case-insensitive deduplication
        repo.addToSearchHistory("Library")
        repo.addToSearchHistory("Main Hall")
        repo.addToSearchHistory("  library  ")
        repo.addToSearchHistory("   ")
        assertEquals(listOf("library", "Main Hall"), repo.getSearchHistory())

        repo.removeFromSearchHistory("MAIN HALL")
        assertEquals(listOf("library"), repo.getSearchHistory())

        // Max limit of 30 entries
        repo.clearHistory()
        for (i in 1..35) {
            repo.addToSearchHistory("Place $i")
        }
        val capped = repo.getSearchHistory()
        assertEquals(30, capped.size)
        assertEquals("Place 35", capped.first())
        assertEquals("Place 6", capped.last())

        // Legacy null-delimited migration caps first returned list and persists JSON
        val legacyRaw = (1..35).joinToString("\u0000") { "Legacy $it" }
        app.getSharedPreferences(SEARCH_HISTORY_PREFS, Context.MODE_PRIVATE)
            .edit().putString("history_ordered", legacyRaw).commit()

        val migratedFirstRead = repo.getSearchHistory()
        assertEquals(30, migratedFirstRead.size)
        assertEquals("Legacy 1", migratedFirstRead.first())
        assertEquals("Legacy 30", migratedFirstRead.last())

        val persistedRaw = app.getSharedPreferences(SEARCH_HISTORY_PREFS, Context.MODE_PRIVATE)
            .getString("history_ordered", "")
            .orEmpty()
        assertTrue(persistedRaw.trim().startsWith("["))
        assertEquals(migratedFirstRead, repo.getSearchHistory())
    }

    @Test
    fun locationViewModel_setTrackingEnabledTrue_blocksWhenGpsIsOff() = runTest {
        mockLocationVmEnvironment(locationEnabled = false, fineGranted = true, backgroundGranted = true)
        GeofencePreferencesRepository.saveGeofenceSelection(
            context = app,
            placeId = 1,
            placeName = "Library",
            latitude = 19.0760,
            longitude = 72.8777,
            radius = 200f,
            enabled = false
        )

        val viewModel = LocationViewModel(app)
        advanceUntilIdle()

        viewModel.setTrackingEnabled(true)
        advanceUntilIdle()

        assertFalse(viewModel.isTrackingEnabled.value)
        assertFalse(GeofencePreferencesRepository.isGeofenceEnabled(app))
        assertTrue(viewModel.statusState.value.errorMessage?.contains("Location Services", ignoreCase = true) == true)
        verify(exactly = 0) { anyConstructed<GeofenceManager>().addGeofence(any(), any(), any(), any(), any()) }
    }

    @Test
    fun locationViewModel_setTrackingEnabledTrue_blocksWhenPermissionDenied() = runTest {
        mockLocationVmEnvironment(locationEnabled = true, fineGranted = false, backgroundGranted = true)
        GeofencePreferencesRepository.saveGeofenceSelection(
            context = app,
            placeId = 1,
            placeName = "Library",
            latitude = 19.0760,
            longitude = 72.8777,
            radius = 200f,
            enabled = false
        )

        val viewModel = LocationViewModel(app)
        advanceUntilIdle()

        viewModel.setTrackingEnabled(true)
        advanceUntilIdle()

        assertFalse(viewModel.isTrackingEnabled.value)
        assertFalse(GeofencePreferencesRepository.isGeofenceEnabled(app))
        assertTrue(viewModel.statusState.value.errorMessage?.contains("permission", ignoreCase = true) == true)
        verify(exactly = 0) { anyConstructed<GeofenceManager>().addGeofence(any(), any(), any(), any(), any()) }

        // Also verify background-location-only denial blocks tracking
        every { ContextCompat.checkSelfPermission(any(), Manifest.permission.ACCESS_FINE_LOCATION) } returns PackageManager.PERMISSION_GRANTED
        every { ContextCompat.checkSelfPermission(any(), Manifest.permission.ACCESS_BACKGROUND_LOCATION) } returns PackageManager.PERMISSION_DENIED

        viewModel.setTrackingEnabled(true)
        advanceUntilIdle()

        assertFalse(viewModel.isTrackingEnabled.value)
        assertTrue(viewModel.statusState.value.errorMessage?.contains("background location", ignoreCase = true) == true)
        verify(exactly = 0) { anyConstructed<GeofenceManager>().addGeofence(any(), any(), any(), any(), any()) }
    }

    @Test
    fun locationViewModel_setTrackingEnabledFalse_disablesTrackingAndRemovesActiveGeofence() = runTest {
        mockLocationVmEnvironment(locationEnabled = true, fineGranted = true, backgroundGranted = true)
        GeofencePreferencesRepository.saveGeofenceSelection(
            context = app,
            placeId = 1,
            placeName = "Library",
            latitude = 19.0760,
            longitude = 72.8777,
            radius = 200f,
            enabled = true
        )

        val viewModel = LocationViewModel(app)
        advanceUntilIdle()
        assertTrue(viewModel.isTrackingEnabled.value)

        viewModel.setTrackingEnabled(false)
        advanceUntilIdle()

        assertFalse(viewModel.isTrackingEnabled.value)
        assertFalse(GeofencePreferencesRepository.isGeofenceEnabled(app))
        verify(exactly = 1) { anyConstructed<GeofenceManager>().removeGeofence(any()) }
    }

    @Test
    fun locationPickerViewModel_coordinateParsingAndValidation() = runTest {
        val defaultAddress = Address(Locale.US).apply {
            setAddressLine(0, "Mumbai, India")
            featureName = "Mumbai"
        }
        val geocoder = mockk<Geocoder>(relaxed = true)
        mockkStatic(Geocoder::class)
        every { Geocoder.isPresent() } returns true
        every {
            geocoder.getFromLocation(any(), any(), any(), any<Geocoder.GeocodeListener>())
        } answers {
            arg<Geocoder.GeocodeListener>(3).onGeocode(mutableListOf(defaultAddress))
        }

        val searchHistoryRepository = mockk<SearchHistoryRepository>(relaxed = true) {
            every { getSearchHistory() } returns emptyList()
        }
        val savedPlacesRepository = mockk<SavedPlacesRepository>(relaxed = true) {
            every { getAll() } returns flowOf(emptyList())
        }
        val fusedClient = mockk<FusedLocationProviderClient>(relaxed = true)

        val viewModel = LocationPickerViewModel(
            geocoder = geocoder,
            searchHistoryRepository = searchHistoryRepository,
            savedPlacesRepository = savedPlacesRepository,
            fusedLocationProviderClient = fusedClient
        )
        advanceUntilIdle()

        val valid = viewModel.parseCoordinates("19.0760, 72.8777")
        assertNotNull(valid)
        assertEquals(19.0760, valid!!.latitude, 1e-6)
        assertEquals(72.8777, valid.longitude, 1e-6)

        val validNegativeSpace = viewModel.parseCoordinates("-33.8688 151.2093")
        assertNotNull(validNegativeSpace)
        assertEquals(-33.8688, validNegativeSpace!!.latitude, 1e-6)
        assertEquals(151.2093, validNegativeSpace.longitude, 1e-6)

        assertNull(viewModel.parseCoordinates("not a coordinate"))
        assertNull(viewModel.parseCoordinates("95.0, 200.0"))
        assertNull(viewModel.parseCoordinates("-91.0, 0.0"))
        assertNull(viewModel.parseCoordinates("0.0, 181.0"))

        // End-to-end explicit search for valid coordinates selects the point directly
        viewModel.onPerformSearch("19.0760, 72.8777")
        advanceUntilIdle()
        val selected = viewModel.uiState.value.selectedLocation
        assertNotNull(selected)
        assertEquals(GeoPoint(19.0760, 72.8777).latitude, selected!!.latitude, 1e-6)
        assertEquals(GeoPoint(19.0760, 72.8777).longitude, selected.longitude, 1e-6)
        assertNull(viewModel.uiState.value.error)
    }

    companion object {
        private const val TEST_UID = "test_user"
        private const val GEOFENCE_PREFS = "geofence_prefs"
        private const val SEARCH_HISTORY_PREFS = "search_history"
    }
}
