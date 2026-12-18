package app.pixelmark.hylo.core.network

data class NormalizedPoint(
    val x: Double,
    val y: Double,
)

/**
 * Maps screen touch coordinates inside a zoomable/pannable `ContentScale.Fit` viewport canvas
 * into normalized `[0.0..1.0]` browser CSS viewport coordinates (Teammate Mode Phase 2).
 */
object BrowserCoordinateMapper {

    fun mapTouchToNormalized(
        tapX: Float,
        tapY: Float,
        containerWidth: Float,
        containerHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
        zoom: Float = 1f,
        panX: Float = 0f,
        panY: Float = 0f,
    ): NormalizedPoint? {
        if (containerWidth <= 0f || containerHeight <= 0f || imageWidth <= 0 || imageHeight <= 0 || zoom <= 0f) {
            return null
        }

        // Undo Compose graphicsLayer transform centered at container midpoint:
        // screen = center + (untransformed - center) * zoom + pan
        val cx = containerWidth / 2f
        val cy = containerHeight / 2f
        val untransformedX = ((tapX - cx - panX) / zoom) + cx
        val untransformedY = ((tapY - cy - panY) / zoom) + cy

        // Compute ContentScale.Fit rendered box inside the container
        val imageAspect = imageWidth.toFloat() / imageHeight.toFloat()
        val containerAspect = containerWidth / containerHeight
        val renderedWidth: Float
        val renderedHeight: Float
        if (imageAspect > containerAspect) {
            renderedWidth = containerWidth
            renderedHeight = containerWidth / imageAspect
        } else {
            renderedHeight = containerHeight
            renderedWidth = containerHeight * imageAspect
        }

        val left = (containerWidth - renderedWidth) / 2f
        val top = (containerHeight - renderedHeight) / 2f
        val right = left + renderedWidth
        val bottom = top + renderedHeight

        if (untransformedX < left || untransformedX > right || untransformedY < top || untransformedY > bottom) {
            return null
        }

        val normX = ((untransformedX - left) / renderedWidth).toDouble().coerceIn(0.0, 1.0)
        val normY = ((untransformedY - top) / renderedHeight).toDouble().coerceIn(0.0, 1.0)
        return NormalizedPoint(x = normX, y = normY)
    }
}
