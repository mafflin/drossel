package drossel.camera

import org.w3c.dom.Element

private val MODEL = Regex("""(ILCE|ILCA|ILME|DSC|NEX|SLT|ZV)-\w+""")

/** Which one has the model differs between cameras. */
private val MODEL_FIELDS = listOf("friendlyName", "X_ModelName", "modelName")

public data class CameraIdentity(
    /** For example `ILCE-5100`. Null if the camera doesn't say. */
    val model: String?
)

internal fun findModel(description: Element): String? = MODEL_FIELDS.firstNotNullOfOrNull { field ->
    description.text(field)?.takeIf(MODEL::matches)
}
