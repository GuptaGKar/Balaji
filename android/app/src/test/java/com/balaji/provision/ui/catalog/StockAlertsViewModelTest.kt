package com.balaji.provision.ui.catalog

import com.balaji.provision.data.repository.RequestOutcome
import com.balaji.provision.data.repository.StockAlertsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StockAlertsViewModelTest {

    private class FakeRepository : StockAlertsRepository {
        var subscribed = false
        var loadFailure: String? = null
        var writeFailure: String? = null
        var subscribes = 0
        var unsubscribes = 0

        override suspend fun isSubscribed(productId: String): RequestOutcome<Boolean> =
            loadFailure?.let { RequestOutcome.Failure(it) }
                ?: RequestOutcome.Success(subscribed)

        override suspend fun subscribe(productId: String): RequestOutcome<Unit> {
            subscribes++
            return writeFailure?.let { RequestOutcome.Failure(it) }
                ?: RequestOutcome.Success(Unit)
        }

        override suspend fun unsubscribe(productId: String): RequestOutcome<Unit> {
            unsubscribes++
            return writeFailure?.let { RequestOutcome.Failure(it) }
                ?: RequestOutcome.Success(Unit)
        }
    }

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeRepository()
    private lateinit var viewModel: StockAlertsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = StockAlertsViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `load reports an existing subscription`() = runTest {
        repository.subscribed = true

        viewModel.load("p-1")
        runCurrent()

        val state = viewModel.state.value
        assertEquals("p-1", state.productId)
        assertFalse(state.loading)
        assertTrue(state.subscribed)
    }

    @Test
    fun `toggle subscribes then cancels`() = runTest {
        viewModel.load("p-1")
        runCurrent()

        viewModel.toggle("p-1")
        runCurrent()
        assertTrue(viewModel.state.value.subscribed)
        assertEquals(1, repository.subscribes)

        viewModel.toggle("p-1")
        runCurrent()
        assertFalse(viewModel.state.value.subscribed)
        assertEquals(1, repository.unsubscribes)
    }

    @Test
    fun `a failed write keeps the previous state and shows the reason`() = runTest {
        repository.writeFailure = "Could not update your restock alert."

        viewModel.load("p-1")
        runCurrent()
        viewModel.toggle("p-1")
        runCurrent()

        val state = viewModel.state.value
        assertFalse(state.saving)
        assertFalse(state.subscribed)
        assertEquals("Could not update your restock alert.", state.error)
    }

    @Test
    fun `a failed load is visible rather than silently unsubscribed`() = runTest {
        repository.loadFailure = "Could not check your restock alert."

        viewModel.load("p-1")
        runCurrent()

        val state = viewModel.state.value
        assertFalse(state.loading)
        assertFalse(state.subscribed)
        assertEquals("Could not check your restock alert.", state.error)
    }

    @Test
    fun `a stale answer for the previous pack is ignored`() = runTest {
        repository.subscribed = true
        viewModel.load("p-1")
        // The customer switches pack before the first answer lands.
        viewModel.load("p-2")
        runCurrent()

        val state = viewModel.state.value
        assertEquals("p-2", state.productId)
        assertTrue(state.subscribed)
    }
}
