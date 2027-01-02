package com.example.dogtracker.data

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import kotlin.math.max

@RunWith(AndroidJUnit4::class)
class PhotoStoreTest {
    private val store = PhotoStore(InstrumentationRegistry.getInstrumentation().targetContext)

    private fun jpeg(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(52, 81, 209)) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    @Test
    fun aPhotoIsDecodedOncePerSizeAndForgottenWhenDeleted() = runBlocking {
        val name = store.saveBytes(jpeg(800, 600))
        try {
            assertNull(store.cached(name, 147))

            val first = store.load(name, 147)
            assertNotNull(first)
            // Downscaled while decoding: the longer side fits the avatar.
            assertTrue(max(first!!.width, first.height) <= 147)
            // Today and the Pet tab show the same avatar: the second one comes from the cache.
            assertSame(first, store.load(name, 147))
            assertSame(first, store.cached(name, 147))
            // Another size is decoded on its own.
            assertEquals(189, max(store.load(name, 189)!!.width, 0))
        } finally {
            store.delete(name)
        }
        assertNull(store.cached(name, 147))
        assertNull(store.load(name, 147))
    }
}
