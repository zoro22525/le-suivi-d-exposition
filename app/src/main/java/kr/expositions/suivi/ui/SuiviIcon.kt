package kr.expositions.suivi.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class IconShape {
    Browse, Heart, HeartFilled, Settings, Search, Close, Back, Refresh,
    ArrowOut, Chevron, Calendar, Place, Bell, Offline, Brand,
}

@Composable
internal fun SuiviIcon(
    shape: IconShape,
    description: String? = null,
    color: Color = LocalContentColor.current,
    size: Dp = 24.dp,
) {
    val accessibility = if (description == null) Modifier else Modifier.semantics {
        contentDescription = description
    }
    Canvas(Modifier.size(size).then(accessibility)) {
        val factor = this.size.minDimension / 24f
        val stroke = Stroke(width = 1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(factor, factor, pivot = Offset.Zero) {
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
                color, Offset(x1, y1), Offset(x2, y2), 1.75f, cap = StrokeCap.Round,
            )
            fun path(fill: Boolean = false, build: Path.() -> Unit) {
                val figure = Path().apply(build)
                if (fill) drawPath(figure, color) else drawPath(figure, color, style = stroke)
            }
            when (shape) {
                IconShape.Browse -> {
                    drawCircle(color, 8.5f, Offset(12f, 12f), style = stroke)
                    path {
                        moveTo(15.5f, 8.5f); lineTo(13.8f, 13.8f); lineTo(8.5f, 15.5f)
                        lineTo(10.2f, 10.2f); close()
                    }
                }
                IconShape.Heart, IconShape.HeartFilled -> path(shape == IconShape.HeartFilled) {
                    moveTo(12f, 20f)
                    cubicTo(10.2f, 18f, 3f, 13.8f, 3f, 8.8f)
                    cubicTo(3f, 4f, 9.2f, 2.8f, 12f, 7.1f)
                    cubicTo(14.8f, 2.8f, 21f, 4f, 21f, 8.8f)
                    cubicTo(21f, 13.8f, 13.8f, 18f, 12f, 20f)
                    close()
                }
                IconShape.Settings -> {
                    line(4f, 6f, 9f, 6f); line(13f, 6f, 20f, 6f)
                    line(4f, 12f, 13f, 12f); line(17f, 12f, 20f, 12f)
                    line(4f, 18f, 7f, 18f); line(11f, 18f, 20f, 18f)
                    drawCircle(color, 2f, Offset(11f, 6f), style = stroke)
                    drawCircle(color, 2f, Offset(15f, 12f), style = stroke)
                    drawCircle(color, 2f, Offset(9f, 18f), style = stroke)
                }
                IconShape.Search -> {
                    drawCircle(color, 5.8f, Offset(10.2f, 10.2f), style = stroke)
                    line(14.5f, 14.5f, 20f, 20f)
                }
                IconShape.Close -> {
                    line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f)
                }
                IconShape.Back -> {
                    line(5f, 12f, 20f, 12f)
                    path { moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f) }
                }
                IconShape.Refresh -> {
                    drawArc(color, 35f, 290f, false, Offset(4f, 4f), Size(16f, 16f), style = stroke)
                    path { moveTo(20f, 4.5f); lineTo(20f, 9f); lineTo(15.5f, 9f) }
                }
                IconShape.ArrowOut -> path {
                    moveTo(6f, 18f); lineTo(18f, 6f); moveTo(9f, 6f); lineTo(18f, 6f); lineTo(18f, 15f)
                }
                IconShape.Chevron -> path { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) }
                IconShape.Calendar -> path {
                    moveTo(4f, 6f); lineTo(20f, 6f); lineTo(20f, 20f); lineTo(4f, 20f); close()
                    moveTo(8f, 4f); lineTo(8f, 8f); moveTo(16f, 4f); lineTo(16f, 8f)
                    moveTo(4f, 11f); lineTo(20f, 11f)
                }
                IconShape.Place -> {
                    path {
                        moveTo(12f, 21f)
                        cubicTo(10.3f, 18.8f, 5f, 13.6f, 5f, 9.6f)
                        cubicTo(5f, 5.7f, 8.1f, 3.5f, 12f, 3.5f)
                        cubicTo(15.9f, 3.5f, 19f, 5.7f, 19f, 9.6f)
                        cubicTo(19f, 13.6f, 13.7f, 18.8f, 12f, 21f)
                    }
                    drawCircle(color, 2.2f, Offset(12f, 9.8f), style = stroke)
                }
                IconShape.Bell -> path {
                    moveTo(4.5f, 17f); lineTo(6.8f, 14f); lineTo(6.8f, 9f)
                    cubicTo(6.8f, 2.5f, 17.2f, 2.5f, 17.2f, 9f)
                    lineTo(17.2f, 14f); lineTo(19.5f, 17f); close()
                    moveTo(10f, 20f); quadraticTo(12f, 22f, 14f, 20f)
                }
                IconShape.Offline -> {
                    drawArc(color, 226f, 88f, false, Offset(1f, 5f), Size(22f, 18f), style = stroke)
                    drawArc(color, 230f, 80f, false, Offset(5f, 10f), Size(14f, 13f), style = stroke)
                    line(4f, 4f, 20f, 20f)
                    drawCircle(color, 1f, Offset(12f, 19f))
                }
                IconShape.Brand -> {
                    path {
                        moveTo(4f, 12f); lineTo(12f, 6f); lineTo(20f, 12f); lineTo(12f, 18f); close()
                        moveTo(7.5f, 12f); lineTo(12f, 8.8f); lineTo(16.5f, 12f); lineTo(12f, 15.2f); close()
                    }
                    drawCircle(color, 1.2f, Offset(12f, 12f))
                }
            }
        }
    }
}
