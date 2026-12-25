package ru.thepirate.bunny.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RcBindingsLoadTest {
    private lateinit var context: Context
    private lateinit var api: FakeRcApi
    private lateinit var owner: BunnyController
    private lateinit var rc: RcController

    private val firstBinding = RcDeviceBinding(11L, "Workstation", "windows", online = true)
    private val secondBinding = RcDeviceBinding(12L, "Laptop", "windows", online = false)

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        api = FakeRcApi()
        owner = loggedInBunnyController(context, api)
        api.bindingCalls.clear()
        rc = RcController(context.applicationContext, owner, api)
    }

    @Test
    fun successfulLoadAppliesBindingsWithoutFailure() {
        api.bindingsHandler = { listOf(firstBinding) }

        rc.loadBindings()
        idleMainLooper()

        assertEquals(listOf(firstBinding), rc.state.bindings)
        assertTrue("successful load marks bindings as loaded", rc.state.loaded)
        assertFalse("successful load stops loading", rc.state.loading)
        assertNull("successful load must not report an error", rc.state.error)
        assertEquals(1, api.bindingCalls.size)
    }

    @Test
    fun successfulQuietRefreshReplacesBindings() {
        api.bindingsHandler = { listOf(firstBinding) }
        rc.loadBindings()
        idleMainLooper()

        api.bindingsHandler = { listOf(secondBinding) }
        rc.loadBindings()
        idleMainLooper()

        assertEquals(listOf(secondBinding), rc.state.bindings)
        assertTrue(rc.state.loaded)
        assertFalse(rc.state.loading)
        assertNull(rc.state.error)
        assertEquals(2, api.bindingCalls.size)
    }

    @Test
    fun failedInitialLoadReportsMappedError() {
        api.bindingsHandler = { throw NetworkFailure(IOException("offline")) }

        rc.loadBindings()
        idleMainLooper()

        assertTrue("failed first load is settled", rc.state.loaded)
        assertFalse(rc.state.loading)
        assertEquals(UiError.Network, rc.state.error)
        assertTrue(rc.state.bindings.isEmpty())
    }

    @Test
    fun failedQuietRefreshKeepsLastKnownBindingsAndStaysQuiet() {
        api.bindingsHandler = { listOf(firstBinding) }
        rc.loadBindings()
        idleMainLooper()
        assertTrue(rc.state.isQuietBindingsRefresh())

        api.bindingsHandler = { throw NetworkFailure(IOException("offline")) }
        rc.loadBindings()
        idleMainLooper()

        assertEquals("quiet failure keeps previous bindings", listOf(firstBinding), rc.state.bindings)
        assertTrue(rc.state.loaded)
        assertFalse(rc.state.loading)
        assertNull("quiet failure must not surface an error", rc.state.error)
    }

    @Test
    fun failedQuietRefreshAfterLoadedStateDoesNotCallFailureWithVisibleFlag() {
        api.bindingsHandler = { listOf(firstBinding) }
        rc.loadBindings()
        idleMainLooper()
        val loaded = rc.state

        api.bindingsHandler = { throw CloudApiException(503, null, null, "unavailable") }
        rc.loadBindings()
        idleMainLooper()

        assertEquals(loaded.bindings, rc.state.bindings)
        assertNull(rc.state.error)
        val confirmed = RcCheckUiState.Confirmed("123456789", "mvs_main", "Main")
        val emptySessions = RcSessionsUiState.Ready(emptyList(), null, false)
        assertEquals(PcStatus.Connected, resolvePcStatus(rc.state, confirmed, emptySessions))
    }
}
