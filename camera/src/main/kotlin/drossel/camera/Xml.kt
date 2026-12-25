package drossel.camera

import java.io.IOException
import java.io.StringReader
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import javax.xml.parsers.DocumentBuilderFactory
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import org.xml.sax.SAXException

internal fun parseXml(text: String, what: String): Element {
    // The camera never sends a DOCTYPE. Refusing it rules out entity tricks, and unlike the
    // parser's own switches this also works on Android.
    if (text.contains("<!DOCTYPE", ignoreCase = true))
        throw CameraException.BadReply("$what has a DOCTYPE")
    try {
        val builder =
            DocumentBuilderFactory.newInstance()
                .apply { isNamespaceAware = true }
                .newDocumentBuilder()
        builder.setErrorHandler(null)
        return builder.parse(InputSource(StringReader(text.trim()))).documentElement
    } catch (e: SAXException) {
        throw CameraException.BadReply(what, e)
    } catch (e: IOException) {
        throw CameraException.BadReply(what, e)
    }
}

internal fun Element.all(localName: String): List<Element> {
    val nodes = getElementsByTagNameNS("*", localName)
    return List(nodes.length) { nodes.item(it) as Element }
}

internal fun Element.text(localName: String): String? =
    all(localName).firstOrNull()?.textContent?.trim()?.ifEmpty { null }

private fun Element.children(): List<Element> =
    List(childNodes.length) { childNodes.item(it) }
        .filter { it.nodeType == Node.ELEMENT_NODE }
        .map { it as Element }

/** A folder on the card. Both our cameras have one for each day, named like `2025-1-4`. */
internal class Folder(val id: String, val day: LocalDate?)

/** One page of a folder listing. */
internal class BrowsePage(
    val folders: List<Folder>,
    val photos: List<Photo>,
    val returned: Int,
    val total: Int,
)

internal fun parseBrowsePage(xml: String, cameraHost: String, picked: Boolean): BrowsePage {
    val reply = parseXml(xml, "folder listing")
    // The listing is a second XML document, escaped inside <Result>.
    val entries = reply.text("Result")?.let { parseXml(it, "folder contents").children() }.orEmpty()
    val returned = reply.text("NumberReturned")?.toIntOrNull() ?: entries.size
    return BrowsePage(
        folders = entries.filter { it.localName == "container" }.mapNotNull(::parseFolder),
        photos =
            entries
                .filter { it.localName == "item" }
                .mapNotNull { parsePhoto(it, cameraHost, picked) },
        returned = returned,
        total = reply.text("TotalMatches")?.toIntOrNull() ?: returned,
    )
}

private fun parseFolder(container: Element): Folder? {
    val id =
        container.getAttribute("id").ifEmpty {
            return null
        }
    val numbers = container.text("title")?.split('-')?.map { it.toIntOrNull() ?: 0 }.orEmpty()
    val day =
        try {
            if (numbers.size == 3) LocalDate.of(numbers[0], numbers[1], numbers[2]) else null
        } catch (_: DateTimeException) {
            null
        }
    return Folder(id, day)
}

/** Returns null for anything that isn't a photo, such as a video. */
private fun parsePhoto(item: Element, cameraHost: String, picked: Boolean): Photo? {
    val id =
        item.getAttribute("id").ifEmpty {
            return null
        }
    // The name ends up in a file path on the phone, so keep path separators out of it.
    val name = item.text("title")?.replace(Regex("""[/\\\p{Cntrl}]"""), "_") ?: return null
    if (item.text("class")?.contains("videoItem") == true) return null

    val isRaw = isRawName(name)
    val files = item.all("res").mapNotNull { parseFile(it, name, isRaw, cameraHost) }
    if (files.isEmpty()) return null
    val [originals, previews] = files.partition { it.kind == PhotoFile.Kind.ORIGINAL }
    return Photo(
        id = id,
        name = name,
        takenAt = item.text("date")?.let(::parseDate),
        picked = picked,
        original = originals.maxByOrNull { it.size ?: 0 },
        previews = previews.sortedBy { it.kind },
    )
}

/** How the camera marks the smaller versions of a photo. */
private val SIZES =
    mapOf(
        "TN" to PhotoFile.Kind.THUMBNAIL,
        "SM" to PhotoFile.Kind.SMALL,
        "LRG" to PhotoFile.Kind.LARGE,
    )
private val SIZE_MARKER = Regex("JPEG_(${SIZES.keys.joinToString("|")})")

private fun parseFile(res: Element, name: String, isRaw: Boolean, cameraHost: String): PhotoFile? {
    // Never follow a link to anywhere but the camera.
    val url =
        res.textContent.trim().toHttpUrlOrNull()?.takeIf { it.host == cameraHost } ?: return null
    val protocolInfo = res.getAttribute("protocolInfo")
    val mimeType = protocolInfo.split(':').getOrNull(2).orEmpty()
    if (!mimeType.startsWith("image/")) return null

    val size = res.getAttribute("size").toLongOrNull()?.takeIf { it > 0 }
    val markedKind = SIZE_MARKER.find(protocolInfo)?.let { SIZES[it.groupValues[1]] }
    val kind =
        when {
            markedKind != null -> markedKind
            // A JPEG offered for a RAW photo can't be the original, whatever it's marked as.
            isRaw && mimeType == "image/jpeg" -> PhotoFile.Kind.LARGE
            else -> PhotoFile.Kind.ORIGINAL
        }
    return PhotoFile(url, name, kind, size)
}

private fun parseDate(text: String): LocalDateTime? =
    try {
        LocalDateTime.parse(text)
    } catch (_: DateTimeParseException) {
        try {
            OffsetDateTime.parse(text).toLocalDateTime()
        } catch (_: DateTimeParseException) {
            null
        }
    }

private val MODEL = Regex("""(ILCE|ILCA|ILME|DSC|NEX|SLT|ZV)-\w+""")

/** Which file and field hold the model name differs between cameras, so look in all of them. */
internal fun findModel(description: Element): String? =
    listOf("friendlyName", "X_ModelName", "modelName").firstNotNullOfOrNull { field ->
        description.text(field)?.takeIf(MODEL::matches)
    }
