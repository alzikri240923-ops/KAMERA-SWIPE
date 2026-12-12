package com.afdal.droidcam

import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream

object YuvConverter {

    fun toJpeg(image: ImageProxy, quality: Int = 75): ByteArray? {
        if (image.format != ImageFormat.YUV_420_888) return null

        val width = image.width
        val height = image.height
        val ySize = width * height
        val uvSize = width * height / 4
        val nv21 = ByteArray(ySize + uvSize * 2)

        copyPlane(
            image.planes[0],
            width,
            height,
            nv21,
            0,
            1
        )

        copyPlane(
            image.planes[2],
            width / 2,
            height / 2,
            nv21,
            ySize,
            2
        )

        copyPlane(
            image.planes[1],
            width / 2,
            height / 2,
            nv21,
            ySize + 1,
            2
        )

        val output = ByteArrayOutputStream()
        val yuv = YuvImage(
            nv21,
            ImageFormat.NV21,
            width,
            height,
            null
        )

        val success = yuv.compressToJpeg(
            Rect(0, 0, width, height),
            quality,
            output
        )

        return if (success) output.toByteArray() else null
    }

    private fun copyPlane(
        plane: ImageProxy.PlaneProxy,
        width: Int,
        height: Int,
        output: ByteArray,
        offset: Int,
        outputPixelStride: Int
    ) {
        val buffer = plane.buffer.duplicate()
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val start = buffer.position()

        for (row in 0 until height) {
            for (col in 0 until width) {
                val sourceIndex = start + row * rowStride + col * pixelStride
                val targetIndex = offset +
                    row * width * outputPixelStride +
                    col * outputPixelStride

                if (sourceIndex < buffer.limit() && targetIndex < output.size) {
                    output[targetIndex] = buffer.get(sourceIndex)
                }
            }
        }
    }
}
