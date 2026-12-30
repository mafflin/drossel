package drossel.camera

import java.io.IOException
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXException

private const val DOCTYPE = "<!DOCTYPE"
private const val ANY_NAMESPACE = "*"

/** [what] is for error messages. */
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

internal fun Element.text(localName: String): String? =
    all(localName).firstOrNull()?.textContent?.trim()?.ifEmpty { null }

internal fun Element.all(localName: String): List<Element> {
    val nodes = getElementsByTagNameNS(ANY_NAMESPACE, localName)
    return List(nodes.length) { index -> nodes.item(index) as Element }
}

internal fun Element.children(): List<Element> =
    List(childNodes.length) { index -> childNodes.item(index) }.filterIsInstance<Element>()
