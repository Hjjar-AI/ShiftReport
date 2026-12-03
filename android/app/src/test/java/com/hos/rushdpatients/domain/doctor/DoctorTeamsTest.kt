package com.hos.rushdpatients.domain.doctor

import com.hos.rushdpatients.testutil.Fixtures
import com.hos.rushdpatients.data.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DoctorTeamsTest {
    private val supervisor = Fixtures.doctor(id = "s").copy(clinicalRole = ClinicalRole.SUPERVISOR)
    private val resident = DoctorTeams.assign(Fixtures.doctor(id = "r"), "s")
    @Test fun `assign replaces old team while preserving unrelated options`() {
        val doctor = resident.copy(extraOptions = resident.extraOptions + "displayOption")
        assertEquals(setOf("displayOption", "teamSupervisor:new"), DoctorTeams.assign(doctor, "new").extraOptions)
        assertEquals(setOf("displayOption"), DoctorTeams.assign(doctor, null).extraOptions)
        assertThrows(IllegalArgumentException::class.java) { DoctorTeams.assign(doctor, "bad,id") }
    }
    @Test fun `membership requires a distinct active supervisor and resident role`() {
        DoctorTeams.validate(listOf(resident, supervisor))
        listOf(listOf(resident), listOf(resident, supervisor.copy(deletedAt = Instant.EPOCH)),
            listOf(resident, supervisor.copy(clinicalRole = ClinicalRole.RESIDENT)),
            listOf(resident.copy(clinicalRole = ClinicalRole.SUPERVISOR), supervisor),
            listOf(DoctorTeams.assign(resident, "r")),
            listOf(resident.copy(extraOptions = setOf("teamSupervisor:s", "teamSupervisor:x")), supervisor)
        ).forEach { doctors -> assertThrows(IllegalArgumentException::class.java) { DoctorTeams.validate(doctors) } }

        val firstSupervisor = supervisor.copy(fullName = "أرز مشرف", extraOptions = supervisor.options.withShortName("أرز"))
        val secondSupervisor = supervisor.copy(id = "other", fullName = "بلوط مشرف")
        val emptySupervisor = supervisor.copy(id = "empty", fullName = "مشرف دون مقيمين")
        val firstResident = resident.copy(fullName = "أثأب مقيم", extraOptions = resident.options.withShortName("أثأب"))
        val secondResident = resident.copy(id = "second", fullName = "بندق مقيم")
        val otherTeam = DoctorTeams.assign(Fixtures.doctor(id = "other-resident", fullName = "تين مقيم"), secondSupervisor.id)
        val unassigned = Fixtures.doctor(id = "unassigned", fullName = "جوز مقيم")
        val missingTeam = DoctorTeams.assign(Fixtures.doctor(id = "missing-team", fullName = "دردار مقيم"), "missing")
        val deletedResident = resident.copy(id = "deleted", deletedAt = Instant.EPOCH)
        val registry = listOf(secondSupervisor, secondResident, emptySupervisor, deletedResident, missingTeam,
            otherTeam, firstSupervisor, unassigned, firstResident)
        assertEquals(listOf(
            ResidentRosterGroup("أرز مشرف", listOf("أثأب مقيم", "بندق مقيم")),
            ResidentRosterGroup("بلوط مشرف", listOf("تين مقيم")),
            ResidentRosterGroup(null, listOf("جوز مقيم", "دردار مقيم"))
        ), DoctorTeams.residentRoster(registry))
    }
    @Test fun `patient cover does not reassign team and aliases remap supervisor identity`() {
        assertTrue(DoctorTeams.isCrossTeamCover(resident, "other"))
        assertFalse(DoctorTeams.isCrossTeamCover(resident, "s"))
        assertFalse(DoctorTeams.isCrossTeamCover(resident, null))
        assertEquals("s", resident.teamSupervisorId)
        assertEquals("new", DoctorTeams.remap(listOf(resident), mapOf("s" to "new")).single().teamSupervisorId)
        assertEquals(setOf("local", "teamSupervisor:s"), DoctorTeams.sharedOptions(
            setOf("local", "teamSupervisor:old"), resident))
    }
}
