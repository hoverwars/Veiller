package com.veiller.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CircleTest {
    private val owner = CircleMember("rosa", "Rosa Martínez", MemberRole.DATA_OWNER)
    private val request = JoinRequest("r", "Pedro Ruiz")

    private fun circle(vararg caregivers: CircleMember) =
        Circle("c", owner, 78, PlanTier.FREE, listOf(owner, *caregivers), listOf(request))

    @Test fun `sin administrador el titular resuelve las solicitudes`() {
        assertEquals(listOf(request), circle().requestsForOwner)
        assertEquals(listOf(request), circle(CircleMember("juan", "Juan", MemberRole.CAREGIVER)).requestsForOwner)
    }

    @Test fun `con administrador las resuelve él`() {
        assertEquals(emptyList<JoinRequest>(), circle(CircleMember("laura", "Laura", MemberRole.ADMIN)).requestsForOwner)
    }
}
