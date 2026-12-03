package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun LapseLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    color: Color = MaterialTheme.colorScheme.onBackground
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val stroke = w * 0.095f
        val radius = w * 0.39f

        // Clockwise arrow circumference (ending cleanly inside the arrowhead base)
        val startAngleDeg = -8f
        val sweepAngleDeg = 300f
        drawArc(
            color = color,
            startAngle = startAngleDeg,
            sweepAngle = sweepAngleDeg,
            useCenter = false,
            topLeft = Offset(cx - radius, cy - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )

        // Arrowhead placed cleanly ahead of the arc end so the tip is razor-sharp
        val endRad = ((startAngleDeg + sweepAngleDeg) * PI / 180.0)
        val tipX = cx + (radius * cos(endRad)).toFloat()
        val tipY = cy + (radius * sin(endRad)).toFloat()
        // Clockwise tangent direction at endRad is (-sin, +cos)
        val tx = (-sin(endRad)).toFloat()
        val ty = (cos(endRad)).toFloat()
        // Outward radial direction is (cos, sin)
        val rx = cos(endRad).toFloat()
        val ry = sin(endRad).toFloat()

        val headLen = w * 0.175f
        val headWidth = w * 0.12f
        val arrowTip = Offset(tipX + tx * (headLen * 0.85f), tipY + ty * (headLen * 0.85f))
        val arrowBaseX = tipX - tx * (headLen * 0.15f)
        val arrowBaseY = tipY - ty * (headLen * 0.15f)
        val outerWing = Offset(arrowBaseX + rx * headWidth, arrowBaseY + ry * headWidth)
        val innerWing = Offset(arrowBaseX - rx * headWidth, arrowBaseY - ry * headWidth)

        val arrowPath = Path().apply {
            moveTo(arrowTip.x, arrowTip.y)
            lineTo(outerWing.x, outerWing.y)
            lineTo(innerWing.x, innerWing.y)
            close()
        }
        drawPath(path = arrowPath, color = color)

        // Minimalist clock hands (12 o'clock & ~4 o'clock)
        val handStroke = stroke * 0.92f
        drawLine(
            color = color,
            start = Offset(cx, cy),
            end = Offset(cx, cy - radius * 0.56f),
            strokeWidth = handStroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(cx, cy),
            end = Offset(cx + radius * 0.42f, cy + radius * 0.24f),
            strokeWidth = handStroke,
            cap = StrokeCap.Round
        )

        // Center pivot dot
        drawCircle(
            color = color,
            radius = stroke * 0.68f,
            center = Offset(cx, cy)
        )
    }
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
fun FolderPathBadge(
    path: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
        ),
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = path,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

object LapseFormatters {

    fun formatTime(hour: Int, minute: Int): String {
        val h12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        val amPm = if (hour < 12) "AM" else "PM"
        return String.format(Locale.US, "%02d:%02d %s", h12, minute, amPm)
    }

    fun formatFrequencyShort(intervalDays: Int): String = when (intervalDays) {
        1 -> "DAILY"
        2 -> "EVERY 2D"
        3 -> "EVERY 3D"
        7 -> "WEEKLY"
        14 -> "BI-WEEKLY"
        30 -> "MONTHLY"
        else -> "EVERY ${intervalDays}D"
    }

    fun formatScheduleBadge(enabled: Boolean, intervalDays: Int, hour: Int, minute: Int): String {
        if (!enabled) return "REMINDER OFF"
        return "${formatFrequencyShort(intervalDays)} · ${formatTime(hour, minute)}"
    }

    fun formatShortDate(millis: Long): String {
        val fmt = SimpleDateFormat("MMM dd, yyyy", Locale.US)
        return fmt.format(Date(millis)).uppercase(Locale.US)
    }

    fun formatCompactDate(millis: Long): String {
        val fmt = SimpleDateFormat("MMM dd", Locale.US)
        return fmt.format(Date(millis)).uppercase(Locale.US)
    }

    fun formatDateSpan(firstMillis: Long?, lastMillis: Long?): String {
        if (firstMillis == null || lastMillis == null) return "NO FRAMES YET"
        val start = formatCompactDate(firstMillis)
        val end = formatCompactDate(lastMillis)
        return if (start == end) formatShortDate(lastMillis) else "$start — $end"
    }
}
