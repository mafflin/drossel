package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.RemoteTiming
import drossel.camera.SonyFunction
import drossel.camera.SonyRemote
import drossel.camera.StatusField
import drossel.camera.shows
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** How long a test waits before it fails. */
val TIMEOUT = 5.seconds

/** Longer than the app waits for an answer. */
const val HANG_MS = 3_000L

/** Long enough for the regular status to be due before the answer. */
const val SLOW_ANSWER_MS = 200L

/** Enough for something that happens right away. */
val SHORTLY = 50.milliseconds
val SEVERAL_STATUSES = 100.milliseconds

/** Longer than it takes the app to count as hidden. */
val LONGER_THAN_HIDING = 200.milliseconds

/** By then, the app would have sent a setting again. */
val LONGER_THAN_RESENDING = 300.milliseconds

/** After the camera has taken over a setting, until the app knows. */
private val UNTIL_NOTICED = 150.milliseconds
private val POLL_DELAY = 5.milliseconds

private val SHORT_TIMES =
    RemoteTimes(
        connection =
            ConnectionTimes(
                patience = 300.milliseconds,
                retryDelay = 10.milliseconds,
                statusDelay = 20.milliseconds,
                loadingDelay = 50.milliseconds,
                hiddenDelay = 50.milliseconds,
            ),
        settings =
            SettingTimes(
                confirmTime = 300.milliseconds,
                resendTime = 100.milliseconds,
                checkDelay = 10.milliseconds,
            ),
        shooting =
            ShootingTimes(
                focusStatusDelay = 20.milliseconds,
                checkDelay = 10.milliseconds,
                shortestBurst = 400.milliseconds,
                focusStartTime = 200.milliseconds,
            ),
        video =
            VideoTimes(
                checkDelay = 10.milliseconds,
                switchTime = 400.milliseconds,
                startTime = 400.milliseconds,
                resendTime = 200.milliseconds,
                savingTime = 1.seconds,
            ),
        messages =
            MessageTimes(
                successTime = 200.milliseconds,
                problemTime = 200.milliseconds,
                slowTime = 500.milliseconds,
                tipTime = 200.milliseconds,
            ),
    )

abstract class RemoteControlTestSetup {
    protected var fake = FakeRemote(Model.A6400)
    protected val camera = SavedCamera(A6400_SSID, PASSWORD)
    protected val wifi =
        FakeWifi(
            remote = {
                SonyRemote(
                    descriptions = fake.descriptions,
                    timing =
                        RemoteTiming(
                            timeout = 2.seconds,
                            quickTimeout = 1.seconds,
                            patience = 1.seconds,
                            retryDelay = 10.milliseconds,
                            repeatTime = 1.seconds,
                        ),
                )
            }
        )
    protected val log = CopyOnWriteArrayList<String>()

    /** How often the phone's Wi-Fi was sped up and not slowed down again. */
    protected var fast = 0
    protected var hasBluetooth = true
    protected val control =
        RemoteControl(
            SHORT_TIMES,
            speedUp = {
                fast++
                AutoCloseable { fast-- }
            },
            isBluetoothOn = { hasBluetooth },
            log = { line -> log += line },
        )
    protected val now
        get() = control.state.value!!

    protected val step
        get() = now.status?.exposureCompensation?.step

    protected val sentIsos
        get() =
            fake.requests
                .filter { request -> SonyFunction.SET_ISO in request }
                .map { request -> request.substringAfter("[\"").substringBefore("\"") }

    @AfterTest fun stop() = fake.close()

    /** Joins the camera's Wi-Fi and stays connected. */
    protected suspend fun openRemote(onLive: () -> Unit = {}) =
        control.open(camera, wifi.join(camera)!!, onLive)

    protected suspend fun until(condition: (Remote) -> Boolean): Remote =
        withTimeout(TIMEOUT) {
            control.state.first { state -> state != null && condition(state) }!!
        }

    protected suspend fun untilCalled(method: String, times: Int = 1) =
        withTimeout(TIMEOUT) {
            while (fake.calls.count { call -> call == method } < times) delay(POLL_DELAY)
        }

    /** Gives the app time for a wrong request. */
    protected suspend fun untilMoreStatuses() {
        val statusCount = fake.calls.count { call -> call == SonyFunction.GET_STATUS }
        untilCalled(SonyFunction.GET_STATUS, times = statusCount + 2)
    }

    protected fun answerSlowly(method: String) {
        fake.answers[method] = {
            Thread.sleep(SLOW_ANSWER_MS)
            FakeRemote.OK
        }
    }

    /** Runs [block] in the live view, and leaves afterwards. */
    protected fun live(block: suspend () -> Unit) = runBlocking {
        control.setWatched(true)
        val job = launch { openRemote() }
        until { state -> state.isLive }
        block()
        job.cancelAndJoin()
        control.close()
        assertEquals(0, wifi.open)
    }

    /** Waits until the camera has taken it over, and the app has noticed. */
    protected suspend fun untilTakenOver(step: Int) {
        withTimeout(TIMEOUT) {
            while (!fake.shows(StatusField.EXPOSURE_COMPENSATION, step)) delay(POLL_DELAY)
        }
        delay(UNTIL_NOTICED)
        assertEquals(step, this.step)
        assertNull(now.result)
    }

    protected fun sent(method: String) =
        fake.requests
            .filter { request -> "\"$method\"" in request }
            .map { request -> request.substringAfter("\"params\":[").substringBefore("]") }
}
