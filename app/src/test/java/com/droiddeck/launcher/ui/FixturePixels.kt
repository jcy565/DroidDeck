package com.droiddeck.launcher.ui

// In-memory render of synthetic test content only. Never save a screenshot.
internal fun checkFixturePixels(view: android.view.View) {
    val image = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
    try {
        view.draw(android.graphics.Canvas(image))
        val colors = mutableSetOf<Int>()
        for (y in 0 until image.height step 5) for (x in 0 until image.width step 5) {
            val pixel = image.getPixel(x, y)
            if (android.graphics.Color.alpha(pixel) > 0) colors.add(pixel)
            if (colors.size >= 8) return
        }
        error("Expected rendered Android content")
    } finally { image.recycle() }
}
