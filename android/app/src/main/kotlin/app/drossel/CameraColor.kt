package app.drossel

import androidx.annotation.StringRes

/**
 * New cameras get them in this order. Don't rename them, because they're saved by name. Red and
 * green are left out, because they stand for problems and "Connected".
 */
enum class CameraColor(@StringRes val label: Int) {
    GREY(R.string.color_grey),
    BLUE(R.string.color_blue),
    ORANGE(R.string.color_orange),
    PURPLE(R.string.color_purple),
    TEAL(R.string.color_teal),
    YELLOW(R.string.color_yellow);

    companion object {
        /** The first color that the fewest [cameras] have. */
        fun next(cameras: List<SavedCamera>): CameraColor = entries.minBy { color ->
            cameras.count { camera -> camera.color == color }
        }
    }
}
