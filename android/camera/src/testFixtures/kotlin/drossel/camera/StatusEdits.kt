package drossel.camera

/** May contain quotes, as in `"2\""`. */
private const val TEXT = """"(?:[^"\\]|\\.)*""""

/** A text or a number. */
internal const val STATUS_VALUE = """$TEXT|-?\d+"""

private const val STATUS_START = "\"result\":["

private val ALL_CHOICES = Regex("""("\w+Candidates":\s*)\[[^]]*]""")

/** This status with another [text] in a [StatusField]. */
fun String.with(field: String, text: String): String = withValue(field, "\"$text\"")

fun String.with(field: String, number: Int): String = withValue(field, "$number")

/** The [value] is written as in the camera's reply, with quotes around a text. */
internal fun String.withValue(field: String, value: String): String =
    replace(Regex("""("$field":\s*)($STATUS_VALUE)""")) { match -> match.groupValues[1] + value }

/** This status without a [StatusEntry]. */
internal fun String.without(entry: String): String =
    replace(Regex("""\{[^{}]*"type":\s*"$entry"[^{}]*}"""), "null")

internal fun String.withoutChoices(): String =
    replace(ALL_CHOICES) { match -> match.groupValues[1] + "[]" }

/** This status with the function [replacement] in place of [replaced]. */
internal fun String.withFunction(replaced: String, replacement: String): String =
    replace("\"$replaced\"", "\"$replacement\"")

/** From now on, the camera has this [text] in a [StatusField]. */
fun FakeRemote.show(field: String, text: String) {
    state.status = state.status.with(field, text)
}

fun FakeRemote.show(field: String, number: Int) {
    state.status = state.status.with(field, number)
}

fun FakeRemote.shows(field: String, text: String): Boolean = "\"$field\":\"$text\"" in state.status

fun FakeRemote.shows(field: String, number: Int): Boolean =
    Regex(""""$field":\s*$number\b""") in state.status

/** Offers only these [choices] for a [StatusEntry]. */
fun FakeRemote.offer(entry: String, choices: List<String>) {
    val texts = choices.joinToString(",") { choice -> "\"$choice\"" }
    state.status =
        state.status.replace(Regex("""("${entry}Candidates":\s*)\[[^]]*]""")) { match ->
            "${match.groupValues[1]}[$texts]"
        }
}

/** Adds the photos of a burst to the status. Not recorded, but as Sony describes it. */
fun FakeRemote.showBurst(previews: List<String>) {
    val photos = previews.joinToString(",") { address -> """{"postviewUrl":"$address"}""" }
    val entry = """{"type":"contShooting","contShootingUrl":[$photos]}"""
    state.status = state.status.replace(STATUS_START, "$STATUS_START$entry,")
}

/** Like a camera whose dial or menu is set to continuous shooting. */
fun FakeRemote.offerOnlyBursts() {
    state.status = state.status.withFunction(SonyFunction.TAKE_PHOTO, SonyFunction.START_CONTINUOUS)
}
