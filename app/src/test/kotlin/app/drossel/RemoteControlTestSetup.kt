package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.RemoteTiming
import drossel.camera.SonyRemote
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
    protected val camera = SavedCamera("DIRECT-xxE0:ILCE-6400", "12345678")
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
            while (fake.calls.count { call -> call == method } < times) delay(5.milliseconds)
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

    protected val declined = FakeRemote.error(1, "Not Available Now")

    protected val step
        get() = now.status?.exposureCompensation?.step

    /** Waits until the camera has taken it over, and the app has noticed. */
    protected suspend fun untilTakenOver(step: Int) {
        withTimeout(TIMEOUT) {
            val value = Regex("\"currentExposureCompensation\":\\s*$step\\b")
            while (value !in fake.status) delay(5.milliseconds)
        }
        delay(150.milliseconds)
        assertEquals(step, this.step)
        assertNull(now.result)
    }

    protected fun isoIs(value: String) {
        fake.status =
            fake.status.replace(
                Regex("\"currentIsoSpeedRate\":\"\\w+\""),
                "\"currentIsoSpeedRate\":\"$value\"",
            )
    }

    protected val sentIsos
        get() =
            fake.requests
                .filter { request -> "setIsoSpeedRate" in request }
                .map { request -> request.substringAfter("[\"").substringBefore("\"") }

    protected fun sent(method: String) =
        fake.requests
            .filter { request -> "\"$method\"" in request }
            .map { request -> request.substringAfter("\"params\":[").substringBefore("]") }
}
