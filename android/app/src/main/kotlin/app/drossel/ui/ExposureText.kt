package app.drossel.ui

import drossel.camera.ExposureCompensation
import kotlin.math.abs

private const val NO_COMPENSATION = "0"
private const val BRIGHTER = "+"
private const val DARKER = "−"

private const val HALF = "½"
private const val ONE_THIRD = "⅓"
private const val TWO_THIRDS = "⅔"

/** For example −1⅓, like on the camera. */
fun ExposureCompensation.text(): String {
    if (step == 0) return NO_COMPENSATION
    val whole = abs(step) / stepsPerStop
    val rest = abs(step) % stepsPerStop
    val part =
        when {
            rest == 0 -> ""
            stepsPerStop == ExposureCompensation.HALVES_PER_STOP -> HALF
            rest == 1 -> ONE_THIRD
            else -> TWO_THIRDS
        }
    val sign = if (step > 0) BRIGHTER else DARKER
    val number = if (whole > 0) "$whole" else ""
    return sign + number + part
}
