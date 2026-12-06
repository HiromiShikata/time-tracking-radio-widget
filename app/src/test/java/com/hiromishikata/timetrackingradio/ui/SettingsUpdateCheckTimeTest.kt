package com.hiromishikata.timetrackingradio.ui

import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TimePicker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.impl.WorkManagerImpl
import com.hiromishikata.timetrackingradio.R
import com.hiromishikata.timetrackingradio.TestApplication
import com.hiromishikata.timetrackingradio.adapter.update.UpdateCheckWorker
import com.hiromishikata.timetrackingradio.adapter.store.KeyValueDiagnosticLogRepository
import com.hiromishikata.timetrackingradio.adapter.store.KeyValueUpdateCheckTimeRepository
import com.hiromishikata.timetrackingradio.adapter.store.SETTINGS_PREFERENCES_NAME
import com.hiromishikata.timetrackingradio.adapter.store.SharedPreferencesKeyValueStore
import com.hiromishikata.timetrackingradio.adapter.widget.installWorkManagerForTests
import com.hiromishikata.timetrackingradio.domain.DiagnosticEventType
import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeUtc
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApplication::class)
class SettingsUpdateCheckTimeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val originalExecutor = SettingsActivity.backgroundExecutor
    private val preferences get() = context.getSharedPreferences(SETTINGS_PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val store get() = SharedPreferencesKeyValueStore(preferences)

    @Before
    fun setUp() {
        SettingsActivity.backgroundExecutor = Executor { it.run() }
        installWorkManagerForTests(context)
    }

    @After
    fun tearDown() {
        SettingsActivity.backgroundExecutor = originalExecutor
        installWorkManagerForTests(context)
    }

    private fun launch(): SettingsActivity =
        Robolectric.buildActivity(SettingsActivity::class.java, Intent(context, SettingsActivity::class.java)).setup().get()

    private fun buttonText(activity: SettingsActivity): String =
        activity.findViewById<Button>(R.id.update_check_time_button).text.toString()

    private fun storeTime(hour: Int, minute: Int) {
        KeyValueUpdateCheckTimeRepository(store).write(UpdateCheckTimeUtc(hour, minute))
    }

    private fun activeDailyChecks(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork("app-update-check").get().filter { !it.state.isFinished }

    private fun millisUntilNext(hour: Int, minute: Int, now: Instant): Long {
        val today = now.atZone(ZoneOffset.UTC).toLocalDate().atTime(hour, minute).toInstant(ZoneOffset.UTC)
        val next = if (today.isAfter(now)) today else today.plus(Duration.ofDays(1))
        return Duration.between(now, next).toMillis()
    }

    private fun findTimePicker(view: View): TimePicker? {
        if (view is TimePicker) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) findTimePicker(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    @Test
    fun theButtonShowsTheDefaultElevenUtcWhenNoTimeWasEverSet() {
        assertEquals("Daily update check time (UTC): 11:00", buttonText(launch()))
    }

    @Test
    fun theButtonShowsTheStoredTime() {
        data class Case(val hour: Int, val minute: Int, val expectedText: String)
        val cases = listOf(
            Case(3, 5, "Daily update check time (UTC): 03:05"),
            Case(0, 0, "Daily update check time (UTC): 00:00"),
            Case(23, 59, "Daily update check time (UTC): 23:59"),
            Case(11, 0, "Daily update check time (UTC): 11:00"),
        )
        cases.forEach { case ->
            preferences.edit().clear().commit()
            storeTime(case.hour, case.minute)
            assertEquals(case.expectedText, case.expectedText, buttonText(launch()))
        }
    }

    @Test
    fun aMalformedStoredTimeShowsTheDefault() {
        preferences.edit().putString("update_check_time_utc", "not-a-time").commit()
        assertEquals("Daily update check time (UTC): 11:00", buttonText(launch()))
    }

    @Test
    fun openingTheSettingsScreenEnqueuesNoUpdateCheckWork() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java, Intent(context, SettingsActivity::class.java))
        controller.setup()
        controller.pause().resume().pause().resume()
        val work = WorkManager.getInstance(context).getWorkInfosByTag(UpdateCheckWorker::class.java.name).get()
        assertTrue("update check work was enqueued: $work", work.isEmpty())
        listOf("app-update-check", "app-update-check-once", "app-update-check-foreground").forEach { name ->
            assertTrue(name, WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get().isEmpty())
        }
    }

    @Test
    fun choosingATimePersistsItReschedulesTheDailyCheckAndRefreshesTheButton() {
        data class Case(val hour: Int, val minute: Int, val expectedStored: String, val expectedText: String)
        val cases = listOf(
            Case(7, 45, "07:45", "Daily update check time (UTC): 07:45"),
            Case(0, 0, "00:00", "Daily update check time (UTC): 00:00"),
            Case(23, 59, "23:59", "Daily update check time (UTC): 23:59"),
            Case(11, 0, "11:00", "Daily update check time (UTC): 11:00"),
        )
        cases.forEach { case ->
            preferences.edit().clear().commit()
            installWorkManagerForTests(context)
            val activity = launch()
            val before = Instant.now()
            activity.chooseUpdateCheckTime(case.hour, case.minute)
            val after = Instant.now()
            val label = "${case.hour}:${case.minute}"
            assertEquals(label, case.expectedStored, preferences.getString("update_check_time_utc", null))
            assertEquals(label, UpdateCheckTimeUtc(case.hour, case.minute), KeyValueUpdateCheckTimeRepository(store).read())
            assertEquals(label, case.expectedText, buttonText(activity))
            val check = activeDailyChecks().single()
            assertEquals(label, TimeUnit.HOURS.toMillis(24), check.periodicityInfo!!.repeatIntervalMillis)
            val lowest = millisUntilNext(case.hour, case.minute, after)
            val highest = millisUntilNext(case.hour, case.minute, before)
            assertTrue(
                "$label: initial delay ${check.initialDelayMillis} not within $lowest..$highest",
                check.initialDelayMillis in (lowest - 2_000L)..(highest + 2_000L),
            )
        }
    }

    @Test
    fun choosingATimeReplacesTheExistingDailyCheck() {
        val activity = launch()
        activity.chooseUpdateCheckTime(7, 45)
        val first = activeDailyChecks().single()
        activity.chooseUpdateCheckTime(8, 15)
        val second = activeDailyChecks().single()
        assertTrue(first.id != second.id)
        assertEquals(1, activeDailyChecks().size)
        assertEquals("Daily update check time (UTC): 08:15", buttonText(activity))
    }

    @Test
    fun tappingTheButtonOpensA24HourTimePickerWithTheStoredTimeAndOkAppliesTheChoice() {
        data class Case(val name: String, val stored: UpdateCheckTimeUtc?, val expectedHour: Int, val expectedMinute: Int)
        val cases = listOf(
            Case("never set", null, 11, 0),
            Case("stored 03:05", UpdateCheckTimeUtc(3, 5), 3, 5),
            Case("stored 23:59", UpdateCheckTimeUtc(23, 59), 23, 59),
        )
        cases.forEach { case ->
            preferences.edit().clear().commit()
            installWorkManagerForTests(context)
            case.stored?.let { storeTime(it.hour, it.minute) }
            val activity = launch()
            activity.findViewById<Button>(R.id.update_check_time_button).performClick()
            val dialog = ShadowDialog.getLatestDialog()
            assertTrue("${case.name}: ${dialog?.javaClass}", dialog is TimePickerDialog)
            assertTrue(case.name, dialog.isShowing)
            val picker = findTimePicker(dialog.window!!.decorView)
            assertNotNull(case.name, picker)
            assertEquals(case.name, case.expectedHour, picker!!.hour)
            assertEquals(case.name, case.expectedMinute, picker.minute)
            assertTrue(case.name, picker.is24HourView)
            picker.hour = 6
            picker.minute = 20
            (dialog as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertEquals(case.name, UpdateCheckTimeUtc(6, 20), KeyValueUpdateCheckTimeRepository(store).read())
            assertEquals(case.name, "Daily update check time (UTC): 06:20", buttonText(activity))
            val check = activeDailyChecks().single()
            assertEquals(case.name, TimeUnit.HOURS.toMillis(24), check.periodicityInfo!!.repeatIntervalMillis)
        }
    }

    @Test
    fun cancellingTheTimePickerChangesNothing() {
        storeTime(3, 5)
        val activity = launch()
        activity.findViewById<Button>(R.id.update_check_time_button).performClick()
        val dialog = ShadowDialog.getLatestDialog() as TimePickerDialog
        val picker = findTimePicker(dialog.window!!.decorView)!!
        picker.hour = 20
        picker.minute = 30
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        assertEquals(UpdateCheckTimeUtc(3, 5), KeyValueUpdateCheckTimeRepository(store).read())
        assertEquals("Daily update check time (UTC): 03:05", buttonText(activity))
        assertTrue(activeDailyChecks().isEmpty())
    }

    @Test
    fun aReschedulingFailureIsCaughtLoggedAndRecordedAndTheChoiceIsStillSaved() {
        val activity = launch()
        WorkManagerImpl.setDelegate(null)
        activity.chooseUpdateCheckTime(5, 10)
        assertEquals(UpdateCheckTimeUtc(5, 10), KeyValueUpdateCheckTimeRepository(store).read())
        assertEquals("Daily update check time (UTC): 05:10", buttonText(activity))
        val recorded = KeyValueDiagnosticLogRepository(store).readAll().filter { it.type == DiagnosticEventType.EXCEPTION }
        assertEquals(recorded.toString(), 1, recorded.size)
        assertTrue(recorded.single().detail, recorded.single().detail.contains("IllegalStateException"))
    }

    @Test
    fun choosingATimeUnderAnArabicDefaultLocaleStoresAsciiDigitsAndReschedulesToThatTime() {
        val original = java.util.Locale.getDefault()
        try {
            listOf("ar-EG", "ar-SA").forEach { tag ->
                java.util.Locale.setDefault(java.util.Locale.forLanguageTag(tag))
                preferences.edit().clear().commit()
                installWorkManagerForTests(context)
                val activity = launch()
                val before = Instant.now()
                activity.chooseUpdateCheckTime(3, 0)
                val after = Instant.now()
                assertEquals(tag, "03:00", preferences.getString("update_check_time_utc", null))
                assertEquals(tag, UpdateCheckTimeUtc(3, 0), KeyValueUpdateCheckTimeRepository(store).read())
                assertEquals(tag, "Daily update check time (UTC): 03:00", buttonText(activity))
                val check = activeDailyChecks().single()
                val lowest = millisUntilNext(3, 0, after)
                val highest = millisUntilNext(3, 0, before)
                assertTrue(
                    "$tag: initial delay ${check.initialDelayMillis} not within $lowest..$highest",
                    check.initialDelayMillis in (lowest - 2_000L)..(highest + 2_000L),
                )
            }
        } finally {
            java.util.Locale.setDefault(original)
        }
    }
}
