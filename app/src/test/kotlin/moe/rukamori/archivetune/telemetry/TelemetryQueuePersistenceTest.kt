package moe.rukamori.archivetune.telemetry

import io.mockk.coEvery
import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryQueuePersistenceTest {

    @Test
    fun `accepted event is inserted with allowed metadata`() = runTest {
        val fixture = TelemetryTestFixture()
        val event = testTelemetryEvent(metadata = mapOf("source_category" to "local"))

        assertTrue(fixture.repository.enqueueEvent(event))

        coVerify {
            fixture.queueDao.insert(
                match {
                    it.id == event.id &&
                        it.metadataJson == """{"source_category":"local"}"""
                },
            )
        }
    }

    @Test
    fun `full queue drops oldest event before inserting`() = runTest {
        val oldest = telemetryEntity("oldest")
        val fixture = TelemetryTestFixture()
        coEvery { fixture.queueDao.countPending() } returns 500
        coEvery { fixture.queueDao.getOldestPending() } returns oldest

        fixture.repository.enqueueEvent(testTelemetryEvent())

        coVerify { fixture.queueDao.deleteById("oldest") }
        coVerify { fixture.queueDao.insert(any()) }
    }

    @Test
    fun `successful upload marks submitted event synced`() = runTest {
        val event = telemetryEntity()
        val fixture = TelemetryTestFixture(pendingEvents = listOf(event))

        assertTrue(fixture.repository.uploadPending())

        coVerify {
            fixture.apiClient.submitEvents(match { request ->
                request.installation_id == "test-installation-id" &&
                    request.events.single().id == event.id &&
                    request.events.single().metadata == mapOf("source_category" to "local")
            })
        }
        coVerify { fixture.queueDao.markSynced(listOf(event.id)) }
    }
}
