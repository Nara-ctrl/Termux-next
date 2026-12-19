package com.termux.next.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.termux.next.ExecutionTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

internal val ComposerRadius = 18.dp

private class Spark {
    val position = Random.nextFloat()
    val length = Random.nextInt(18, 46).dp
    val bend = Random.nextFloat() * 2.2f + 1.6f
    val secondFlicker = Random.nextBoolean()
}

@Composable
internal fun ComposerModeEffectsOverlay(target: ExecutionTarget, modifier: Modifier) {
    if (target == ExecutionTarget.TERMUX) return
    val electric = target == ExecutionTarget.SHIZUKU
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val progress = remember(target) { Animatable(1f) }
    var spark by remember(target) { mutableStateOf(Spark()) }

    LaunchedEffect(lifecycle, target) {
        var opening = if (electric) Random.nextInt(2, 4) else 0
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            progress.snapTo(1f)
            if (opening == 0) delay(if (electric) Random.nextLong(1400, 2801) else Random.nextLong(2000, 3201))
            while (isActive) {
                val start = SystemClock.uptimeMillis()
                spark = Spark()
                val duration = if (electric) Random.nextInt(180, 261) else Random.nextInt(460, 641)
                progress.snapTo(0f)
                progress.animateTo(1f, tween(duration, easing = LinearEasing))
                if (opening > 0) opening--
                val interval = when {
                    opening > 0 -> duration + Random.nextLong(28, 86)
                    electric -> Random.nextLong(1400, 2801)
                    else -> Random.nextLong(2000, 3201)
                }
                delay((interval - (SystemClock.uptimeMillis() - start)).coerceAtLeast(1L))
            }
        }
    }

    // Read the random geometry in the cache and only read progress in the draw phase.
    Spacer(modifier.drawWithCache {
        val event = spark
        val inset = 0.65.dp.toPx()
        if (size.minDimension <= 2 * inset) return@drawWithCache onDrawBehind { }
        val rim = Path().apply {
            val rect = Rect(inset, inset, size.width - inset, size.height - inset)
            addRoundRect(RoundRect(rect, CornerRadius(ComposerRadius.toPx() - inset)))
        }
        val measure = PathMeasure().apply { setPath(rim, true) }
        val span = event.length.toPx().coerceAtMost(measure.length)
        val start = (measure.length - span) * event.position
        val trace = Path()
        val accent = Path()
        if (electric) {
            // Use the local inward normal so a bolt can also bridge a rounded corner.
            fun point(fraction: Float, lift: Float): Offset {
                val distance = start + span * fraction
                val p = measure.getPosition(distance)
                val t = measure.getTangent(distance)
                val normal = Offset(-t.y, t.x)
                val towardsCenter = normal.x * (size.width / 2 - p.x) + normal.y * (size.height / 2 - p.y)
                return p + normal * (lift * density * if (towardsCenter >= 0) 1f else -1f)
            }
            val a = point(0f, 0f)
            val b = point(0.34f, event.bend)
            val c = point(0.58f, 0.45f)
            val d = point(1f, 0f)
            trace.moveTo(a.x, a.y)
            trace.lineTo(b.x, b.y)
            trace.lineTo(c.x, c.y)
            trace.lineTo(d.x, d.y)
            val tip = point(0.54f, event.bend + 1.5f)
            accent.moveTo(b.x, b.y)
            accent.lineTo(tip.x, tip.y)
        } else {
            measure.getSegment(start, start + span, trace)
            measure.getSegment(start + span * 0.27f, start + span * 0.73f, accent)
        }
        val glow = Stroke(3.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val core = Stroke(1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val fine = Stroke(0.7.dp.toPx(), cap = StrokeCap.Round)
        onDrawBehind {
            val t = progress.value
            if (t <= 0f || t >= 1f) return@onDrawBehind
            if (electric) {
                val flicker = when {
                    t > 0.26f && t < 0.36f -> 0.16f
                    event.secondFlicker && t > 0.57f && t < 0.64f -> 0.28f
                    else -> 1f
                }
                val light = minOf(1f, t * 10f, (1f - t) * 1.75f) * flicker
                drawPath(trace, NextColors.ShizukuBlue, alpha = light * 0.22f, style = glow)
                drawPath(trace, NextColors.ShizukuBright, alpha = light, style = core)
                drawPath(accent, NextColors.ShizukuBlue, alpha = light * 0.75f, style = fine)
            } else {
                val heat = sin(PI * t).toFloat()
                drawPath(trace, NextColors.RootRed, alpha = heat * 0.13f, style = glow)
                drawPath(trace, NextColors.RootRed, alpha = heat * 0.58f, style = core)
                drawPath(accent, NextColors.RootGlow, alpha = heat * heat * 0.68f, style = fine)
            }
        }
    })
}
