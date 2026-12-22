package com.pumpset.manager.export

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

/** Colours, paints and text helpers shared by the bill and report PDFs. */
internal object PdfStyle {
    val brand = Color.rgb(11, 60, 125)
    val accent = Color.rgb(22, 163, 112)
    val warn = Color.rgb(217, 119, 6)
    val danger = Color.rgb(200, 45, 60)
    val ink = Color.rgb(20, 28, 48)
    val muted = Color.rgb(106, 116, 138)
    val line = Color.rgb(222, 228, 238)
    val tint = Color.rgb(241, 245, 251)
    val zebra = Color.rgb(247, 249, 253)
    val white = Color.WHITE

    fun paint(size: Float, color: Int = ink, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            textAlign = align
        }

    fun fill(color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
    }

    fun stroke(color: Int, width: Float = 0.8f): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    /** Shortens [text] with an ellipsis so that it fits into [maxWidth]. */
    fun fit(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text, 0, end) + paint.measureText("\u2026") > maxWidth) end--
        return text.substring(0, end).trimEnd() + "\u2026"
    }

    /** File-name safe text: letters, digits, space, dot, underscore and dash only. */
    fun safeName(raw: String): String =
        raw.map { if (it.isLetterOrDigit() || it == ' ' || it == '.' || it == '_' || it == '-') it else '_' }
            .joinToString("").trim().ifEmpty { "file" }
}
