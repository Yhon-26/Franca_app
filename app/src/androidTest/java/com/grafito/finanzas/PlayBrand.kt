package com.grafito.finanzas

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import java.io.File

/** Render store artwork from the same vectors and typography used by Franca. */
internal fun exportPlayBrand(app: Application) {
    check(app.packageName == "com.grafito.finanzas.validation")
    val blue = app.getColor(R.color.franca_brand_blue)
    fun render(name: String, w: Int, h: Int, draw: Canvas.() -> Unit) {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            Canvas(bitmap).draw()
            File(app.getExternalFilesDir(null), "$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }
    fun Canvas.vector(id: Int, x: Int, y: Int, width: Int, height: Int, color: Int) {
        requireNotNull(app.getDrawable(id)).mutate().apply {
            setTint(color)
            setBounds(x, y, x + width, y + height)
            draw(this@vector)
        }
    }
    fun Canvas.symbol(x: Int, y: Int, size: Int) {
        vector(R.drawable.franca_symbol_strokes, x, y, size, size, Color.WHITE)
        vector(R.drawable.franca_symbol_knots, x, y, size, size, 0xff0a0a0c.toInt())
    }
    render("icono", 512, 512) {
        drawColor(blue)
        symbol(48, 48, 416)
    }
    render("grafico", 1024, 500) {
        val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        brush.shader = LinearGradient(0f, 500f, 1024f, 0f,
            0xff10266c.toInt(), blue, Shader.TileMode.CLAMP)
        drawPaint(brush)
        brush.shader = null
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = 2f
        brush.color = 0x36ffffff
        for (i in 0..3) {
            val radius = 158f + i * 35
            drawCircle(763f, 248f, radius, brush)
        }
        brush.style = Paint.Style.FILL
        brush.color = blue
        drawCircle(763f, 248f, 143f, brush)
        symbol(648, 133, 230)
        brush.color = 0xffa0dfff.toInt()
        drawCircle(763f, 55f, 9f, brush)
        drawCircle(956f, 248f, 9f, brush)
        drawCircle(763f, 441f, 9f, brush)
        vector(R.drawable.franca_wordmark, 108, 155, 377, 111, Color.WHITE)
        brush.typeface = app.resources.getFont(R.font.manrope_600)
        brush.textSize = 25f
        brush.color = Color.WHITE
        drawText("Cuentas claras, hogar firme", 111f, 326f, brush)
    }
}
