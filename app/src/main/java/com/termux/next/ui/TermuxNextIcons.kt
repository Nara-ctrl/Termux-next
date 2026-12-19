package com.termux.next.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Shared 24-unit grid with round terminals. Vectors are built once, on first use. */
internal object TermuxNextIcons {
    private fun glyph(name: String, draw: PathBuilder.() -> Unit) = lazy {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = draw
            )
        }.build()
    }

    private fun PathBuilder.line(x: Float, y: Float, endX: Float, endY: Float) {
        moveTo(x, y)
        lineTo(endX, endY)
    }

    private fun PathBuilder.circle(x: Float, y: Float, r: Float) {
        moveTo(x - r, y)
        arcTo(r, r, 0f, true, true, x + r, y)
        arcTo(r, r, 0f, true, true, x - r, y)
        close()
    }

    private fun PathBuilder.box(x: Float, y: Float, w: Float, h: Float, r: Float = 2f) {
        moveTo(x + r, y)
        lineTo(x + w - r, y)
        quadTo(x + w, y, x + w, y + r)
        lineTo(x + w, y + h - r)
        quadTo(x + w, y + h, x + w - r, y + h)
        lineTo(x + r, y + h)
        quadTo(x, y + h, x, y + h - r)
        lineTo(x, y + r)
        quadTo(x, y, x + r, y)
        close()
    }

    val Menu by glyph("Menu") {
        line(3f, 5.5f, 21f, 5.5f)
        line(3f, 12f, 16f, 12f)
        line(3f, 18.5f, 19f, 18.5f)
    }
    val Search by glyph("Search") {
        circle(10.5f, 10.5f, 7f)
        line(15.6f, 15.6f, 21f, 21f)
    }
    val Add by glyph("Add") {
        line(4f, 12f, 20f, 12f)
        line(12f, 4f, 12f, 20f)
    }
    val Terminal by glyph("Terminal") {
        box(2f, 4f, 20f, 16f, 3f)
        line(6f, 9f, 9.3f, 12f)
        lineTo(6f, 15f)
        line(12f, 15f, 17f, 15f)
    }
    val Chat by glyph("Chat") {
        moveTo(5f, 4f)
        lineTo(19f, 4f)
        quadTo(21f, 4f, 21f, 6f)
        lineTo(21f, 15f)
        quadTo(21f, 17f, 19f, 17f)
        lineTo(10f, 17f)
        lineTo(4f, 21f)
        lineTo(4f, 17f)
        quadTo(2.5f, 17f, 2.5f, 15f)
        lineTo(2.5f, 6f)
        quadTo(2.5f, 4f, 5f, 4f)
        close()
        line(7f, 9f, 16f, 9f)
        line(7f, 12.5f, 12f, 12.5f)
    }
    val Folder by glyph("Folder") {
        moveTo(2.5f, 6f)
        quadTo(2.5f, 4f, 4.5f, 4f)
        lineTo(9f, 4f)
        lineTo(11.7f, 7f)
        lineTo(19.5f, 7f)
        quadTo(21.5f, 7f, 21.5f, 9f)
        lineTo(21.5f, 17.5f)
        quadTo(21.5f, 19.5f, 19.5f, 19.5f)
        lineTo(4.5f, 19.5f)
        quadTo(2.5f, 19.5f, 2.5f, 17.5f)
        close()
        line(3f, 10f, 21f, 10f)
    }
    val Home by glyph("Home") {
        moveTo(2f, 14f)
        curveTo(7f, 3f, 16f, 21f, 22f, 10f)
    }
    val Storage by glyph("Storage") {
        moveTo(4.5f, 8f)
        lineTo(10f, 2.5f)
        lineTo(18f, 2.5f)
        quadTo(20f, 2.5f, 20f, 4.5f)
        lineTo(20f, 19.5f)
        quadTo(20f, 21.5f, 18f, 21.5f)
        lineTo(6.5f, 21.5f)
        quadTo(4.5f, 21.5f, 4.5f, 19.5f)
        close()
        line(10f, 7f, 10f, 10f)
        line(13.3f, 6f, 13.3f, 10f)
        line(16.6f, 6f, 16.6f, 10f)
    }
    val AppData by glyph("App data") {
        box(3f, 3f, 7f, 7f)
        box(14f, 3f, 7f, 7f)
        box(3f, 14f, 7f, 7f)
        circle(17.5f, 17.5f, 3.5f)
    }
    val Down by glyph("Down") { line(5.5f, 9f, 12f, 15.5f); lineTo(18.5f, 9f) }
    val Up by glyph("Up") { line(5.5f, 15f, 12f, 8.5f); lineTo(18.5f, 15f) }
    val Right by glyph("Right") { line(9f, 5.5f, 15.5f, 12f); lineTo(9f, 18.5f) }
    val History by glyph("History") {
        line(2.5f, 4.5f, 2.5f, 10f)
        lineTo(8f, 10f)
        moveTo(3f, 10f)
        arcTo(9f, 9f, 0f, true, true, 4.3f, 16.5f)
        line(12f, 7f, 12f, 12f)
        lineTo(15.3f, 14f)
    }
    val Clock by glyph("Clock") {
        circle(12f, 12f, 9f)
        line(12f, 6.5f, 12f, 12f)
        lineTo(16f, 14.5f)
    }
    val Copy by glyph("Copy") {
        box(8f, 8f, 13f, 13f, 2.5f)
        moveTo(4.5f, 16f)
        quadTo(3f, 16f, 3f, 14f)
        lineTo(3f, 5f)
        quadTo(3f, 3f, 5f, 3f)
        lineTo(14f, 3f)
        quadTo(16f, 3f, 16f, 4.5f)
    }
    val Check by glyph("Check") { line(4f, 12f, 9f, 17f); lineTo(20f, 6f) }
    val Run by glyph("Run") {
        line(6.5f, 4f, 20f, 12f)
        lineTo(6.5f, 20f)
        close()
    }
    val Rerun by glyph("Rerun") {
        line(10f, 2f, 5.5f, 6.5f)
        lineTo(10f, 11f)
        moveTo(6f, 6.5f)
        lineTo(13.5f, 6.5f)
        arcTo(7f, 7f, 0f, true, true, 7f, 16.5f)
    }
    val Edit by glyph("Edit") {
        line(3.5f, 20.5f, 4.5f, 15.5f)
        lineTo(16.3f, 3.7f)
        quadTo(17.6f, 2.4f, 19f, 3.8f)
        lineTo(20.2f, 5f)
        quadTo(21.6f, 6.4f, 20.3f, 7.7f)
        lineTo(8.5f, 19.5f)
        close()
        line(14f, 6f, 18f, 10f)
    }
    val Trash by glyph("Trash") {
        line(3f, 6f, 21f, 6f)
        line(9f, 6f, 9.5f, 3f)
        lineTo(14.5f, 3f)
        lineTo(15f, 6f)
        line(5.5f, 6f, 6.5f, 19f)
        quadTo(6.7f, 21f, 8.5f, 21f)
        lineTo(15.5f, 21f)
        quadTo(17.3f, 21f, 17.5f, 19f)
        lineTo(18.5f, 6f)
        line(10f, 10f, 10.3f, 17f)
        line(14f, 10f, 13.7f, 17f)
    }
    val Settings by glyph("Settings") {
        line(3f, 7f, 6f, 7f)
        circle(9f, 7f, 3f)
        line(12f, 7f, 21f, 7f)
        line(3f, 17f, 12f, 17f)
        circle(15f, 17f, 3f)
        line(18f, 17f, 21f, 17f)
    }
    val Bolt by glyph("Shizuku") {
        line(14.5f, 2f, 4f, 13.5f)
        lineTo(11f, 13.5f)
        lineTo(9.5f, 22f)
        lineTo(20f, 10.5f)
        lineTo(13f, 10.5f)
        close()
    }
    val Root by glyph("Root") {
        line(10f, 3f, 6.5f, 21f)
        line(17.5f, 3f, 14f, 21f)
        line(4f, 8.5f, 21f, 8.5f)
        line(3f, 15.5f, 20f, 15.5f)
    }
    val Send by glyph("Send") {
        line(12f, 20f, 12f, 4f)
        line(5f, 11f, 12f, 4f)
        lineTo(19f, 11f)
    }
    val Stop by glyph("Stop") { box(5f, 5f, 14f, 14f, 2.5f) }
    val Star by glyph("Star") {
        line(12f, 2.5f, 15f, 8.6f)
        lineTo(21.7f, 9.5f)
        lineTo(16.8f, 14.2f)
        lineTo(18f, 21f)
        lineTo(12f, 17.7f)
        lineTo(6f, 21f)
        lineTo(7.2f, 14.2f)
        lineTo(2.3f, 9.5f)
        lineTo(9f, 8.6f)
        close()
    }
    val Pin by glyph("Pin") {
        line(9f, 3f, 21f, 15f)
        line(10.7f, 4.7f, 7.6f, 10.2f)
        lineTo(3f, 11f)
        lineTo(13f, 21f)
        lineTo(13.8f, 16.4f)
        lineTo(19.3f, 13.3f)
        line(8f, 16f, 2.5f, 21.5f)
    }
    val Close by glyph("Close") { line(5f, 5f, 19f, 19f); line(19f, 5f, 5f, 19f) }
    val Refresh by glyph("Refresh") {
        moveTo(3.5f, 10f)
        arcTo(8.7f, 8.7f, 0f, false, true, 20.3f, 9f)
        line(20.5f, 4f, 20.5f, 9.5f)
        lineTo(15f, 9.5f)
        moveTo(20.5f, 14f)
        arcTo(8.7f, 8.7f, 0f, false, true, 3.7f, 15f)
        line(3.5f, 20f, 3.5f, 14.5f)
        lineTo(9f, 14.5f)
    }
    val Shield by glyph("Shield") {
        line(12f, 2f, 20f, 5.5f)
        lineTo(20f, 11f)
        quadTo(20f, 18f, 12f, 22f)
        quadTo(4f, 18f, 4f, 11f)
        lineTo(4f, 5.5f)
        close()
        line(8.5f, 11.5f, 11f, 14f)
        lineTo(15.5f, 9.5f)
    }
    val Clear by glyph("Clear") {
        line(9f, 19f, 3f, 13f)
        lineTo(13.5f, 2.5f)
        lineTo(21f, 10f)
        lineTo(12f, 19f)
        close()
        line(8f, 8f, 15.5f, 15.5f)
        line(11f, 19f, 21f, 19f)
    }
    val External by glyph("External") {
        line(13f, 3.5f, 20.5f, 3.5f)
        lineTo(20.5f, 11f)
        line(20f, 4f, 10f, 14f)
        moveTo(9f, 5f)
        lineTo(5f, 5f)
        quadTo(3f, 5f, 3f, 7f)
        lineTo(3f, 19f)
        quadTo(3f, 21f, 5f, 21f)
        lineTo(17f, 21f)
        quadTo(19f, 21f, 19f, 19f)
        lineTo(19f, 15f)
    }
    val Code by glyph("Syntax") {
        line(7f, 6.5f, 2f, 12f)
        lineTo(7f, 17.5f)
        line(17f, 6.5f, 22f, 12f)
        lineTo(17f, 17.5f)
        line(14f, 4f, 10f, 20f)
    }
    val Type by glyph("Type") {
        line(3f, 8f, 3f, 4f)
        lineTo(21f, 4f)
        lineTo(21f, 8f)
        line(12f, 4f, 12f, 20f)
        line(8f, 20f, 16f, 20f)
    }
    val QuickKeys by glyph("Quick keys") {
        box(1.5f, 5f, 21f, 14f, 2.5f)
        for (x in 5..19 step 3) {
            line(x.toFloat(), 9f, x + 0.25f, 9f)
            line(x.toFloat(), 12f, x + 0.25f, 12f)
        }
        line(8f, 15.5f, 16f, 15.5f)
    }
    val Tab by glyph("Tab") {
        line(3f, 12f, 16f, 12f)
        line(10f, 6f, 16f, 12f)
        lineTo(10f, 18f)
        line(20f, 5f, 20f, 19f)
    }
    val Error by glyph("Error") {
        circle(12f, 12f, 9f)
        line(12f, 7f, 12f, 12.5f)
        line(12f, 16f, 12f, 16.4f)
    }
}
