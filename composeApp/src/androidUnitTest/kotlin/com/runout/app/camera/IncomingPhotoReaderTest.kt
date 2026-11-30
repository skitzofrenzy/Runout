package com.runout.app.camera

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.runout.app.navigation.readIncomingPhoto
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The reader of shared photos: nothing but a content address is read, and a provider that hangs cannot hang the caller. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IncomingPhotoReaderTest {
    private val context get() = Robolectric.buildActivity(android.app.Activity::class.java).get()

    @Test
    fun anAddressThatIsNotAContentAddressIsNotRead() = runBlocking {
        val reader = androidIncomingPhotoReader(context)
        for (handle in listOf("file:///data/photo.jpg", "https://example.com/photo.jpg", "photo.jpg")) {
            assertTrue(reader.read(handle).isFailure, handle)
        }
    }

    @Test
    fun aProviderThatNeverAnswersIsGivenUpOnAndTheCallerGoesOn() {
        val appContext = ApplicationProvider.getApplicationContext<android.content.Context>()
        val uri = Uri.parse("content://hanging.provider/photo/1")
        val release = CountDownLatch(1)
        val entered = CountDownLatch(1)
        shadowOf(appContext.contentResolver).registerInputStream(
            uri,
            object : InputStream() {
                override fun read(): Int {
                    entered.countDown()
                    release.await(30, TimeUnit.SECONDS)
                    return -1
                }

                override fun read(b: ByteArray, off: Int, len: Int): Int = read()
            },
        )
        val started = System.nanoTime()

        val result = runBlocking { readIncomingPhoto(androidIncomingPhotoReader(appContext), uri.toString(), timeoutMs = 400L) }

        val waitedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        release.countDown()
        assertTrue(entered.await(5, TimeUnit.SECONDS), "the read did reach the provider's stream")
        assertTrue(result.isFailure)
        assertTrue(waitedMs in 400L..10_000L, "the caller was freed by the timeout, not by the provider ($waitedMs ms)")
    }
}
