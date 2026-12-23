package com.pixelclear.enhancer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PointF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.min

class ZoomImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {

    private val currentMatrix = Matrix()
    private val lastTouch = PointF()
    private var currentScale = 1f
    private val minScale = 1f
    private val maxScale = 8f
    private var isDragging = false

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                var scaleFactor = detector.scaleFactor
                val nextScale = currentScale * scaleFactor
                if (nextScale > maxScale) {
                    scaleFactor = maxScale / currentScale
                } else if (nextScale < minScale) {
                    scaleFactor = minScale / currentScale
                }
                currentScale *= scaleFactor
                currentMatrix.postScale(scaleFactor, scaleFactor, detector.focusX, detector.focusY)
                imageMatrix = currentMatrix
                return true
            }
        }
    )

    init {
        scaleType = ScaleType.MATRIX
    }

    fun setZoomBitmap(bitmap: Bitmap?, resetZoom: Boolean = true) {
        setImageBitmap(bitmap)
        if (bitmap != null && resetZoom) {
            post { fitImageToView(bitmap) }
        }
    }

    private fun fitImageToView(bitmap: Bitmap) {
        if (width == 0 || height == 0) return
        currentMatrix.reset()
        currentScale = 1f

        val viewW = width.toFloat()
        val viewH = height.toFloat()
        val bmpW = bitmap.width.toFloat()
        val bmpH = bitmap.height.toFloat()

        val scale = min(viewW / bmpW, viewH / bmpH)
        val dx = (viewW - bmpW * scale) / 2f
        val dy = (viewH - bmpH * scale) / 2f

        currentMatrix.postScale(scale, scale)
        currentMatrix.postTranslate(dx, dy)
        imageMatrix = currentMatrix
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        val curr = PointF(event.x, event.y)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouch.set(curr)
                isDragging = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging && !scaleDetector.isInProgress && currentScale > 1.02f) {
                    val dx = curr.x - lastTouch.x
                    val dy = curr.y - lastTouch.y
                    currentMatrix.postTranslate(dx, dy)
                    imageMatrix = currentMatrix
                    lastTouch.set(curr)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
            }
        }
        return true
    }
}