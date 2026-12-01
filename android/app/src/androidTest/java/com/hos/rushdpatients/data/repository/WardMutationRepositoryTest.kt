package com.hos.rushdpatients.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

import com.hos.rushdpatients.testutil.DatabaseFixture
import com.hos.rushdpatients.data.mapper.DoctorMapper
import com.hos.rushdpatients.data.model.*
import com.hos.rushdpatients.domain.auth.Session
import com.hos.rushdpatients.domain.sort.SortSpec
import com.hos.rushdpatients.domain.sort.SortSpecCodec
import com.hos.rushdpatients.config.AppConstants
import com.hos.rushdpatients.util.DefaultDispatcherProvider
import com.hos.rushdpatients.util.ShiftDate
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class WardMutationRepositoryTest : DatabaseFixture() {
    private val dispatchers = DefaultDispatcherProvider()
    private val actor = Session("actor", "أرز", null, Role.NON_ADMIN, Instant.EPOCH)
    private fun patients() = PatientRepository(db.patientDao(), db, dispatchers)
    private fun settings() = SettingsRepository(db.settingDao(), dispatchers)
    private fun mutations(): WardMutationRepository {
        val patients = patients()
        val settings = settings()
        return WardMutationRepository(db, patients,
            DoctorRepository(db.doctorDao(), patients, db, settings, dispatchers),
            ShiftRepository(db.shiftDao(), dispatchers), AuditRepository(db.auditDao(), dispatchers), dispatchers)
    }
    private suspend fun seedCurrent() {
        seedShift("today", ShiftDate.current())
        db.doctorDao().upsert(DoctorMapper.toEntity(Doctor(id = "actor", fullName = "أرز", firstName = "أرز",
            lastName = "شجرة", gender = Gender.MALE)))
    }
    @Test fun firstOpenOfFreshWardStoresDefaultAndRenumbersExistingRows() = runBlocking<Unit> {
        seedCurrent()
        val shifts = ShiftRepository(db.shiftDao(), dispatchers)
        shifts.selectCurrent("today")
        assertNull(shifts.getById("today")?.sortSpecJson)
        assertNull(settings().get(AppConstants.SETTING_INITIAL_WARD_SORT_APPLIED))
        patients().upsertAll(listOf(
            Patient(id = "tea", name = "شاي", sortOrder = 1, gender = Gender.MALE, labs = "Hb 12"),
            Patient(id = "coffee", name = "قهوة", sortOrder = 2, gender = Gender.FEMALE)
        ), "today")

        mutations().applyDefaultSortOnce("today")

        assertEquals(SortSpecCodec.encode(SortSpec.DEFAULT), shifts.getById("today")?.sortSpecJson)
        assertEquals("sex_then_name", settings().get(AppConstants.SETTING_INITIAL_WARD_SORT_APPLIED))
        val ordered = patients().getForShift("today")
        assertEquals(listOf("coffee" to 1, "tea" to 2), ordered.map { it.id to it.sortOrder })
        assertEquals("Hb 12", ordered.last().labs)

        for (earlierChoice in listOf(SortSpec.EMPTY, SortSpec.SUPERVISOR)) {
            settings().putBoolean(AppConstants.SETTING_INITIAL_WARD_SORT_APPLIED, true)
            shifts.updateSortSpec("today", SortSpecCodec.encode(earlierChoice))
            mutations().applyDefaultSortOnce("today")
            assertEquals(SortSpecCodec.encode(SortSpec.DEFAULT), shifts.getById("today")?.sortSpecJson)
            assertEquals(ordered, patients().getForShift("today"))
            assertEquals("sex_then_name", settings().get(AppConstants.SETTING_INITIAL_WARD_SORT_APPLIED))
        }

        for (laterChoice in listOf(SortSpec.EMPTY, SortSpec.SUPERVISOR)) {
            val encoded = SortSpecCodec.encode(laterChoice)
            mutations().setShiftSort("today", encoded, actor)
            val beforeReopen = patients().getForShift("today")
            repeat(2) { mutations().applyDefaultSortOnce("today") }
            assertEquals(encoded, shifts.getById("today")?.sortSpecJson)
            assertEquals(beforeReopen, patients().getForShift("today"))
            assertEquals("sex_then_name", settings().get(AppConstants.SETTING_INITIAL_WARD_SORT_APPLIED))
        }
    }
    @Test fun clinicalCompletionDoesNotCreateAttributionOrAuditStamps() = runBlocking<Unit> {
        seedCurrent()
        val mutations = mutations()
        mutations.addPatient(Patient(id = "a", name = "شاي", tasks = listOf(PatientTask("task", "فحص"))), "today")
        val draft = requireNotNull(patients().getById("a"))
        val saved = mutations.updatePatient(draft.copy(tasks = listOf(draft.tasks.single().copy(done = true,
            completedByDoctorId = "forged", completedByName = "forged", completedAtEpochMillis = 1))), "today")
        val task = saved.tasks.single()
        assertTrue(task.done)
        assertNull(task.completedByDoctorId)
        assertNull(task.completedByName)
        assertNull(task.completedAtEpochMillis)
        assertNull(saved.lastEditedByDoctorId)
        assertNull(saved.lastEditedByName)
        assertTrue(db.auditDao().getForPatient("a").isEmpty())
    }
    @Test fun lastClinicalSaveWinsWithoutAuditOrRevisionPrompt() = runBlocking<Unit> {
        seedCurrent()
        val mutations = mutations()
        mutations.addPatient(Patient(id = "a", name = "شاي"), "today")
        val draft = requireNotNull(patients().getById("a"))
        mutations.updatePatient(draft.copy(labs = "first"), "today")
        val saved = mutations.updatePatient(draft.copy(labs = "last"), "today")
        assertEquals("last", patients().getById("a")?.labs)
        assertEquals(3L, saved.revision)
        assertTrue(db.auditDao().getForPatient("a").isEmpty())
    }
    @Test fun storedSectionDateDoesNotLockEditingButMissingSectionIsRejected() = runBlocking<Unit> {
        seedShift("continuous", ShiftDate.current().minusDays(1))
        mutations().addPatient(Patient(id = "a", name = "شاي"), "continuous")
        assertEquals("continuous", patients().getShiftId("a"))
        try { mutations().addPatient(Patient(id = "missing-section", name = "قهوة"), "missing")
            fail("Missing section accepted") } catch (_: IllegalArgumentException) { }
        assertNull(patients().getById("missing-section"))
        assertTrue(db.auditDao().getForPatient("a").isEmpty())
    }
}
