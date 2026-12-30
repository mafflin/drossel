package drossel.camera

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element

private const val PAGE_SIZE = 50

private const val CONTENT_CONTROL = "/upnp/control/ContentDirectory"
private const val CONTENT_SERVICE = "urn:schemas-upnp-org:service:ContentDirectory:1"
private const val PUSH_CONTROL = "/upnp/control/XPushList"
private const val PUSH_SERVICE = "urn:schemas-sony-com:service:XPushList:1"

private const val LIST_FOLDER = "Browse"
private const val ALL_DETAILS = "<BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter>"
private const val ONE_PAGE =
    "<RequestedCount>$PAGE_SIZE</RequestedCount><SortCriteria></SortCriteria>"

private const val ACTION_HEADER = "SOAPACTION"
private const val ENVELOPE_START =
    """<?xml version="1.0" encoding="utf-8"?>""" +
        """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" """ +
        """s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>"""
private const val ENVELOPE_END = "</s:Body></s:Envelope>"

private val XML = "text/xml; charset=utf-8".toMediaType()

/** Sends the requests of [SonyCamera], except for downloads. */
internal class PhotoCalls(private val client: OkHttpClient, private val address: HttpUrl) {
    /** Null if the camera has nothing readable at [path]. */
    suspend fun fetchDescription(path: String): Element? {
        val request = Request.Builder().url(resolve(path)).build()
        return try {
            parseXml(fetch(request, path), path)
        } catch (_: CameraException.Refused) {
            null // Not every model has every description.
        } catch (_: CameraException.BadReply) {
            null
        }
    }

    suspend fun fetchPage(folder: String, start: Int): String {
        val arguments =
            "<ObjectID>${escape(folder)}</ObjectID>" +
                ALL_DETAILS +
                "<StartingIndex>$start</StartingIndex>" +
                ONE_PAGE
        val request =
            soap(
                path = CONTENT_CONTROL,
                service = CONTENT_SERVICE,
                action = LIST_FOLDER,
                arguments = arguments,
            )
        return fetch(request, FOLDER_LISTING)
    }

    /** Returns false if the camera refuses. */
    suspend fun push(action: String, arguments: String = ""): Boolean {
        val request =
            soap(
                path = PUSH_CONTROL,
                service = PUSH_SERVICE,
                action = action,
                arguments = arguments,
            )
        try {
            fetch(request, action)
            return true
        } catch (_: CameraException.Refused) {
            return false
        }
    }

    private fun resolve(path: String): HttpUrl =
        checkNotNull(address.resolve(path)) { "Not a path: $path" }

    private fun soap(path: String, service: String, action: String, arguments: String): Request {
        val body =
            ENVELOPE_START +
                """<u:$action xmlns:u="$service">$arguments</u:$action>""" +
                ENVELOPE_END
        return Request.Builder()
            .url(resolve(path))
            .header(ACTION_HEADER, "\"$service#$action\"")
            .post(body.toRequestBody(XML))
            .build()
    }

    private suspend fun fetch(request: Request, what: String): String {
        try {
            return client.fetch(request) { response ->
                response.requireOk(what)
                response.body.string()
            }
        } catch (e: IOException) {
            throw CameraException.Unreachable(e)
        }
    }

    private fun escape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
