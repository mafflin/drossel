package drossel.camera

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Supported cameras have it on their own Wi-Fi. Some older ones, like the WX350, have 10.0.0.1. */
private const val CAMERA_HOST = "192.168.122.1"

/** For photos on every camera, and for the a6400's remote control. */
internal const val USUAL_PORT = 64321
internal const val A5100_REMOTE_PORT = 61000

/** Where cameras describe themselves. Not every model has every description. */
internal object DescriptionPath {
    const val DEVICE = "/dd.xml"
    const val PUSH = "/DmsDescPush.xml"
    const val IMAGING = "/DigitalImagingDesc.xml"
    const val A5100_REMOTE = "/scalarwebapi_dd.xml"
}

internal fun cameraAddress(port: Int, path: String = "/"): HttpUrl =
    "http://$CAMERA_HOST:$port$path".toHttpUrl()
