package app.drossel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.drossel.R

private val SELECTION_MARK_SIZE = 22.dp
private val RING_WIDTH = 2.dp

/** Visible on any photo, without covering much of it. */
private val TILE_RING_COLOR = Color.White.copy(alpha = 0.7f)
private val TILE_SHADE = Color.Black.copy(alpha = 0.3f)

@Composable
fun TileSelectionMark(isSelected: Boolean, modifier: Modifier = Modifier) {
    if (isSelected) {
        val frameColor = MaterialTheme.colorScheme.primaryContainer
        // Separates the mark from the photo, whose corner it covers.
        val gap = Modifier.drawBehind {
            drawCircle(frameColor, radius = size.minDimension / 2 + RING_WIDTH.toPx())
        }
        SelectedMark(modifier.then(gap))
    } else {
        Box(
            modifier
                .size(SELECTION_MARK_SIZE)
                .background(TILE_SHADE, CircleShape)
                .border(RING_WIDTH, TILE_RING_COLOR, CircleShape)
        )
    }
}

@Composable
fun DaySelectionMark(isSelected: Boolean) {
    if (isSelected) {
        SelectedMark()
    } else {
        val ringColor = MaterialTheme.colorScheme.outline
        Box(Modifier.size(SELECTION_MARK_SIZE).border(RING_WIDTH, ringColor, CircleShape))
    }
}

@Composable
private fun SelectedMark(modifier: Modifier = Modifier) =
    Mark(
        R.drawable.ic_check,
        background = MaterialTheme.colorScheme.secondary,
        tint = MaterialTheme.colorScheme.onSecondary,
        SELECTION_MARK_SIZE,
        modifier,
    )
