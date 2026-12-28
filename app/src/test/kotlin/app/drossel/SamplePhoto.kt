package app.drossel

import drossel.camera.Photo
import drossel.camera.PhotoFile
import drossel.camera.SonyCamera
import java.time.LocalDateTime

/** What arrives when a test downloads [SAMPLE_PHOTO]. */
val SAMPLE_BYTES = byteArrayOf(1, 2, 3)

val SAMPLE_FILE =
    PhotoFile(
        SonyCamera.DEFAULT_ADDRESS,
        "DSC1.JPG",
        PhotoFile.Kind.ORIGINAL,
        size = SAMPLE_BYTES.size.toLong(),
    )

val SAMPLE_PHOTO =
    Photo(
        id = "1",
        name = "DSC1.JPG",
        takenAt = LocalDateTime.of(2026, 12, 24, 12, 0),
        isPicked = true,
        original = SAMPLE_FILE,
        previews = emptyList(),
    )
