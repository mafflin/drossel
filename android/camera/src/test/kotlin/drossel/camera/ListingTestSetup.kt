package drossel.camera

import kotlin.test.AfterTest
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.toList

/** For the tests of what [SonyCamera] lists. */
abstract class ListingTestSetup {
    protected val fake = FakeCamera()
    protected val camera = SonyCamera(address = fake.address, timeout = 2.seconds)

    @AfterTest fun stop() = fake.close()

    protected suspend fun everyPhoto(): List<Photo> = camera.allPhotos().toList().flatten()
}
