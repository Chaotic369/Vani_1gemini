package com.example.voiceassistant.router

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionRouterTest {

    @Test
    fun routeResultDefaultsAreConsistent() {
        val r = RouteResult(
            handled = true,
            tier = 1,
            route = "commands:open_app",
            success = true,
            message = "Opened"
        )
        assertTrue(r.handled)
        assertTrue(r.success)
        assertEquals("Opened", r.message)
    }
}
