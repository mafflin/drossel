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
import org.xml.sax.InputSource
import org.xml.sax.SAXException

internal fun parseXml(text: String, what: String): Element {
    // Rules out entity attacks. Unlike the parser's own switches, this also works on Android.
    if (text.contains("<!DOCTYPE", ignoreCase = true)) {
        throw CameraException.BadReply("$what has a DOCTYPE")
    }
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
    return List(nodes.length) { index -> nodes.item(index) as Element }
}

internal fun Element.text(localName: String): String? =
    all(localName).firstOrNull()?.textContent?.trim()?.ifEmpty { null }

private fun Element.children(): List<Element> =
    List(childNodes.length) { index -> childNodes.item(index) }.filterIsInstance<Element>()

/** The a5100 and a6400 have one for each day, named like `2025-1-4`. */
internal class Folder(val id: String, val day: LocalDate?)

internal class BrowsePage(
    val folders: List<Folder>,
    val photos: List<Photo>,
    val returned: Int,
    val total: Int,
)

internal fun parseBrowsePage(xml: String, cameraHost: String, picked: Boolean): BrowsePage {
    val reply = parseXml(xml, "folder listing")
    // The listing is a second XML document, escaped inside <Result>.
    val contents = reply.text("Result")
    val entries =
        if (contents == null) emptyList() else parseXml(contents, "folder contents").children()
    val returned = reply.text("NumberReturned")?.toIntOrNull() ?: entries.size
    return BrowsePage(
        folders =
            entries.filter { entry -> entry.localName == "container" }.mapNotNull(::parseFolder),
        photos =
            entries
                .filter { entry -> entry.localName == "item" }
                .mapNotNull { item -> parsePhoto(item, cameraHost, picked) },
        returned = returned,
        total = reply.text("TotalMatches")?.toIntOrNull() ?: returned,
    )
}

/** Year, month and day. */
private const val DATE_PARTS = 3

private fun parseFolder(container: Element): Folder? {
    val id =
        container.getAttribute("id").ifEmpty {
            return null
        }
    val numbers =
        container.text("title")?.split('-')?.map { part -> part.toIntOrNull() ?: 0 }.orEmpty()
    val day =
        try {
            if (numbers.size == DATE_PARTS) {
                val [year, month, dayOfMonth] = numbers
                LocalDate.of(year, month, dayOfMonth)
            } else {
                null
            }
        } catch (_: DateTimeException) {
            null
        }
    return Folder(id, day)
}

private val UNSAFE_IN_PATHS = Regex("""[/\\\p{Cntrl}]""")

/** Null for anything else, such as a video. */
private fun parsePhoto(item: Element, cameraHost: String, picked: Boolean): Photo? {
    val id =
        item.getAttribute("id").ifEmpty {
            return null
        }
    // The name becomes part of a file path on the phone.
    val name = item.text("title")?.replace(UNSAFE_IN_PATHS, "_") ?: return null
    if (item.text("class")?.contains("videoItem") == true) return null

    val isRaw = isRawName(name)
    val files = item.all("res").mapNotNull { res -> parseFile(res, name, isRaw, cameraHost) }
    if (files.isEmpty()) return null
    val [originals, previews] = files.partition { file -> file.kind == PhotoFile.Kind.ORIGINAL }
    return Photo(
        id = id,
        name = name,
        takenAt = item.text("date")?.let(::parseDate),
        picked = picked,
        original = originals.maxByOrNull { file -> file.size ?: 0 },
        previews = previews.sortedBy(PhotoFile::kind),
    )
}

private val SIZES =
    mapOf(
        "TN" to PhotoFile.Kind.THUMBNAIL,
        "SM" to PhotoFile.Kind.SMALL,
        "LRG" to PhotoFile.Kind.LARGE,
    )
private val SIZE_MARKER = Regex("JPEG_(${SIZES.keys.joinToString("|")})")

private const val IMAGE_PREFIX = "image/"
private const val JPEG = "image/jpeg"

/** Its place in `protocolInfo`, such as `http-get:*:image/jpeg:*`. */
private const val MIME_TYPE_PART = 2

private fun parseFile(res: Element, name: String, isRaw: Boolean, cameraHost: String): PhotoFile? {
    // Never follow a link to anywhere but the camera.
    val url =
        res.textContent.trim().toHttpUrlOrNull()?.takeIf { link -> link.host == cameraHost }
            ?: return null
    val protocolInfo = res.getAttribute("protocolInfo")
    val mimeType = protocolInfo.split(':').getOrNull(MIME_TYPE_PART).orEmpty()
    if (!mimeType.startsWith(IMAGE_PREFIX)) return null

    val size = res.getAttribute("size").toLongOrNull()?.takeIf { bytes -> bytes > 0 }
    val marker = SIZE_MARKER.find(protocolInfo)
    val markedKind = marker?.let { SIZES[marker.groupValues[1]] }
    val kind =
        when {
            markedKind != null -> markedKind
            // A RAW photo's JPEG is never the original.
            isRaw && mimeType == JPEG -> PhotoFile.Kind.LARGE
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

/** The field with the model name differs between cameras. */
internal fun findModel(description: Element): String? =
    listOf("friendlyName", "X_ModelName", "modelName").firstNotNullOfOrNull { field ->
        description.text(field)?.takeIf(MODEL::matches)
    }
