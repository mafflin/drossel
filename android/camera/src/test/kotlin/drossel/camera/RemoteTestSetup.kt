package drossel.camera

import drossel.camera.FakeRemote.Model
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl

/** Much longer than the app waits for an answer. */
internal const val HANG_MS = 3_000L

/** A bit longer than the usual timeout in these tests. */
internal const val LONGER_THAN_TIMEOUT_MS = 1_500L

private val LONGEST_TEST = 20.seconds

/** For the tests of [SonyRemote]. Closes each [fake] camera afterwards. */
abstract class RemoteTestSetup {
    private val fakes = mutableListOf<FakeRemote>()

    protected val log = CopyOnWriteArrayList<String>()

    protected fun fake(model: Model): FakeRemote {
        val fake = FakeRemote(model)
        fakes += fake
        return fake
    }

    protected fun remote(
        fake: FakeRemote,
        timeout: Duration = 1.seconds,
        repeatTime: Duration = 100.milliseconds,
    ) =
        SonyRemote(
            descriptions = fake.descriptions,
            timing =
                RemoteTiming(
                    timeout = timeout,
                    shootingTimeout = 5.seconds,
                    patience = 200.milliseconds,
                    retryDelay = 10.milliseconds,
                    repeatTime = repeatTime,
                ),
            log = { line -> log += line },
        )

    protected suspend fun connectedRemote(
        fake: FakeRemote,
        timeout: Duration = 1.seconds,
        repeatTime: Duration = 100.milliseconds,
    ): SonyRemote = remote(fake, timeout, repeatTime).apply { connect() }

    protected fun impatientRemote(descriptions: List<HttpUrl>) =
        SonyRemote(
            descriptions = descriptions,
            timing = RemoteTiming(quickTimeout = 500.milliseconds, retryDelay = 10.milliseconds),
            log = { line -> log += line },
        )

    protected fun run(block: suspend () -> Unit) = runBlocking {
        withTimeout(LONGEST_TEST) { block() }
    }

    @AfterTest fun stop() = fakes.forEach { fake -> fake.close() }
}

internal fun numbered(number: Int) = byteArrayOf(number.toByte())
