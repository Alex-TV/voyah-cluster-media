package ru.voboost.clustermedia.ui

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.View

/**
 * Ruler for measuring which part of a cluster display is visible: lines every 20 px, labeled every 100 px.
 * Started on a cluster display over adb (DebugCommandReceiver CALIBRATE), finished by the next start.
 */
class CalibrationActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(RulerView(this))
    }

    private class RulerView(
        context: Context,
    ) : View(context) {
        private companion object {
            const val STEP = 20
            const val LABEL_STEP = 100
            const val TEXT_SIZE = 28f
        }

        private val thin = Paint().apply { color = Color.DKGRAY }
        private val thick =
            Paint().apply {
                color = Color.YELLOW
                strokeWidth = 3f
            }
        private val text =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = TEXT_SIZE
            }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Color.BLACK)
            for (x in 0..width step STEP) {
                val labeled = x % LABEL_STEP == 0
                canvas.drawLine(x.toFloat(), 0f, x.toFloat(), height.toFloat(), if (labeled) thick else thin)
                // Labels on three rows: top, middle and bottom can be hidden by the cluster
                if (labeled) for (y in listOf(TEXT_SIZE, height / 2f, height - 8f)) canvas.drawText("$x", x + 4f, y, text)
            }
            for (y in 0..height step STEP) {
                val labeled = y % LABEL_STEP == 0
                canvas.drawLine(0f, y.toFloat(), width.toFloat(), y.toFloat(), if (labeled) thick else thin)
                if (labeled) for (x in listOf(width / 4f, width * 3 / 4f)) canvas.drawText("y$y", x, y - 4f, text)
            }
        }
    }
}
