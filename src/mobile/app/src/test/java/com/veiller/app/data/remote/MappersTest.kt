package com.veiller.app.data.remote

import com.veiller.app.core.model.HealthDataType
import com.veiller.app.core.model.MemberRole
import com.veiller.app.core.model.PlanTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class MappersTest {

    @Test fun `los enums del backend se traducen`() {
        assertEquals(PlanTier.PREMIUM, planOf("Premium"))
        assertEquals(MemberRole.DATA_OWNER, memberRoleOf("DataOwner"))
        assertEquals(MemberRole.ADMIN, memberRoleOf("Admin"))
    }

    @Test fun `todos los consentimientos van y vuelven`() {
        val dtos = HealthDataType.entries.map { ConsentItemDto(it.wire, true) }
        assertEquals(HealthDataType.entries.toList(), dtos.toModel().map { it.type })
    }

    @Test fun `la fecha con desfase del backend se lee`() {
        val code = InviteCodeDto("VLR-7K2Q", "2026-12-09T16:30:24.731734+00:00").toModel()
        assertEquals(Instant.parse("2026-12-09T16:30:24.731734Z"), code.expiresAt)
    }

    @Test fun `un paciente que nunca sincronizó no tiene minutos`() {
        val dto = PatientSummaryDto(circleId = "c", fullName = "Elena", plan = "Free", caregiverCount = 1)
        assertNull(dto.toModel().lastSyncMinutesAgo)
    }
}
