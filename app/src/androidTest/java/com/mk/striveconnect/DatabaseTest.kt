package com.mk.striveconnect

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mk.striveconnect.core.database.AppDatabase
import com.mk.striveconnect.core.database.Observation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    @Test fun insertQueryDelete() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val dao = db.dao()
        dao.insertObservation(Observation(timestamp = 10, serviceUuid = null, characteristicUuid = null,
            operation = "X", payloadHex = "01", payloadLength = 1, gattStatus = 0, verified = true))
        assertEquals(1, dao.since(0).size)
        dao.clearObservations()
        assertEquals(0, dao.since(0).size)
        db.close()
    }
}
