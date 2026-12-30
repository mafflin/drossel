package app.drossel

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertTrue

/** So that a failed test ends. */
private const val HOLD_SECONDS = 10L

/** Holds up a fake camera's reply until the test counts it down. */
fun CountDownLatch.awaitShortly() = assertTrue(await(HOLD_SECONDS, TimeUnit.SECONDS))
