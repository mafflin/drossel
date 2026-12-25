package app.drossel

import androidx.annotation.StringRes

/**
 * The color of a camera's card, to tell cameras apart quickly. New cameras get them in this order,
 * so neighbors look different. Cameras are saved with these names, so renaming one would lose it.
 * Red and green are left out, because they stand for problems and "Connected".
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
            cameras.count { it.color == color }
        }
    }
}
