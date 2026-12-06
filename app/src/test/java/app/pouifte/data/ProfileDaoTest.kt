package app.pouifte.data

import androidx.test.core.app.ApplicationProvider
import org.robolectric.RobolectricTestRunner
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileDaoTest {

    private lateinit var db: PouifteDatabase

    @Before
    fun setUp() {
        db = PouifteDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun profile(name: String, createdAtMs: Long = 1_000L) = ProfileEntity(
        name = name,
        riderMassKg = 75.0,
        riderHeightM = 1.80,
        createdAtMs = createdAtMs,
    )

    @Test
    fun insertThenObserveAllEmitsProfile() = runTest {
        val id = db.profileDao().insert(profile("Alice"))
        val profiles = db.profileDao().observeAll().first()
        assertEquals(1, profiles.size)
        assertEquals(id, profiles[0].id)
        assertEquals("Alice", profiles[0].name)
    }

    @Test
    fun observeAllIsOrderedByName() = runTest {
        db.profileDao().insert(profile("Zoe"))
        db.profileDao().insert(profile("Alice"))
        db.profileDao().insert(profile("Marc"))
        val names = db.profileDao().observeAll().first().map { it.name }
        assertEquals(listOf("Alice", "Marc", "Zoe"), names)
    }

    @Test
    fun updateChangesFieldsAndGetByIdReturnsThem() = runTest {
        val id = db.profileDao().insert(profile("Alice"))
        val stored = db.profileDao().getById(id)
        assertNotNull(stored)
        val updated = stored!!.copy(
            name = "Alice B",
            riderMassKg = 80.5,
            riderHeightM = 1.85,
            bikeMassKg = 12.0,
            difficultyPercent = 80,
            powerCorrection = 1.05,
        )
        db.profileDao().update(updated)
        val reread = db.profileDao().getById(id)!!
        assertEquals("Alice B", reread.name)
        assertEquals(80.5, reread.riderMassKg, 0.0)
        assertEquals(1.85, reread.riderHeightM, 0.0)
        assertEquals(12.0, reread.bikeMassKg, 0.0)
        assertEquals(80, reread.difficultyPercent)
        assertEquals(1.05, reread.powerCorrection, 0.0)
    }

    @Test
    fun getByIdReturnsNullForUnknownId() = runTest {
        assertNull(db.profileDao().getById(42L))
    }

    @Test
    fun deleteRemovesProfile() = runTest {
        val id = db.profileDao().insert(profile("Alice"))
        db.profileDao().delete(db.profileDao().getById(id)!!)
        assertNull(db.profileDao().getById(id))
    }
}
