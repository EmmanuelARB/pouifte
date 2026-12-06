package app.pouifte.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import app.pouifte.domain.imagery.PanoCrop
import java.io.ByteArrayOutputStream

/**
 * Cuts the view along the road out of an equirectangular 360° panorama (JPEG [bytes]): the window
 * [crop] horizontally (wrapping around the right edge when needed) and, vertically, a band centred
 * on the horizon whose height gives the [aspect] (width / height) wanted. Returns JPEG bytes, or null
 * when the data cannot be decoded.
 */
fun cropPanoForward(bytes: ByteArray, crop: PanoCrop, aspect: Double = 4.0 / 3.0): ByteArray? {
    val pano = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val w = pano.width
    val cropW = (crop.widthX * w).toInt().coerceAtLeast(1)
    val cropH = (cropW / aspect).toInt().coerceIn(1, pano.height)
    val top = ((pano.height - cropH) / 2).coerceAtLeast(0) // the horizon is the middle row
    val startX = (crop.startX * w).toInt()
    val out = Bitmap.createBitmap(cropW, cropH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val firstW = minOf(cropW, w - startX)
    canvas.drawBitmap(pano, Rect(startX, top, startX + firstW, top + cropH), Rect(0, 0, firstW, cropH), null)
    if (firstW < cropW) { // the window wraps around the right edge
        canvas.drawBitmap(pano, Rect(0, top, cropW - firstW, top + cropH), Rect(firstW, 0, cropW, cropH), null)
    }
    pano.recycle()
    return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}
