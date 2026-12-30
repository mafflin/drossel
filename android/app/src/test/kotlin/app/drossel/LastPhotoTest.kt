package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.SonyFunction
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private val OLD_PREVIEW = byteArrayOf(1)
private val NEW_PREVIEW = byteArrayOf(2)

class LastPhotoTest : RemoteControlTestSetup() {
    @Test
    fun `the shutter is free while the last photo loads`() = live {
        val canLoad = CountDownLatch(1)
        fake.pictures.preview = { NEW_PREVIEW.also { canLoad.awaitShortly() } }

        control.takePhoto()

        val loading = until { state -> state.lastPhoto != null && state.canShoot }
        assertIs<LastPhoto.Loading>(loading.lastPhoto)
        canLoad.countDown()
        untilLoaded(NEW_PREVIEW)
    }

    @Test
    fun `keeps the photo before while a new one loads`() = live {
        takeAndLoad(OLD_PREVIEW)
        val canLoad = CountDownLatch(1)
        fake.pictures.preview = { NEW_PREVIEW.also { canLoad.awaitShortly() } }

        control.takePhoto()

        val loading = until { state -> state.lastPhoto is LastPhoto.Loading }
        assertContentEquals(OLD_PREVIEW, loading.lastPhoto?.preview)
        canLoad.countDown()
        untilLoaded(NEW_PREVIEW)
    }

    @Test
    fun `a new photo replaces one that's still loading`() = live {
        val canLoadFirst = CountDownLatch(1)
        delayFirstPreview(canLoadFirst)
        control.takePhoto()
        until { state -> state.lastPhoto is LastPhoto.Loading && state.canShoot }

        control.takePhoto()

        untilLoaded(NEW_PREVIEW)
        canLoadFirst.countDown()
        untilMoreStatuses()
        assertContentEquals(NEW_PREVIEW, now.lastPhoto?.preview)
    }

    @Test
    fun `shows nothing if the last photo doesn't load`() = live {
        takeAndLoad(OLD_PREVIEW)
        fake.pictures.preview = { null }

        control.takePhoto()

        until { state -> state.lastPhoto == null }
        assertNull(now.problem)
    }

    @Test
    fun `shows nothing if the camera has no preview`() = live {
        takeAndLoad(OLD_PREVIEW)
        fake.answers[SonyFunction.TAKE_PHOTO] = { FakeRemote.NO_PHOTO }

        control.takePhoto()

        until { state -> state.lastPhoto == null }
    }

    @Test
    fun `keeps the last photo if the camera declines a new one`() = live {
        takeAndLoad(OLD_PREVIEW)
        fake.answers[SonyFunction.TAKE_PHOTO] = { FakeRemote.DECLINED }

        control.takePhoto()

        until { state -> state.result == Outcome.DECLINED }
        assertContentEquals(OLD_PREVIEW, now.lastPhoto?.preview)
    }

    @Test
    fun `shows nothing if the camera may have taken a newer photo`() = live {
        takeAndLoad(OLD_PREVIEW)
        fake.loses = { method, _ -> method == SonyFunction.TAKE_PHOTO }

        control.takePhoto()

        until { state -> state.result == Outcome.UNSURE }
        assertNull(now.lastPhoto)
    }

    @Test
    fun `a burst replaces the last photo`() = live {
        takeAndLoad(OLD_PREVIEW)

        takeBurst()

        assertIs<LastPhoto.Burst>(now.lastPhoto)
    }

    @Test
    fun `a new photo replaces a burst`() = live {
        takeBurst()
        control.set(SettingChange.Burst(isBurst = false))
        until { state -> state.status?.isBurst == false && state.canShoot }

        takeAndLoad(NEW_PREVIEW)

        assertContentEquals(NEW_PREVIEW, now.lastPhoto?.preview)
    }

    @Test
    fun `explains for a moment why a burst has no preview`() = live {
        takeBurst()

        control.explainMissingPreview()

        assertEquals(Outcome.NO_BURST_PREVIEW, now.result)
        until { state -> state.result == null }
    }

    @Test
    fun `a lost connection clears the last photo`() = live {
        takeAndLoad(OLD_PREVIEW)

        wifi.lose()

        until { state -> state.problem != null }
        assertNull(now.lastPhoto)
    }

    private fun delayFirstPreview(canLoad: CountDownLatch) {
        val requests = AtomicInteger()
        fake.pictures.preview = {
            val isFirst = requests.incrementAndGet() == 1
            if (isFirst) canLoad.awaitShortly()
            if (isFirst) OLD_PREVIEW else NEW_PREVIEW
        }
    }

    private suspend fun takeAndLoad(preview: ByteArray) {
        fake.pictures.preview = { preview }
        control.takePhoto()
        untilLoaded(preview)
        until { state -> state.canShoot }
    }

    /** Returns once the burst is saved. */
    private suspend fun takeBurst() {
        control.set(SettingChange.Burst(isBurst = true))
        until { state -> state.status?.isBurst == true }
        control.startBurst()
        untilCalled(SonyFunction.START_CONTINUOUS)
        control.stopBurst()
        until { state -> state.result == Outcome.BURST_TAKEN }
    }

    private suspend fun untilLoaded(preview: ByteArray) {
        val loaded = until { state -> state.lastPhoto is LastPhoto.Loaded }
        assertContentEquals(preview, loaded.lastPhoto?.preview)
    }
}
