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

private const val DOCTYPE = "<!DOCTYPE"
private const val ANY_NAMESPACE = "*"

/** Names for error messages. */
internal const val FOLDER_LISTING = "folder listing"
private const val FOLDER_CONTENTS = "folder contents"

/** The elements of a listing. */
private const val CONTENTS = "Result"
private const val RETURNED_COUNT = "NumberReturned"
private const val TOTAL_COUNT = "TotalMatches"
private const val FOLDER = "container"
private const val ITEM = "item"

/** Both folders and items have these. */
private const val ID = "id"
private const val TITLE = "title"

/** Year, month and day. */
private const val DATE_PARTS = 3
private const val DATE_SEPARATOR = '-'

private val UNSAFE_IN_PATHS = Regex("""[/\\\p{Cntrl}]""")
private const val SAFE_IN_PATHS = "_"

/** The elements of an item. */
private const val KIND = "class"
private const val VIDEO_KIND = "videoItem"
private const val DATE = "date"
private const val FILE = "res"

private val SIZES =
    mapOf(
        "TN" to PhotoFile.Kind.THUMBNAIL,
        "SM" to PhotoFile.Kind.SMALL,
        "LRG" to PhotoFile.Kind.LARGE,
    )
private val SIZE_MARKER = Regex("JPEG_(${SIZES.keys.joinToString("|")})")

/** The place of the size's name in [SIZE_MARKER]. */
private const val SIZE_NAME_GROUP = 1

private const val IMAGE_PREFIX = "image/"
private const val JPEG = "image/jpeg"

/** The attributes of a file. */
private const val PROTOCOL = "protocolInfo"
private const val BYTES = "size"

/** The protocol looks like `http-get:*:image/jpeg:*`. */
private const val PROTOCOL_SEPARATOR = ':'
private const val MIME_TYPE_PART = 2

private val MODEL = Regex("""(ILCE|ILCA|ILME|DSC|NEX|SLT|ZV)-\w+""")

/** Which one has the model differs between cameras. */
private val MODEL_FIELDS = listOf("friendlyName", "X_ModelName", "modelName")

internal fun parseXml(text: String, what: String): Element {
    // Rules out entity attacks. Unlike the parser's own switches, this also works on Android.
    if (text.contains(DOCTYPE, ignoreCase = true)) {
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
    val nodes = getElementsByTagNameNS(ANY_NAMESPACE, localName)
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

internal fun parseBrowsePage(xml: String, cameraHost: String, isPicked: Boolean): BrowsePage {
    val reply = parseXml(xml, FOLDER_LISTING)
    // The listing is a second XML document, escaped inside this element.
    val contents = reply.text(CONTENTS)
    val entries =
        if (contents == null) emptyList() else parseXml(contents, FOLDER_CONTENTS).children()
    val returned = reply.text(RETURNED_COUNT)?.toIntOrNull() ?: entries.size
    return BrowsePage(
        folders = entries.filter { entry -> entry.localName == FOLDER }.mapNotNull(::parseFolder),
        photos =
            entries
                .filter { entry -> entry.localName == ITEM }
                .mapNotNull { item -> parsePhoto(item, cameraHost, isPicked) },
        returned = returned,
        total = reply.text(TOTAL_COUNT)?.toIntOrNull() ?: returned,
    )
}

private fun parseFolder(container: Element): Folder? {
    val id =
        container.getAttribute(ID).ifEmpty {
            return null
        }
    return Folder(id, day = container.text(TITLE)?.let(::parseDay))
}

/** Null if it isn't a day. */
private fun parseDay(title: String): LocalDate? {
    val numbers = title.split(DATE_SEPARATOR).map { part -> part.toIntOrNull() ?: 0 }
    if (numbers.size != DATE_PARTS) return null
    val [year, month, dayOfMonth] = numbers
    return try {
        LocalDate.of(year, month, dayOfMonth)
    } catch (_: DateTimeException) {
        null
    }
}

/** Null for anything else, such as a video. */
private fun parsePhoto(item: Element, cameraHost: String, isPicked: Boolean): Photo? {
    val id =
        item.getAttribute(ID).ifEmpty {
            return null
        }
    // The name becomes part of a file path on the phone.
    val name = item.text(TITLE)?.replace(UNSAFE_IN_PATHS, SAFE_IN_PATHS) ?: return null
    if (item.text(KIND)?.contains(VIDEO_KIND) == true) return null

    val isRaw = isRawName(name)
    val files =
        item.all(FILE).mapNotNull { resource -> parseFile(resource, name, isRaw, cameraHost) }
    if (files.isEmpty()) return null
    val [originals, previews] = files.partition { file -> file.kind == PhotoFile.Kind.ORIGINAL }
    return Photo(
        id = id,
        name = name,
        takenAt = item.text(DATE)?.let(::parseDate),
        isPicked = isPicked,
        original = originals.maxByOrNull { file -> file.size ?: 0 },
        previews = previews.sortedBy(PhotoFile::kind),
    )
}

private fun parseFile(
    resource: Element,
    name: String,
    isRaw: Boolean,
    cameraHost: String,
): PhotoFile? {
    // Never follow a link to anywhere but the camera.
    val url =
        resource.textContent.trim().toHttpUrlOrNull()?.takeIf { link -> link.host == cameraHost }
            ?: return null
    val protocol = resource.getAttribute(PROTOCOL)
    val mimeType = protocol.split(PROTOCOL_SEPARATOR).getOrNull(MIME_TYPE_PART).orEmpty()
    if (!mimeType.startsWith(IMAGE_PREFIX)) return null

    val size = resource.getAttribute(BYTES).toLongOrNull()?.takeIf { bytes -> bytes > 0 }
    val marker = SIZE_MARKER.find(protocol)
    val markedKind = marker?.let { SIZES[marker.groupValues[SIZE_NAME_GROUP]] }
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
        parseDateWithOffset(text)
    }

private fun parseDateWithOffset(text: String): LocalDateTime? =
    try {
        OffsetDateTime.parse(text).toLocalDateTime()
    } catch (_: DateTimeParseException) {
        null
    }

internal fun findModel(description: Element): String? = MODEL_FIELDS.firstNotNullOfOrNull { field ->
    description.text(field)?.takeIf(MODEL::matches)
}
