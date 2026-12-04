package com.example.template

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.template.core.outbox.data.RoomOutboxStore
import com.example.template.core.testutils.coroutines.MainDispatcherRule
import com.example.template.database.AppDatabase
import io.github.jamal_wia.kmptoolkit.uploader.testing.UploaderStoreContract
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * The Room outbox store against kmptoolkit-uploader's own contract suite — dedup per type, FIFO order,
 * leases, parking, tag wipes — on the real `outbox` table of [AppDatabase]. A migration or DAO change that
 * breaks the queue's semantics fails here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class)
class RoomOutboxStoreContractTest {
    @get:Rule(order = -1000)
    val mainLeakGuard: MainDispatcherRule = MainDispatcherRule()


    private val databases: MutableList<AppDatabase> = mutableListOf()

    private fun freshStore(): RoomOutboxStore {
        val database: AppDatabase = Room.inMemoryDatabaseBuilder<AppDatabase>(ApplicationProvider.getApplicationContext())
            .allowMainThreadQueries()
            .build()
        databases += database
        return RoomOutboxStore(database.outboxDao())
    }

    @After
    fun tearDown() {
        databases.forEach { it.close() }
    }

    @Test
    fun `the Room store satisfies the uploader store contract`() = runTest {
        val checked: Int = UploaderStoreContract(::freshStore).verifyAll()

        assertTrue(checked > 0)
    }
}
