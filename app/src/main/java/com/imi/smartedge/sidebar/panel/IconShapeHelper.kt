package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Universal icon normalizer and path-shader masker modeled after Smart Launcher 6's
 * adaptive & legacy icon pipeline so icons share identical size and shape across any Android OS.
 */
object IconShapeHelper {

    private const val PROBE_SIZE = 128
    private const val SHAPE_SQUIRCLE_CLASS = 0
    private const val SHAPE_CIRCLE_CLASS = 1
    private const val SHAPE_TALL_RECT_CLASS = 2
    private const val SHAPE_WIDE_RECT_CLASS = 3
    private const val SHAPE_IRREGULAR_CLASS = -1

    // (1 - (sqrt(2) - 1) * 4 / 3): standard cubic Bezier handle ratio matching jy8.<clinit>
    private const val CIRCLE_HANDLE_PULLBACK = 0.44771525f
    private const val LEGACY_CARD_INSET_FRACTION = 0.125f
    private const val SHADOW_INSET_FRACTION = 0.035f
    private val MONOCHROME_PLATE_COLOR = Color.parseColor("#FF1C1F26")
    private val DEFAULT_MONOCHROME_TINT = Color.parseColor("#FFA8C7FA")

    /**
     * Shapes are baked directly into Bitmaps using BitmapShader during AppRepository processing,
     * so View outline clipping must be cleared to prevent double-clipping or shape mismatch.
     */
    fun applyShape(view: ImageView, @Suppress("UNUSED_PARAMETER") shape: String) {
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.clipToOutline = false
        view.outlineProvider = null
    }

    /**
     * Normalizes (adaptive layering, OEM transparent-padding cropping, or contrast-aware legacy wrapping)
     * and masks any app icon using anti-aliased Path + BitmapShader, with optional drop shadow and monochrome tinting.
     */
    fun createMaskedIcon(
        context: Context,
        rawIcon: Drawable,
        shape: String,
        targetSizePx: Int,
        isCustomIconPack: Boolean = false,
        shadowEnabled: Boolean = false,
        monochromeEnabled: Boolean = false,
        accentColor: Int? = null
    ): Drawable {
        val size = targetSizePx.coerceIn(96, 384)
        val inset = if (shadowEnabled) size * SHADOW_INSET_FRACTION else 1.5f
        val maskPath = getMaskPath(context, shape, size.toFloat(), inset = inset)
        val tintColor = if (monochromeEnabled) resolveMonochromeTint(accentColor) else 0

        return try {
            val isAdaptive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && rawIcon is AdaptiveIconDrawable
            if (isCustomIconPack && !isAdaptive) {
                val rawBitmap = renderFittedRawBitmap(rawIcon, size)
                val tintedBitmap = if (monochromeEnabled) {
                    val (_, avgLum) = measureOpaqueAndLuminance(rawBitmap)
                    convertBitmapToMonochrome(rawBitmap, tintColor, invertDark = avgLum < 0.28f).also {
                        if (it !== rawBitmap && !rawBitmap.isRecycled) rawBitmap.recycle()
                    }
                } else {
                    rawBitmap
                }
                val finalBitmap = if (shadowEnabled) {
                    applyBitmapShadowAndInset(tintedBitmap, size, inset).also {
                        if (it !== tintedBitmap && !tintedBitmap.isRecycled) tintedBitmap.recycle()
                    }
                } else {
                    tintedBitmap
                }
                return BitmapDrawable(context.resources, finalBitmap)
            }

            val sourceBitmap = if (monochromeEnabled) {
                if (isAdaptive) {
                    renderMonochromeAdaptiveSource(rawIcon as AdaptiveIconDrawable, size, tintColor)
                } else {
                    renderNormalizedLegacySource(rawIcon, shape, size, monochromeTint = tintColor)
                }
            } else {
                if (isAdaptive) {
                    renderAdaptiveSource(rawIcon as AdaptiveIconDrawable, size)
                } else {
                    renderNormalizedLegacySource(rawIcon, shape, size)
                }
            }

            val masked = applyPathMask(sourceBitmap, maskPath, size, inset, shadowEnabled)
            if (masked !== sourceBitmap && !sourceBitmap.isRecycled) {
                sourceBitmap.recycle()
            }
            BitmapDrawable(context.resources, masked)
        } catch (_: Exception) {
            rawIcon.mutate()
        }
    }

    private fun applyPathMask(
        sourceBitmap: Bitmap,
        maskPath: Path,
        size: Int,
        inset: Float,
        shadowEnabled: Boolean
    ): Bitmap {
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        if (shadowEnabled) {
            val blurRadius = (size * 2f / 64f).coerceAtLeast(1f)
            val yOffset = size / 64f
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#33000000")
                style = Paint.Style.FILL
                maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.save()
            canvas.translate(0f, yOffset)
            canvas.drawPath(maskPath, shadowPaint)
            canvas.restore()
        }

        val shader = BitmapShader(sourceBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        if (inset > 0f) {
            val matrix = Matrix()
            matrix.setRectToRect(
                RectF(0f, 0f, size.toFloat(), size.toFloat()),
                RectF(inset, inset, size - inset, size - inset),
                Matrix.ScaleToFit.FILL
            )
            shader.setLocalMatrix(matrix)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.shader = shader
        }
        canvas.drawPath(maskPath, paint)
        return output
    }

    private fun applyBitmapShadowAndInset(sourceBitmap: Bitmap, size: Int, inset: Float): Bitmap {
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val destRect = RectF(inset, inset, size - inset, size - inset)

        val alphaBitmap = sourceBitmap.extractAlpha()
        val blurRadius = (size * 2f / 64f).coerceAtLeast(1f)
        val yOffset = size / 64f
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.parseColor("#33000000")
            maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.save()
        canvas.translate(0f, yOffset)
        canvas.drawBitmap(alphaBitmap, null, destRect, shadowPaint)
        canvas.restore()
        alphaBitmap.recycle()

        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(sourceBitmap, null, destRect, iconPaint)
        return output
    }

    private fun resolveMonochromeTint(accentColor: Int?): Int {
        val base = accentColor?.let { 0xFF000000.toInt() or (it and 0x00FFFFFF) }
            ?: DEFAULT_MONOCHROME_TINT
        if (ColorUtils.calculateLuminance(base) >= 0.32) return base
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(base, hsl)
        hsl[2] = hsl[2].coerceAtLeast(0.74f)
        var lifted = ColorUtils.HSLToColor(hsl)
        if (ColorUtils.calculateLuminance(lifted) < 0.32) {
            lifted = ColorUtils.blendARGB(lifted, Color.WHITE, 0.30f)
        }
        return lifted
    }

    private fun buildMonochromeColorFilter(tintColor: Int, invertDarkGlyph: Boolean): ColorMatrixColorFilter {
        val desat = ColorMatrix().apply { setSaturation(0f) }
        val tone = ColorMatrix()
        if (invertDarkGlyph) {
            tone.set(floatArrayOf(
                -0.75f, 0f, 0f, 0f, 235f,
                0f, -0.75f, 0f, 0f, 235f,
                0f, 0f, -0.75f, 0f, 235f,
                0f, 0f, 0f, 1f, 0f
            ))
        } else {
            val c = 1.15f
            val b = 32f
            tone.set(floatArrayOf(
                c, 0f, 0f, 0f, b,
                0f, c, 0f, 0f, b,
                0f, 0f, c, 0f, b,
                0f, 0f, 0f, 1f, 0f
            ))
        }
        val rT = Color.red(tintColor) / 255f
        val gT = Color.green(tintColor) / 255f
        val bT = Color.blue(tintColor) / 255f
        val tint = ColorMatrix().apply { setScale(rT, gT, bT, 1f) }
        desat.postConcat(tone)
        desat.postConcat(tint)
        return ColorMatrixColorFilter(desat)
    }

    private fun convertBitmapToMonochrome(src: Bitmap, tintColor: Int, invertDark: Boolean): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = buildMonochromeColorFilter(tintColor, invertDarkGlyph = invertDark)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun measureOpaqueAndLuminance(bitmap: Bitmap): Pair<Float, Float> {
        val step = max(1, bitmap.width / 32)
        var totalSamples = 0
        var opaqueSamples = 0
        var lumSum = 0.0
        for (y in 0 until bitmap.height step step) {
            for (x in 0 until bitmap.width step step) {
                totalSamples++
                val c = bitmap.getPixel(x, y)
                if (Color.alpha(c) >= 64) {
                    opaqueSamples++
                    lumSum += (0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c)) / 255.0
                }
            }
        }
        if (totalSamples == 0 || opaqueSamples == 0) return 0f to 0f
        val opaqueFraction = opaqueSamples.toFloat() / totalSamples.toFloat()
        val avgLum = (lumSum / opaqueSamples).toFloat()
        return opaqueFraction to avgLum
    }

    /**
     * Builds the target mask path on [0..size], slightly inset by [inset] px to keep anti-aliased edges crisp.
     */
    fun getMaskPath(@Suppress("UNUSED_PARAMETER") context: Context, shape: String, size: Float, inset: Float = 1.5f): Path {
        val inner = (size - inset * 2f).coerceAtLeast(1f)
        val path = when (shape) {
            PanelPreferences.SHAPE_SYSTEM -> buildSystemMaskPath(inner)
            PanelPreferences.SHAPE_CIRCLE -> buildSquirclePath(inner, 1.0f, CIRCLE_HANDLE_PULLBACK)
            PanelPreferences.SHAPE_ROUNDED -> buildSquirclePath(inner, 0.50f, CIRCLE_HANDLE_PULLBACK)
            PanelPreferences.SHAPE_SQUARE -> buildSquirclePath(inner, 0.16666667f, CIRCLE_HANDLE_PULLBACK)
            else -> buildSquirclePath(inner, 1.0f, 0.15f) // Continuous superellipse (SL6 Squircle)
        }
        if (inset != 0f) {
            path.offset(inset, inset)
        }
        return path
    }

    private fun buildSystemMaskPath(size: Float): Path {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val osMask = AdaptiveIconDrawable(null, null).iconMask
                val bounds = RectF()
                osMask.computeBounds(bounds, true)
                if (bounds.width() > 1f && bounds.height() > 1f) {
                    val copy = Path(osMask)
                    val matrix = Matrix().apply {
                        setRectToRect(bounds, RectF(0f, 0f, size, size), Matrix.ScaleToFit.FILL)
                    }
                    copy.transform(matrix)
                    return copy
                }
            } catch (_: Exception) {
            }
        }
        return buildSquirclePath(size, 1.0f, 0.15f)
    }

    /**
     * Builds Smart Launcher 6's parametric 8-point cubic-Bezier rounded/squircle path on [0..size].
     */
    private fun buildSquirclePath(size: Float, cornerExtent: Float, handlePullback: Float): Path {
        val d = (cornerExtent * size) / 2f
        val h = d * handlePullback

        return Path().apply {
            moveTo(0f, size - d)
            lineTo(0f, d)
            cubicTo(0f, h, h, 0f, d, 0f)
            lineTo(size - d, 0f)
            cubicTo(size - h, 0f, size, h, size, d)
            lineTo(size, size - d)
            cubicTo(size, size - h, size - h, size, size - d, size)
            lineTo(d, size)
            cubicTo(h, size, 0f, size - h, 0f, size - d)
            close()
        }
    }

    private fun renderMonochromeAdaptiveSource(
        drawable: AdaptiveIconDrawable,
        size: Int,
        tintColor: Int
    ): Bitmap {
        val layerSize = (size * 1.5f).toInt()
        val offset = (size - layerSize) / 2
        val layerBounds = Rect(offset, offset, offset + layerSize, offset + layerSize)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val mono = drawable.monochrome?.constantState?.newDrawable()?.mutate()
                ?: drawable.monochrome?.mutate()
            if (mono != null) {
                val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(MONOCHROME_PLATE_COLOR)
                mono.bounds = layerBounds
                mono.colorFilter = PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_IN)
                mono.draw(canvas)
                return bitmap
            }
        }

        val fg = drawable.foreground?.constantState?.newDrawable()?.mutate()
            ?: drawable.foreground?.mutate()
        if (fg != null) {
            val fgBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val fgCanvas = Canvas(fgBitmap)
            fg.bounds = layerBounds
            fg.draw(fgCanvas)

            val (opaqueFraction, avgLum) = measureOpaqueAndLuminance(fgBitmap)
            if (opaqueFraction in 0.01f..0.78f) {
                val outBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val outCanvas = Canvas(outBitmap)
                outCanvas.drawColor(MONOCHROME_PLATE_COLOR)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = buildMonochromeColorFilter(tintColor, invertDarkGlyph = avgLum < 0.28f)
                }
                outCanvas.drawBitmap(fgBitmap, 0f, 0f, paint)
                fgBitmap.recycle()
                return outBitmap
            }
            fgBitmap.recycle()
        }

        val fullBitmap = renderAdaptiveSource(drawable, size)
        return convertBitmapToMonochrome(fullBitmap, tintColor, invertDark = false).also {
            if (it !== fullBitmap && !fullBitmap.isRecycled) fullBitmap.recycle()
        }
    }

    private fun renderAdaptiveSource(drawable: AdaptiveIconDrawable, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 108dp adaptive layers drawn into 72dp safe viewport (1.5x zoom centered)
        val layerSize = (size * 1.5f).toInt()
        val offset = (size - layerSize) / 2
        val layerBounds = Rect(offset, offset, offset + layerSize, offset + layerSize)

        val bg = drawable.background?.mutate()
        if (bg == null) {
            canvas.drawColor(Color.WHITE)
        } else {
            bg.bounds = layerBounds
            bg.draw(canvas)
        }

        drawable.foreground?.mutate()?.let { fg ->
            fg.bounds = layerBounds
            fg.draw(canvas)
        }

        // Guard against malformed adaptive icons that leave all 4 mid-edges transparent
        val midEdgeMaxAlpha = maxOf(
            Color.alpha(bitmap.getPixel(size / 2, 2)),
            Color.alpha(bitmap.getPixel(size - 3, size / 2)),
            Color.alpha(bitmap.getPixel(size / 2, size - 3)),
            Color.alpha(bitmap.getPixel(2, size / 2))
        )
        if (midEdgeMaxAlpha < 30) {
            val backingColor = computeContrastBackingColor(bitmap)
            val backed = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            Canvas(backed).apply {
                drawColor(backingColor)
                drawBitmap(bitmap, 0f, 0f, null)
            }
            bitmap.recycle()
            return backed
        }

        return bitmap
    }

    private fun renderFittedRawBitmap(rawIcon: Drawable, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rect = computeFittedRect(rawIcon, size, size, 0)
        val copy = rawIcon.constantState?.newDrawable()?.mutate() ?: rawIcon.mutate()
        copy.bounds = rect
        copy.draw(canvas)
        return bitmap
    }

    private fun renderNormalizedLegacySource(
        rawIcon: Drawable,
        shape: String,
        size: Int,
        monochromeTint: Int? = null
    ): Bitmap {
        val probe = Bitmap.createBitmap(PROBE_SIZE, PROBE_SIZE, Bitmap.Config.ARGB_8888)
        val fitRect = computeFittedRect(rawIcon, PROBE_SIZE, PROBE_SIZE, 0)
        val iconCopy = rawIcon.constantState?.newDrawable()?.mutate() ?: rawIcon.mutate()
        Canvas(probe).let { c ->
            iconCopy.bounds = fitRect
            iconCopy.draw(c)
        }

        val rays = scan8Rays(probe)
        val shapeClass = classifyShape(rays, PROBE_SIZE, PROBE_SIZE)
        val bounds = measureOpaqueBounds(probe, alphaThreshold = 140)

        val contentW = (bounds.right - bounds.left + 1).coerceAtLeast(1)
        val contentH = (bounds.bottom - bounds.top + 1).coerceAtLeast(1)
        val aspect = contentW.toFloat() / contentH.toFloat()
        val isNearlySquare = aspect in 0.88f..1.14f

        val isSolidEdge = isNearlySquare && isSolidEdgeBox(probe, bounds)
        val hasUniformBorder = hasAllValidRays(rays) && computeBorderHsvVariance(probe, rays) < 120

        val outBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val outCanvas = Canvas(outBitmap)

        // Case 1: OEM pre-masked squircle/square bitmap with outer transparent padding (e.g. OriginOS [28..288])
        if (isSolidEdge && (shapeClass == SHAPE_SQUIRCLE_CLASS || hasSolidCorners(probe, bounds))) {
            // Re-measure using strict opacity (>= 235) to strip OEM drop-shadow/feather rings before cropping
            val solidBounds = measureOpaqueBounds(probe, alphaThreshold = 235)
            // Paint uniform edge color beneath corners so sharper masks (Square/Squircle) never leave corner holes
            if (hasUniformBorder) {
                outCanvas.drawColor(computeMedianBorderColor(probe, rays))
            } else {
                paintQuadrantEdgeBacking(outCanvas, probe, solidBounds, size)
            }
            // Slight 5% zoom (2.5% per side) pushes pre-baked OEM corner curves/bevels outside the mask boundary
            val pad = -(size * 0.025f).toInt()
            val dest = Rect(pad, pad, size - pad, size - pad)
            drawCroppedHighRes(rawIcon, fitRect, solidBounds, outCanvas, dest)
            probe.recycle()
            return if (monochromeTint != null) {
                convertBitmapToMonochrome(outBitmap, monochromeTint, invertDark = false).also {
                    if (it !== outBitmap && !outBitmap.isRecycled) outBitmap.recycle()
                }
            } else {
                outBitmap
            }
        }

        // Case 2: Circular legacy icon
        if (shapeClass == SHAPE_CIRCLE_CLASS && isNearlySquare) {
            if (shape == PanelPreferences.SHAPE_CIRCLE) {
                if (monochromeTint != null) outCanvas.drawColor(MONOCHROME_PLATE_COLOR)
                val dest = Rect(0, 0, size, size)
                drawCroppedHighRes(rawIcon, fitRect, bounds, outCanvas, dest)
                probe.recycle()
                return if (monochromeTint != null) {
                    convertBitmapToMonochrome(outBitmap, monochromeTint, invertDark = false).also {
                        if (it !== outBitmap && !outBitmap.isRecycled) outBitmap.recycle()
                    }
                } else {
                    outBitmap
                }
            }
            if (hasUniformBorder) {
                val borderColor = computeMedianBorderColor(probe, rays)
                outCanvas.drawColor(borderColor)
                val inset = (size * 0.08f).toInt()
                val dest = Rect(inset, inset, size - inset, size - inset)
                drawCroppedHighRes(rawIcon, fitRect, bounds, outCanvas, dest)
                probe.recycle()
                return if (monochromeTint != null) {
                    convertBitmapToMonochrome(outBitmap, monochromeTint, invertDark = false).also {
                        if (it !== outBitmap && !outBitmap.isRecycled) outBitmap.recycle()
                    }
                } else {
                    outBitmap
                }
            }
        }

        // Case 3: Irregular cutout, transparent glyph, or multi-colored non-square icon -> SL6 contrast card + 12.5% inset
        val inset = (size * LEGACY_CARD_INSET_FRACTION).toInt()
        val availW = size - inset * 2
        val availH = size - inset * 2
        val drawRect = fitBoundsToAspect(contentW, contentH, inset, inset, availW, availH)

        if (monochromeTint != null) {
            outCanvas.drawColor(MONOCHROME_PLATE_COLOR)
            val fgBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val fgCanvas = Canvas(fgBitmap)
            drawCroppedHighRes(rawIcon, fitRect, bounds, fgCanvas, drawRect)
            val (_, avgLum) = measureOpaqueAndLuminance(fgBitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = buildMonochromeColorFilter(monochromeTint, invertDarkGlyph = avgLum < 0.28f)
            }
            outCanvas.drawBitmap(fgBitmap, 0f, 0f, paint)
            fgBitmap.recycle()
        } else {
            val backingColor = computeContrastBackingColor(probe)
            outCanvas.drawColor(backingColor)
            drawCroppedHighRes(rawIcon, fitRect, bounds, outCanvas, drawRect)
        }

        probe.recycle()
        return outBitmap
    }

    private fun drawCroppedHighRes(
        rawIcon: Drawable,
        probeFitRect: Rect,
        probeContentBounds: Rect,
        outCanvas: Canvas,
        dest: Rect
    ) {
        // Compute fractional position of opaque content inside probeFitRect
        val fitW = probeFitRect.width().coerceAtLeast(1).toFloat()
        val fitH = probeFitRect.height().coerceAtLeast(1).toFloat()
        val fl = ((probeContentBounds.left - probeFitRect.left) / fitW).coerceIn(0f, 0.9f)
        val ft = ((probeContentBounds.top - probeFitRect.top) / fitH).coerceIn(0f, 0.9f)
        val fr = ((probeContentBounds.right + 1 - probeFitRect.left) / fitW).coerceIn(fl + 0.05f, 1f)
        val fb = ((probeContentBounds.bottom + 1 - probeFitRect.top) / fitH).coerceIn(ft + 0.05f, 1f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (rawIcon is BitmapDrawable && rawIcon.bitmap != null && !rawIcon.bitmap.isRecycled) {
            val bmp = rawIcon.bitmap
            val src = Rect(
                (fl * bmp.width).toInt().coerceIn(0, bmp.width - 1),
                (ft * bmp.height).toInt().coerceIn(0, bmp.height - 1),
                (fr * bmp.width).toInt().coerceIn(1, bmp.width),
                (fb * bmp.height).toInt().coerceIn(1, bmp.height)
            )
            if (src.width() > 0 && src.height() > 0) {
                outCanvas.drawBitmap(bmp, src, dest, paint)
                return
            }
        }

        val fw = (fr - fl).coerceAtLeast(0.05f)
        val fh = (fb - ft).coerceAtLeast(0.05f)
        val fullW = dest.width() / fw
        val fullH = dest.height() / fh
        val bLeft = (dest.left - fl * fullW).toInt()
        val bTop = (dest.top - ft * fullH).toInt()
        val copy = rawIcon.constantState?.newDrawable()?.mutate() ?: rawIcon.mutate()
        copy.bounds = Rect(bLeft, bTop, (bLeft + fullW).toInt(), (bTop + fullH).toInt())
        copy.draw(outCanvas)
    }

    private fun computeFittedRect(drawable: Drawable, width: Int, height: Int, padding: Int): Rect {
        val availW = (width - padding * 2).coerceAtLeast(1)
        val availH = (height - padding * 2).coerceAtLeast(1)
        val iw = drawable.intrinsicWidth
        val ih = drawable.intrinsicHeight
        return fitBoundsToAspect(iw, ih, padding, padding, availW, availH)
    }

    private fun fitBoundsToAspect(srcW: Int, srcH: Int, left: Int, top: Int, availW: Int, availH: Int): Rect {
        if (srcW <= 0 || srcH <= 0 || srcW == srcH) {
            return Rect(left, top, left + availW, top + availH)
        }
        val ratio = srcW.toFloat() / srcH.toFloat()
        val targetW: Int
        val targetH: Int
        if (ratio > availW.toFloat() / availH.toFloat()) {
            targetW = availW
            targetH = (availW / ratio).toInt().coerceAtLeast(1)
        } else {
            targetH = availH
            targetW = (availH * ratio).toInt().coerceAtLeast(1)
        }
        val l = left + (availW - targetW) / 2
        val t = top + (availH - targetH) / 2
        return Rect(l, t, l + targetW, t + targetH)
    }

    /**
     * Port of Smart Launcher 6 qc1.R: 8-ray inward scan until opaque pixel (alpha >= 220).
     */
    private fun scan8Rays(bitmap: Bitmap): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val rays = IntArray(8) { -1 }
        val limit = min(w, h) / 2

        fun isOpaque(x: Int, y: Int): Boolean =
            Color.alpha(bitmap.getPixel(x.coerceIn(0, w - 1), y.coerceIn(0, h - 1))) >= 220

        for (i in 0 until limit) {
            if (rays[0] == -1 && isOpaque(i, h / 2)) rays[0] = i
            if (rays[1] == -1 && isOpaque(i, i)) rays[1] = i
            if (rays[2] == -1 && isOpaque(w / 2, i)) rays[2] = i
            if (rays[3] == -1 && isOpaque(w - 1 - i, i)) rays[3] = i
            if (rays[4] == -1 && isOpaque(w - 1 - i, h / 2)) rays[4] = i
            if (rays[5] == -1 && isOpaque(w - 1 - i, h - 1 - i)) rays[5] = i
            if (rays[6] == -1 && isOpaque(w / 2, h - 1 - i)) rays[6] = i
            if (rays[7] == -1 && isOpaque(i, h - 1 - i)) rays[7] = i
            if (rays.all { it != -1 }) break
        }

        for (i in 0 until 8) {
            if (rays[i] == -1) {
                val next = rays[(i + 9) % 8]
                val prev = rays[(i + 7) % 8]
                if (next >= 0 && prev >= 0) {
                    rays[i] = (next + prev) / 2
                }
            }
        }
        return rays
    }

    private fun hasAllValidRays(rays: IntArray): Boolean = rays.all { it >= 0 }

    /**
     * Port of Smart Launcher 6 qc1.I: classifies 8-ray signature into Squircle/Square (0),
     * Circle (1), Tall Rect (2), Wide Rect (3), or Irregular (-1).
     */
    private fun classifyShape(rays: IntArray, w: Int, h: Int): Int {
        if (!hasAllValidRays(rays)) return SHAPE_IRREGULAR_CLASS
        val q = max(1, w / 8)
        val r0 = rays[0]; val q0 = r0 / q
        val r2 = rays[2]; val q2 = r2 / q
        val r4 = rays[4]; val q4 = r4 / q
        val r6 = rays[6]; val q6 = r6 / q
        val q1 = rays[1] / q
        val q3 = rays[3] / q
        val q5 = rays[5] / q
        val q7 = rays[7] / q

        val contentH = (h - r2 - r6).coerceAtLeast(1)
        val aspectDelta = ((w - r0 - r4).toFloat() / contentH.toFloat()) - 1.0f

        if (q0 != q4 || q2 != q6 || abs(aspectDelta) >= 0.21f) {
            if (abs(aspectDelta) <= 0.1f) return SHAPE_IRREGULAR_CLASS
            return if (q0 + q4 > q2 + q6) {
                if (q1 == q7 && q3 == q5) SHAPE_WIDE_RECT_CLASS else SHAPE_IRREGULAR_CLASS
            } else {
                if (q1 == q3 && q7 == q5) SHAPE_TALL_RECT_CLASS else SHAPE_IRREGULAR_CLASS
            }
        }

        val normalized = FloatArray(8)
        val wf = w.toFloat()
        for (i in 0 until 8 step 2) normalized[i] = rays[i] / wf
        val half = wf / 2.0
        val diagCircleOffset = (half - Math.sin(Math.PI / 4.0) * half).toFloat()
        for (i in 1 until 8 step 2) normalized[i] = (rays[i] - diagCircleOffset) / wf

        var circleErr = 0f
        for (i in 0 until 7) {
            circleErr += abs(normalized[i] - normalized[(i * 2) % 8])
        }
        if (circleErr < 0.2f) return SHAPE_CIRCLE_CLASS

        val scaled = FloatArray(8) { rays[it] / wf }
        var squareErr = 0f
        var idx = 0
        while (idx < 8) {
            val a = scaled[idx]
            idx += 2
            squareErr += abs(a - scaled[idx % 8])
        }
        idx = 1
        while (idx < 8) {
            val a = scaled[idx]
            idx += 2
            squareErr += abs(a - scaled[idx % 8])
        }
        return if (squareErr < 0.4f) SHAPE_SQUIRCLE_CLASS else SHAPE_IRREGULAR_CLASS
    }

    private fun measureOpaqueBounds(bitmap: Bitmap, alphaThreshold: Int = 140): Rect {
        val w = bitmap.width
        val h = bitmap.height
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (Color.alpha(bitmap.getPixel(x, y)) >= alphaThreshold) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return Rect(0, 0, w - 1, h - 1)
        }
        return Rect(minX, minY, maxX, maxY)
    }

    private fun isSolidEdgeBox(bitmap: Bitmap, bounds: Rect): Boolean {
        val cw = (bounds.right - bounds.left + 1).coerceAtLeast(1)
        val ch = (bounds.bottom - bounds.top + 1).coerceAtLeast(1)
        if (cw < bitmap.width * 0.45f || ch < bitmap.height * 0.45f) return false

        val topY = (bounds.top + 2).coerceAtMost(bitmap.height - 1)
        val botY = (bounds.bottom - 2).coerceAtLeast(0)
        val leftX = (bounds.left + 2).coerceAtMost(bitmap.width - 1)
        val rightX = (bounds.right - 2).coerceAtLeast(0)

        var solidCount = 0
        var total = 0
        for (i in 0..4) {
            val frac = 0.25f + i * 0.125f
            val x = (bounds.left + cw * frac).toInt().coerceIn(0, bitmap.width - 1)
            val y = (bounds.top + ch * frac).toInt().coerceIn(0, bitmap.height - 1)
            if (Color.alpha(bitmap.getPixel(x, topY)) >= 200) solidCount++
            if (Color.alpha(bitmap.getPixel(x, botY)) >= 200) solidCount++
            if (Color.alpha(bitmap.getPixel(leftX, y)) >= 200) solidCount++
            if (Color.alpha(bitmap.getPixel(rightX, y)) >= 200) solidCount++
            total += 4
        }
        return solidCount >= (total * 0.85f).toInt()
    }

    private fun hasSolidCorners(bitmap: Bitmap, bounds: Rect): Boolean {
        val cw = (bounds.right - bounds.left + 1).coerceAtLeast(1)
        val ch = (bounds.bottom - bounds.top + 1).coerceAtLeast(1)
        val dx = (cw * 0.08f).toInt().coerceAtLeast(2)
        val dy = (ch * 0.08f).toInt().coerceAtLeast(2)
        val pts = arrayOf(
            bounds.left + dx to bounds.top + dy,
            bounds.right - dx to bounds.top + dy,
            bounds.right - dx to bounds.bottom - dy,
            bounds.left + dx to bounds.bottom - dy
        )
        return pts.all { (px, py) ->
            Color.alpha(bitmap.getPixel(px.coerceIn(0, bitmap.width - 1), py.coerceIn(0, bitmap.height - 1))) >= 180
        }
    }

    private fun sampleRayColors(bitmap: Bitmap, rays: IntArray): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        fun safePixel(x: Int, y: Int) = bitmap.getPixel(x.coerceIn(0, w - 1), y.coerceIn(0, h - 1))
        return intArrayOf(
            safePixel(rays[0], h / 2),
            safePixel(rays[1], rays[1]),
            safePixel(w / 2, rays[2]),
            safePixel(w - 1 - rays[3], rays[3]),
            safePixel(w - 1 - rays[4], h / 2),
            safePixel(w - 1 - rays[5], h - 1 - rays[5]),
            safePixel(w / 2, h - 1 - rays[6]),
            safePixel(rays[7], h - 1 - rays[7])
        )
    }

    /**
     * Port of Smart Launcher 6 vs5.a border HSV variance check across the 8 boundary hit points.
     */
    private fun computeBorderHsvVariance(bitmap: Bitmap, rays: IntArray): Int {
        val colors = sampleRayColors(bitmap, rays)
        val hsv1 = FloatArray(3)
        val hsv2 = FloatArray(3)
        var sum = 0
        for (i in 0 until 7) {
            Color.colorToHSV(colors[i], hsv1)
            Color.colorToHSV(colors[i + 1], hsv2)
            sum += (abs(hsv1[1] - hsv2[1]) * 100f + abs(hsv1[0] - hsv2[0])).toInt()
        }
        return sum
    }

    private fun computeMedianBorderColor(bitmap: Bitmap, rays: IntArray): Int {
        val colors = sampleRayColors(bitmap, rays).filter { Color.alpha(it) >= 200 }
        if (colors.isEmpty()) return Color.WHITE
        val r = colors.map { Color.red(it) }.sorted()[colors.size / 2]
        val g = colors.map { Color.green(it) }.sorted()[colors.size / 2]
        val b = colors.map { Color.blue(it) }.sorted()[colors.size / 2]
        return Color.rgb(r, g, b)
    }

    private fun paintQuadrantEdgeBacking(canvas: Canvas, probe: Bitmap, bounds: Rect, size: Int) {
        val w = probe.width
        val h = probe.height
        val cw = (bounds.right - bounds.left + 1).coerceAtLeast(1)
        val ch = (bounds.bottom - bounds.top + 1).coerceAtLeast(1)
        val cx = bounds.centerX().toFloat()
        val cy = bounds.centerY().toFloat()
        val paint = Paint()

        fun sampleFirstOpaque(xStart: Float, yStart: Float): Int {
            val steps = (max(cw, ch) / 4).coerceAtLeast(4)
            for (step in 0..steps) {
                val t = step.toFloat() / steps.toFloat()
                val px = (xStart + (cx - xStart) * t).toInt().coerceIn(0, w - 1)
                val py = (yStart + (cy - yStart) * t).toInt().coerceIn(0, h - 1)
                val c = probe.getPixel(px, py)
                if (Color.alpha(c) >= 220) return Color.rgb(Color.red(c), Color.green(c), Color.blue(c))
            }
            return Color.WHITE
        }

        val half = size / 2f
        val xLeft = bounds.left + cw * 0.22f
        val xRight = bounds.right - cw * 0.22f
        val yTop = bounds.top + ch * 0.04f
        val yBot = bounds.bottom - ch * 0.04f

        paint.color = sampleFirstOpaque(xLeft, yTop)
        canvas.drawRect(0f, 0f, half, half, paint)
        paint.color = sampleFirstOpaque(xRight, yTop)
        canvas.drawRect(half, 0f, size.toFloat(), half, paint)
        paint.color = sampleFirstOpaque(xLeft, yBot)
        canvas.drawRect(0f, half, half, size.toFloat(), paint)
        paint.color = sampleFirstOpaque(xRight, yBot)
        canvas.drawRect(half, half, size.toFloat(), size.toFloat(), paint)
    }

    /**
     * Port of Smart Launcher 6 vs5.a Palette + Luminance plate selection:
     * dominant luminance < 0.6 -> White (#FFFFFF), >= 0.6 -> Charcoal (#FF1C1C1C), empty -> #FF888888.
     */
    private fun computeContrastBackingColor(bitmap: Bitmap): Int {
        val dominant = extractDominantColor(bitmap) ?: return Color.parseColor("#FF888888")
        val luminance = (0.2126 * Color.red(dominant) +
            0.7152 * Color.green(dominant) +
            0.0722 * Color.blue(dominant)) / 255.0
        return if (luminance < 0.60) Color.WHITE else Color.parseColor("#FF1C1C1C")
    }

    private fun extractDominantColor(bitmap: Bitmap): Int? {
        val buckets = HashMap<Int, IntArray>(64)
        val step = max(1, bitmap.width / 32)
        for (y in 0 until bitmap.height step step) {
            for (x in 0 until bitmap.width step step) {
                val c = bitmap.getPixel(x, y)
                if (Color.alpha(c) < 128) continue
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val key = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
                val acc = buckets.getOrPut(key) { intArrayOf(0, 0, 0, 0) }
                acc[0]++
                acc[1] += r
                acc[2] += g
                acc[3] += b
            }
        }
        val best = buckets.values.maxByOrNull { it[0] } ?: return null
        if (best[0] == 0) return null
        return Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0])
    }
}
