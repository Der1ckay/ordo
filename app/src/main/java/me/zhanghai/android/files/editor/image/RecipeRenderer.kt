/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class ImageSize(val width: Int, val height: Int)

fun interface PixelTileSink {
    fun write(y: Int, height: Int, linearRgba: FloatArray)
}

interface LinearPixelSource {
    val size: ImageSize
    fun read(x: Int, y: Int, destination: FloatArray)
}

/** Deterministic CPU renderer. It evaluates and writes bands without allocating intermediate full images. */
object RecipeRenderer {
    fun render(
        input: PixelBuffer,
        recipe: EditRecipe,
        requestedSize: ImageSize? = null,
        tileHeight: Int = 64,
        lutResolver: LutResolver? = null,
        onMissingLut: (String) -> Unit = {}
    ): PixelBuffer {
        val source = object : LinearPixelSource {
            override val size = ImageSize(input.width, input.height)
            override fun read(x: Int, y: Int, destination: FloatArray) = input.copyPixel(x, y, destination)
        }
        val dimensions = outputSize(source.size, recipe, requestedSize)
        val output = FloatArray(dimensions.width * dimensions.height * 4)
        renderTo(source, recipe, requestedSize, tileHeight, lutResolver = lutResolver,
            onMissingLut = onMissingLut) { y, height, pixels ->
            pixels.copyInto(output, y * dimensions.width * 4, 0, height * dimensions.width * 4)
        }
        return PixelBuffer(dimensions.width, dimensions.height, output)
    }

    fun renderTo(
        source: LinearPixelSource,
        recipe: EditRecipe,
        requestedSize: ImageSize? = null,
        tileHeight: Int = 64,
        shouldCancel: () -> Boolean = { false },
        onProgress: (Float) -> Unit = {},
        lutResolver: LutResolver? = null,
        onMissingLut: (String) -> Unit = {},
        sink: PixelTileSink
    ) {
        require(tileHeight > 0)
        var node: Node = SourceNode(source)
        recipe.operations.forEach { node = node.then(it, lutResolver, onMissingLut) }
        requestedSize?.takeIf { it != node.size }?.let { node = ResizeNode(node, it) }
        val pixel = FloatArray(4)
        var top = 0
        while (top < node.size.height) {
            if (shouldCancel()) throw java.util.concurrent.CancellationException("Image render cancelled")
            val rows = minOf(tileHeight, node.size.height - top)
            val tile = FloatArray(node.size.width * rows * 4)
            for (row in 0 until rows) for (x in 0 until node.size.width) {
                node.read(x.toDouble(), (top + row).toDouble(), pixel)
                pixel.copyInto(tile, (row * node.size.width + x) * 4)
            }
            sink.write(top, rows, tile)
            top += rows
            onProgress(top.toFloat() / node.size.height)
        }
    }

    fun outputSize(inputSize: ImageSize, recipe: EditRecipe, requestedSize: ImageSize? = null): ImageSize {
        requestedSize?.let { require(it.width.toLong() * it.height <= MAX_RENDER_PIXELS) { "Requested size too large" } }
        val blank = object : LinearPixelSource { override val size = inputSize; override fun read(x: Int, y: Int, destination: FloatArray) = destination.fill(0f) }
        var node: Node = SourceNode(blank)
        recipe.operations.filter { it is CropOperation || it is RotateOperation || it is FlipOperation }
            .forEach { node = node.then(it) }
        return requestedSize ?: node.size
    }

    /** Stable representation useful for caches and deterministic JVM tests. */
    fun deterministicBytes(buffer: PixelBuffer): ByteArray = ByteBuffer.allocate(8 + buffer.pixels.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply {
        putInt(buffer.width); putInt(buffer.height); buffer.pixels.forEach(::putFloat)
    }.array()
}

private interface Node {
    val size: ImageSize
    fun read(x: Double, y: Double, destination: FloatArray)
}

private class SourceNode(private val source: LinearPixelSource) : Node {
    override val size = source.size
    override fun read(x: Double, y: Double, destination: FloatArray) {
        if (x < 0.0 || y < 0.0 || x >= size.width || y >= size.height) { destination.fill(0f); return }
        val ix = x.toInt(); val iy = y.toInt()
        if (ix in 0 until size.width && iy in 0 until size.height) source.read(ix, iy, destination) else destination.fill(0f)
    }
}

private fun Node.then(
    operation: EditOperation,
    lutResolver: LutResolver? = null,
    onMissingLut: (String) -> Unit = {}
): Node = when (operation) {
    is CropOperation -> CropNode(this, operation)
    is FlipOperation -> FlipNode(this, operation)
    is RotateOperation -> {
        var node = this
        repeat(((operation.quarterTurns % 4) + 4) % 4) { node = QuarterRotateNode(node) }
        if (abs(operation.angleDegrees % 360f) > 0.000001f) FreeRotateNode(node, operation.angleDegrees, operation.cropToFit) else node
    }
    is LocalAdjustmentOperation ->
        if (operation.visible) LocalAdjustmentNode(this, operation, lutResolver, onMissingLut) else this
    is HealOperation -> HealNode(this, operation)
    is VignetteOperation -> if (operation.amount == 0f) this else VignetteNode(this, operation)
    is GrainOperation -> if (operation.amount == 0f) this else GrainNode(this, operation)
    is SharpenOperation -> if (operation.amount == 0f) this else SharpenNode(this, operation)
    is NoiseReductionOperation -> if (operation.isIdentity) this else NoiseReductionNode(this, operation)
    is LocalContrastOperation -> if (operation.isIdentity) this else LocalContrastNode(this, operation)
    is UnknownOperation -> this
    else -> ColorNode(this, operation, lutResolver, onMissingLut)
}

private class HealNode(private val previous: Node, operation: HealOperation) : Node {
    override val size = previous.size
    private val sourcePixel = FloatArray(4)
    private val healedPixel = FloatArray(4)
    private val strokeGridLongSide = max(
        MIN_HEAL_GRID_LONG_SIDE,
        (MAX_HEAL_GRID_LONG_SIDE / sqrt(operation.strokes.size.coerceAtLeast(1).toDouble())).toInt()
    )
    private val bounds = operation.strokes.map(::strokeBounds)
    private val strokes = cachedStrokes(operation) { prepareStrokes(operation) }

    private fun prepareStrokes(operation: HealOperation) = operation.strokes.mapIndexed { index, stroke ->
        val mask = BrushMask(listOf(stroke)).prepare(size.width, size.height, strokeGridLongSide)
        val geometry = StrokeGeometry(stroke, size)
        val ring = ringSamples(geometry, mask)
        // What the surroundings predict inside the stroke; a source must agree with it, not only with the ring.
        val expected = CorrectionField(bounds[index], geometry.ringWidth, ringColours(ring))
        val interior = interiorSamples(bounds[index], mask, expected)
        val match = findMatch(index, bounds[index], ring, interior)
        // No source fits (a stroke across a hard edge between smooth surfaces): fill smoothly from the ring
        // instead of pasting a patch. Texture is excluded, there a shifted copy is the right answer even
        // though no shift scores well.
        val variance = ringVariance(ring)
        val smooth = match.score > max(HEAL_SMOOTH_FLOOR, HEAL_SMOOTH_SHARE * variance) &&
            ringGradientEnergy(ring) < HEAL_SMOOTH_GRADIENT_SHARE * variance
        val inpaint = if (!smooth) null else {
            val split = splitFill(bounds[index], geometry.ringWidth, ring)
            // Coarse to fine: the structure settles on a grid where the stroke is a few patches wide, every finer
            // grid starts from the coarser result.
            val longSide = max(bounds[index].width, bounds[index].height)
            val finest = max(1, ceil(longSide.toDouble() / INPAINT_MAX_SIDE).toInt())
            var scale = finest
            while (longSide / scale > INPAINT_COARSE_SIDE) scale *= 2
            var fill: Inpaint? = null
            while (scale >= finest) {
                val coarser = fill
                fill = inpaint(bounds[index], mask, scale) { x, y, destination ->
                    when {
                        coarser != null -> coarser.valueAt(x, y, destination)
                        split != null -> split.valueAt(x, y, destination)
                        else -> expected.valueAt(x, y, destination)
                    }
                } ?: fill
                scale /= 2
            }
            fill
        }
        PreparedHealStroke(
            mask, match.dx, match.dy,
            if (smooth) expected else CorrectionField(bounds[index], geometry.ringWidth, correctionSamples(ring, match)),
            inpaint
        )
    }

    /**
     * The prepared strokes (source search, correction fields, inpainting) are the expensive part and depend only on
     * the operation, the size and the picture beneath, so the live preview keeps them across renders instead of
     * repeating the work for every adjustment step. The picture is identified by a grid of sampled pixels plus the
     * pixels around every stroke; a stale entry could only paste one picture's surroundings into another, and only
     * if both agree on all those samples.
     */
    private fun cachedStrokes(operation: HealOperation, prepare: () -> List<PreparedHealStroke>): List<PreparedHealStroke> {
        val key = HealCacheKey(operation, size, fingerprint())
        synchronized(healCache) { healCache[key]?.let { return it } }
        val prepared = prepare()
        synchronized(healCache) { healCache[key] = prepared }
        return prepared
    }

    private fun fingerprint(): Long {
        val pixel = FloatArray(4)
        var hash = -3750763034362895579L
        fun mix(x: Double, y: Double) {
            previous.read(x, y, pixel)
            for (channel in 0..2) hash = (hash xor pixel[channel].toBits().toLong()) * 1099511628211L
        }
        for (row in 0 until FINGERPRINT_GRID) for (column in 0 until FINGERPRINT_GRID) {
            mix((size.width - 1) * (column + .5) / FINGERPRINT_GRID, (size.height - 1) * (row + .5) / FINGERPRINT_GRID)
        }
        for (bound in bounds) {
            for (step in 0 until FINGERPRINT_GRID) {
                val t = (step + .5) / FINGERPRINT_GRID
                mix(bound.left + (bound.width - 1) * t, bound.top.toDouble())
                mix(bound.left + (bound.width - 1) * t, bound.bottom.toDouble())
                mix(bound.left.toDouble(), bound.top + (bound.height - 1) * t)
                mix(bound.right.toDouble(), bound.top + (bound.height - 1) * t)
            }
        }
        return hash
    }

    private data class HealCacheKey(val operation: HealOperation, val size: ImageSize, val fingerprint: Long)

    override fun read(x: Double, y: Double, destination: FloatArray) {
        previous.read(x, y, sourcePixel)
        sourcePixel.copyInto(destination)
        strokes.forEachIndexed { index, stroke ->
            // Most pixels lie outside every stroke; skip the mask lookup there.
            val bound = bounds[index]
            if (x < bound.left || x > bound.right + 1 || y < bound.top || y > bound.bottom + 1) return@forEachIndexed
            val coverage = stroke.mask.valueAtNormalized(
                ((x + .5) / size.width).toFloat(), ((y + .5) / size.height).toFloat()
            )
            if (coverage <= 0f) return@forEachIndexed
            if (stroke.inpaint != null) {
                stroke.inpaint.valueAt(x, y, healedPixel)
                correctionPixel.fill(0f)
            } else {
                previous.read(x + stroke.dx, y + stroke.dy, healedPixel)
                stroke.correction.valueAt(x, y, correctionPixel)
            }
            for (channel in 0..2) {
                val value = healedPixel[channel] + correctionPixel[channel]
                destination[channel] += (value - destination[channel]) * coverage
            }
        }
        destination[3] = sourcePixel[3]
    }

    private val correctionPixel = FloatArray(3)

    private fun findMatch(index: Int, target: StrokeBounds, ring: List<RingSample>, interior: List<InteriorSample>): HealMatch {
        if (ring.isEmpty()) return HealMatch(0, 0, Double.POSITIVE_INFINITY)
        val tested = HashSet<Long>()
        val coarse = ArrayList<HealMatch>()
        // Distances start from the short side too: the best source for a thin stroke along an edge is the
        // neighbouring piece of that edge, one stroke width away, not a full stroke length away.
        for (side in intArrayOf(min(target.width, target.height), max(target.width, target.height)))
            for (distanceMultiplier in HEAL_DISTANCE_MULTIPLIERS) {
            val distance = side * distanceMultiplier
            for (direction in 0 until HEAL_DIRECTIONS) {
                val angle = 2.0 * Math.PI * direction / HEAL_DIRECTIONS
                val dx = (cos(angle) * distance).roundToInt()
                val dy = (sin(angle) * distance).roundToInt()
                evaluateCandidate(index, target, ring, interior, dx, dy, tested)?.let(coarse::add)
            }
            }
        if (coarse.isEmpty()) return HealMatch(0, 0, Double.POSITIVE_INFINITY)
        val bestCoarse = coarse.sortedBy { it.score }.take(HEAL_REFINED_CANDIDATES)
        var best = bestCoarse.first()
        for (candidate in bestCoarse) {
            for (offsetY in -HEAL_REFINEMENT_RADIUS..HEAL_REFINEMENT_RADIUS) {
                for (offsetX in -HEAL_REFINEMENT_RADIUS..HEAL_REFINEMENT_RADIUS) {
                    val refined = evaluateCandidate(
                        index, target, ring, interior, candidate.dx + offsetX, candidate.dy + offsetY, tested
                    ) ?: continue
                    if (refined.score < best.score) best = refined
                }
            }
        }
        return best
    }

    private fun evaluateCandidate(
        index: Int,
        target: StrokeBounds,
        ring: List<RingSample>,
        interior: List<InteriorSample>,
        dx: Int,
        dy: Int,
        tested: MutableSet<Long>
    ): HealMatch? {
        val key = (dx.toLong() shl 32) xor (dy.toLong() and 0xffffffffL)
        if (!tested.add(key) || dx == 0 && dy == 0 || !sourceFits(target, dx, dy) ||
            bounds.indices.any { it != index && bounds[it].intersects(target, dx, dy) } ||
            target.intersects(target, dx, dy)) return null
        return scoreCandidate(ring, interior, dx, dy)
    }

    private fun scoreCandidate(ring: List<RingSample>, interior: List<InteriorSample>, dx: Int, dy: Int): HealMatch? {
        val candidatePixel = FloatArray(4)
        val gradientPixels = Array(4) { FloatArray(4) }
        val candidateGradient = DoubleArray(2)
        val costs = DoubleArray(ring.size)
        var count = 0
        for (sample in ring) {
            val sourceX = sample.x + dx
            val sourceY = sample.y + dy
            if (sourceX !in 0 until size.width || sourceY !in 0 until size.height) continue
            previous.read(sourceX.toDouble(), sourceY.toDouble(), candidatePixel)
            val red = sample.red - candidatePixel[0]
            val green = sample.green - candidatePixel[1]
            val blue = sample.blue - candidatePixel[2]
            val luminance = sample.luminance - linearLuminance(candidatePixel)
            gradientAt(sourceX, sourceY, gradientPixels, candidateGradient)
            val gradientX = sample.gradientX - candidateGradient[0]
            val gradientY = sample.gradientY - candidateGradient[1]
            val gradientSquared = gradientX * gradientX + gradientY * gradientY
            costs[count++] = red * red + green * green + blue * blue +
                LUMINANCE_WEIGHT * luminance * luminance +
                GRADIENT_WEIGHT * min(gradientSquared, ROBUST_GRADIENT_LIMIT)
        }
        if (count < max(MIN_HEAL_RING_SAMPLES, ring.size / 2)) return null
        // A trimmed mean: the few ring samples that still touch the blemish itself (a mast under the painted
        // antenna) must not steer the search, while a source that misses a whole surface still pays in full.
        java.util.Arrays.sort(costs, 0, count)
        val kept = max(1, (count * HEAL_KEPT_SAMPLE_SHARE).toInt())
        var score = 0.0
        for (index in 0 until kept) score += costs[index]
        score /= kept
        // The pasted interior must look like what the ring predicts, so a patch with foreign content loses even
        // when its own border happens to match.
        var interiorCost = 0.0
        var interiorCount = 0
        for (sample in interior) {
            val sourceX = sample.x + dx
            val sourceY = sample.y + dy
            if (sourceX !in 0 until size.width || sourceY !in 0 until size.height) continue
            previous.read(sourceX.toDouble(), sourceY.toDouble(), candidatePixel)
            val red = sample.red - candidatePixel[0]
            val green = sample.green - candidatePixel[1]
            val blue = sample.blue - candidatePixel[2]
            interiorCost += red * red + green * green + blue * blue
            interiorCount++
        }
        if (interiorCount > 0) score += INTERIOR_WEIGHT * interiorCost / interiorCount
        return HealMatch(dx, dy, score)
    }

    private fun interiorSamples(bounds: StrokeBounds, mask: PreparedMask, expected: CorrectionField): List<InteriorSample> {
        val step = max(1, ceil(sqrt(bounds.width.toDouble() * bounds.height / MAX_HEAL_INTERIOR_SAMPLES)).toInt())
        val predicted = FloatArray(3)
        val samples = ArrayList<InteriorSample>()
        var y = bounds.top
        while (y <= bounds.bottom) {
            var x = bounds.left
            while (x <= bounds.right) {
                if (mask.valueAt(x, y) >= .5f) {
                    expected.valueAt(x.toDouble(), y.toDouble(), predicted)
                    samples += InteriorSample(x, y, predicted[0], predicted[1], predicted[2])
                }
                x += step
            }
            y += step
        }
        return samples
    }

    private fun ringSamples(geometry: StrokeGeometry, mask: PreparedMask): List<RingSample> {
        val coordinates = LinkedHashSet<Long>()
        val attempts = MAX_HEAL_RING_SAMPLES * RING_ATTEMPT_MULTIPLIER
        if (geometry.totalLength == 0.0) {
            for (index in 0 until attempts) {
                val angle = 2.0 * Math.PI * index / attempts
                val band = index % RING_DEPTHS
                val distance = geometry.radius + geometry.ringDistance(band)
                addRingCoordinate(
                    geometry.centerX + cos(angle) * distance,
                    geometry.centerY + sin(angle) * distance,
                    mask,
                    coordinates
                )
            }
        } else {
            for (index in 0 until attempts) {
                val along = (index + .5) / attempts * geometry.totalLength
                val location = geometry.locationAt(along)
                val side = if (index and 1 == 0) -1.0 else 1.0
                val distance = geometry.radius + geometry.ringDistance(index % RING_DEPTHS)
                addRingCoordinate(
                    location.x - location.dy * side * distance / location.length,
                    location.y + location.dx * side * distance / location.length,
                    mask,
                    coordinates
                )
            }
            for (endpoint in listOf(geometry.points.first(), geometry.points.last())) {
                for (index in 0 until RING_ENDPOINT_ATTEMPTS) {
                    val angle = 2.0 * Math.PI * index / RING_ENDPOINT_ATTEMPTS
                    val distance = geometry.radius + geometry.ringDistance(index % RING_DEPTHS)
                    addRingCoordinate(
                        endpoint.x + cos(angle) * distance,
                        endpoint.y + sin(angle) * distance,
                        mask,
                        coordinates
                    )
                }
            }
        }
        val selected = if (coordinates.size <= MAX_HEAL_RING_SAMPLES) coordinates.toList() else {
            val all = coordinates.toList()
            List(MAX_HEAL_RING_SAMPLES) { all[it * all.size / MAX_HEAL_RING_SAMPLES] }
        }
        val pixel = FloatArray(4)
        val gradientPixels = Array(4) { FloatArray(4) }
        val gradient = DoubleArray(2)
        return selected.map { packed ->
            val x = (packed shr 32).toInt()
            val y = packed.toInt()
            previous.read(x.toDouble(), y.toDouble(), pixel)
            gradientAt(x, y, gradientPixels, gradient)
            RingSample(
                x, y, pixel[0], pixel[1], pixel[2], linearLuminance(pixel),
                gradient[0], gradient[1]
            )
        }
    }

    private fun addRingCoordinate(
        x: Double,
        y: Double,
        mask: PreparedMask,
        coordinates: MutableSet<Long>
    ) {
        val pixelX = floor(x).toInt()
        val pixelY = floor(y).toInt()
        if (pixelX !in 0 until size.width || pixelY !in 0 until size.height ||
            mask.valueAt(pixelX, pixelY) > HEAL_RING_COVERAGE_LIMIT) return
        coordinates += (pixelX.toLong() shl 32) xor (pixelY.toLong() and 0xffffffffL)
    }

    private fun ringColours(ring: List<RingSample>): List<CorrectionSample> = ring.map { sample ->
        CorrectionSample(sample.x.toDouble(), sample.y.toDouble(), floatArrayOf(sample.red, sample.green, sample.blue))
    }

    /** Mean squared colour and luminance spread of the ring, the same units as a candidate score. */
    private fun ringVariance(ring: List<RingSample>): Double {
        if (ring.isEmpty()) return 0.0
        val meanRed = ring.sumOf { it.red.toDouble() } / ring.size
        val meanGreen = ring.sumOf { it.green.toDouble() } / ring.size
        val meanBlue = ring.sumOf { it.blue.toDouble() } / ring.size
        val meanLuminance = ring.sumOf { it.luminance.toDouble() } / ring.size
        return ring.sumOf {
            val red = it.red - meanRed; val green = it.green - meanGreen; val blue = it.blue - meanBlue
            val luminance = it.luminance - meanLuminance
            red * red + green * green + blue * blue + LUMINANCE_WEIGHT * luminance * luminance
        } / ring.size
    }

    /** Mean squared luminance gradient on the ring: small for smooth surfaces with one edge, large for texture. */
    private fun ringGradientEnergy(ring: List<RingSample>): Double =
        if (ring.isEmpty()) 0.0 else ring.sumOf { it.gradientX * it.gradientX + it.gradientY * it.gradientY } / ring.size

    private fun correctionSamples(ring: List<RingSample>, match: HealMatch): List<CorrectionSample> {
        if (!match.score.isFinite()) return emptyList()
        val source = FloatArray(4)
        return ring.mapNotNull { sample ->
            val sourceX = sample.x + match.dx
            val sourceY = sample.y + match.dy
            if (sourceX !in 0 until size.width || sourceY !in 0 until size.height) return@mapNotNull null
            previous.read(sourceX.toDouble(), sourceY.toDouble(), source)
            CorrectionSample(
                sample.x.toDouble(), sample.y.toDouble(),
                floatArrayOf(sample.red - source[0], sample.green - source[1], sample.blue - source[2])
            )
        }
    }

    private fun gradientAt(
        x: Int,
        y: Int,
        pixels: Array<FloatArray>,
        destination: DoubleArray
    ) {
        val left = pixels[0]
        val right = pixels[1]
        val top = pixels[2]
        val bottom = pixels[3]
        previous.read((x - 1).coerceAtLeast(0).toDouble(), y.toDouble(), left)
        previous.read((x + 1).coerceAtMost(size.width - 1).toDouble(), y.toDouble(), right)
        previous.read(x.toDouble(), (y - 1).coerceAtLeast(0).toDouble(), top)
        previous.read(x.toDouble(), (y + 1).coerceAtMost(size.height - 1).toDouble(), bottom)
        destination[0] = ((linearLuminance(right) - linearLuminance(left)) * .5f).toDouble()
        destination[1] = ((linearLuminance(bottom) - linearLuminance(top)) * .5f).toDouble()
    }

    private fun strokeBounds(stroke: BrushStroke): StrokeBounds {
        val radius = stroke.size * minOf(size.width, size.height) / 2f
        return StrokeBounds(
            (stroke.points.minOf { it.x } * size.width - radius).toInt().coerceAtLeast(0),
            (stroke.points.minOf { it.y } * size.height - radius).toInt().coerceAtLeast(0),
            (stroke.points.maxOf { it.x } * size.width + radius).toInt().coerceAtMost(size.width - 1),
            (stroke.points.maxOf { it.y } * size.height + radius).toInt().coerceAtMost(size.height - 1)
        )
    }

    private fun sourceFits(bounds: StrokeBounds, dx: Int, dy: Int) =
        bounds.left + dx >= 0 && bounds.top + dy >= 0 &&
            bounds.right + dx < size.width && bounds.bottom + dy < size.height

    private data class StrokeBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left + 1
        val height get() = bottom - top + 1
        fun intersects(other: StrokeBounds, dx: Int, dy: Int): Boolean =
            other.left + dx <= right && other.right + dx >= left &&
                other.top + dy <= bottom && other.bottom + dy >= top
    }

    private fun linearLuminance(pixel: FloatArray) =
        .2126f * pixel[0] + .7152f * pixel[1] + .0722f * pixel[2]

    private data class HealMatch(val dx: Int, val dy: Int, val score: Double)
    private data class PreparedHealStroke(
        val mask: PreparedMask, val dx: Int, val dy: Int, val correction: CorrectionField, val inpaint: Inpaint?
    )

    /**
     * Fills a stroke that no shifted copy can serve by growing the surrounding texture into it (PatchMatch: every
     * unknown pixel keeps the position of the known 7×7 patch that currently fits its neighbourhood best; the
     * positions improve by propagation from neighbours and a shrinking random search, and the pixels become the
     * average of what the overlapping patches suggest). The ring fill passed in is the starting estimate, so a
     * split edge is continued rather than invented. Large strokes work on a coarser grid that the reader samples
     * bilinearly. Everything is seeded and ordered deterministically.
     */
    private fun inpaint(bounds: StrokeBounds, mask: PreparedMask, scale: Int, initial: (Double, Double, FloatArray) -> Unit): Inpaint? {
        val longSide = max(bounds.width, bounds.height)
        val margin = INPAINT_PATCH_RADIUS + longSide / scale / 2
        val left = max(0, bounds.left - margin * scale)
        val top = max(0, bounds.top - margin * scale)
        val right = min(size.width - 1, bounds.right + margin * scale)
        val bottom = min(size.height - 1, bounds.bottom + margin * scale)
        val gridWidth = (right - left) / scale + 1
        val gridHeight = (bottom - top) / scale + 1
        if (gridWidth < 2 * INPAINT_PATCH_RADIUS + 2 || gridHeight < 2 * INPAINT_PATCH_RADIUS + 2) return null
        val count = gridWidth * gridHeight
        val pixels = FloatArray(count * 3)
        val unknown = BooleanArray(count)
        val pixel = FloatArray(4)
        for (gy in 0 until gridHeight) for (gx in 0 until gridWidth) {
            val x = min(size.width - 1, left + gx * scale + scale / 2)
            val y = min(size.height - 1, top + gy * scale + scale / 2)
            val index = gy * gridWidth + gx
            if (mask.valueAt(x, y) > 0f) {
                unknown[index] = true
                initial(x.toDouble(), y.toDouble(), pixel)
            } else previous.read(x.toDouble(), y.toDouble(), pixel)
            pixel.copyInto(pixels, index * 3, 0, 3)
        }
        // Source patches must lie fully inside the grid and contain no unknown pixel.
        val radius = INPAINT_PATCH_RADIUS
        val sources = ArrayList<Int>()
        val validSource = BooleanArray(count)
        for (gy in radius until gridHeight - radius) for (gx in radius until gridWidth - radius) {
            var clean = true
            loop@ for (dy in -radius..radius) for (dx in -radius..radius) {
                if (unknown[(gy + dy) * gridWidth + gx + dx]) { clean = false; break@loop }
            }
            if (clean) { validSource[gy * gridWidth + gx] = true; sources += gy * gridWidth + gx }
        }
        val holes = (0 until count).filter { unknown[it] }
        if (sources.isEmpty() || holes.isEmpty()) return null
        var seed = INPAINT_SEED
        fun random(bound: Int): Int {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            return ((seed ushr 33) % bound).toInt()
        }
        fun distance(target: Int, source: Int, limit: Float): Float {
            val tx = target % gridWidth; val ty = target / gridWidth
            val sx = source % gridWidth; val sy = source / gridWidth
            var sum = 0f
            for (dy in -radius..radius) {
                val ty2 = (ty + dy).coerceIn(0, gridHeight - 1)
                for (dx in -radius..radius) {
                    val tx2 = (tx + dx).coerceIn(0, gridWidth - 1)
                    val t = (ty2 * gridWidth + tx2) * 3
                    val o = ((sy + dy) * gridWidth + sx + dx) * 3
                    val r = pixels[t] - pixels[o]; val g = pixels[t + 1] - pixels[o + 1]; val b = pixels[t + 2] - pixels[o + 2]
                    sum += r * r + g * g + b * b
                    if (sum >= limit) return sum
                }
            }
            return sum
        }
        val nearest = IntArray(count) { -1 }
        val best = FloatArray(count)
        for (hole in holes) {
            nearest[hole] = sources[random(sources.size)]
            best[hole] = distance(hole, nearest[hole], Float.MAX_VALUE)
        }
        fun offer(hole: Int, candidate: Int) {
            if (candidate < 0 || candidate >= count || !validSource[candidate]) return
            val d = distance(hole, candidate, best[hole])
            if (d < best[hole]) { best[hole] = d; nearest[hole] = candidate }
        }
        val searchRadius = max(gridWidth, gridHeight)
        val voted = FloatArray(count * 3)
        val votes = FloatArray(count)
        repeat(INPAINT_ITERATIONS) { iteration ->
            val order = if (iteration % 2 == 0) holes else holes.asReversed()
            val step = if (iteration % 2 == 0) 1 else -1
            for (hole in order) {
                best[hole] = distance(hole, nearest[hole], Float.MAX_VALUE)
                val x = hole % gridWidth; val y = hole / gridWidth
                // Propagation: what fits the neighbour, shifted by one, usually fits here.
                val sideways = hole - step
                if (x - step in 0 until gridWidth && nearest[sideways] >= 0) offer(hole, nearest[sideways] + step)
                val upwards = hole - step * gridWidth
                if (y - step in 0 until gridHeight && nearest[upwards] >= 0) offer(hole, nearest[upwards] + step * gridWidth)
                var range = searchRadius
                while (range >= 1) {
                    val nx = nearest[hole] % gridWidth + random(2 * range + 1) - range
                    val ny = nearest[hole] / gridWidth + random(2 * range + 1) - range
                    if (nx in 0 until gridWidth && ny in 0 until gridHeight) offer(hole, ny * gridWidth + nx)
                    range /= 2
                }
            }
            // Voting: every patch that covers an unknown pixel suggests the matching pixel of its source; patches
            // that fit well count more than poor ones, so one wrong match cannot stamp foreign content.
            voted.fill(0f); votes.fill(0f)
            val typical = holes.sumOf { best[it].toDouble() } / holes.size + 1e-6
            for (hole in holes) {
                val weight = (typical / (typical + best[hole])).toFloat()
                val x = hole % gridWidth; val y = hole / gridWidth
                val sx = nearest[hole] % gridWidth; val sy = nearest[hole] / gridWidth
                for (dy in -radius..radius) for (dx in -radius..radius) {
                    val px = x + dx; val py = y + dy
                    if (px !in 0 until gridWidth || py !in 0 until gridHeight) continue
                    val target = py * gridWidth + px
                    if (!unknown[target]) continue
                    val source = ((sy + dy) * gridWidth + sx + dx) * 3
                    voted[target * 3] += pixels[source] * weight
                    voted[target * 3 + 1] += pixels[source + 1] * weight
                    voted[target * 3 + 2] += pixels[source + 2] * weight
                    votes[target] += weight
                }
            }
            for (hole in holes) if (votes[hole] > 0f) for (channel in 0..2) pixels[hole * 3 + channel] = voted[hole * 3 + channel] / votes[hole]
        }
        return Inpaint(left, top, scale, gridWidth, gridHeight, pixels)
    }

    private class Inpaint(
        private val left: Int,
        private val top: Int,
        private val scale: Int,
        private val gridWidth: Int,
        private val gridHeight: Int,
        private val pixels: FloatArray
    ) {
        fun valueAt(x: Double, y: Double, destination: FloatArray) {
            val gx = ((x - left - scale / 2) / scale).coerceIn(0.0, gridWidth - 1.0)
            val gy = ((y - top - scale / 2) / scale).coerceIn(0.0, gridHeight - 1.0)
            val x0 = gx.toInt(); val y0 = gy.toInt()
            val x1 = min(x0 + 1, gridWidth - 1); val y1 = min(y0 + 1, gridHeight - 1)
            val fx = (gx - x0).toFloat(); val fy = (gy - y0).toFloat()
            for (channel in 0..2) {
                val top = pixels[(y0 * gridWidth + x0) * 3 + channel] * (1 - fx) + pixels[(y0 * gridWidth + x1) * 3 + channel] * fx
                val bottom = pixels[(y1 * gridWidth + x0) * 3 + channel] * (1 - fx) + pixels[(y1 * gridWidth + x1) * 3 + channel] * fx
                destination[channel] = top * (1 - fy) + bottom * fy
            }
        }
    }

    /**
     * The smooth fill for a stroke across a hard edge between two surfaces: the ring falls into two colour groups,
     * the straight line between the groups' positions continues the edge, and each side is filled from its own group
     * only, so the edge stays instead of turning into a blur. A ring with one colour group gives null.
     */
    private fun splitFill(bounds: StrokeBounds, ringWidth: Double, ring: List<RingSample>): SplitFill? {
        if (ring.size < 2 * MIN_HEAL_RING_SAMPLES) return null
        var centreA = colourOf(ring.minBy { it.luminance })
        var centreB = colourOf(ring.maxBy { it.luminance })
        var inA = BooleanArray(ring.size)
        repeat(SPLIT_ITERATIONS) {
            inA = BooleanArray(ring.size) { colourDistance(ring[it], centreA) <= colourDistance(ring[it], centreB) }
            centreA = meanColour(ring, inA, true) ?: return null
            centreB = meanColour(ring, inA, false) ?: return null
        }
        val countA = inA.count { it }
        val countB = ring.size - countA
        if (countA < ring.size * SPLIT_MIN_SHARE || countB < ring.size * SPLIT_MIN_SHARE) return null
        val within = ring.indices.sumOf { colourDistance(ring[it], if (inA[it]) centreA else centreB) } / ring.size
        val between = (0..2).sumOf { (centreA[it] - centreB[it]) * (centreA[it] - centreB[it]) }
        if (between < SPLIT_CONTRAST * within) return null
        // The edge line: the ring, walked around the stroke, switches group exactly twice for one edge; the line
        // through those two crossings continues the edge. Anything else (a corner, clutter) falls back to the
        // line between the two groups' position centroids.
        val centreX = ring.sumOf { it.x.toDouble() } / ring.size
        val centreY = ring.sumOf { it.y.toDouble() } / ring.size
        val ordered = ring.indices.sortedBy { atan2(ring[it].y - centreY, ring[it].x - centreX) }
        val labels = BooleanArray(ring.size) { position ->
            (-2..2).count { inA[ordered[(position + it + ring.size) % ring.size]] } >= 3
        }
        val crossings = labels.indices.filter { labels[it] != labels[(it + 1) % ring.size] }
        var nx: Double; var ny: Double; var offset: Double
        if (crossings.size == 2) {
            val (firstX, firstY) = crossings.map { position ->
                val a = ring[ordered[position]]; val b = ring[ordered[(position + 1) % ring.size]]
                Pair((a.x + b.x) / 2.0, (a.y + b.y) / 2.0)
            }.let { Pair(doubleArrayOf(it[0].first, it[1].first), doubleArrayOf(it[0].second, it[1].second)) }
            val length = hypot(firstX[1] - firstX[0], firstY[1] - firstY[0])
            if (length < 1.0) return null
            nx = -(firstY[1] - firstY[0]) / length
            ny = (firstX[1] - firstX[0]) / length
            offset = (firstX[0] + firstX[1]) / 2.0 * nx + (firstY[0] + firstY[1]) / 2.0 * ny
        } else {
            val ax = ring.indices.filter { inA[it] }.sumOf { ring[it].x.toDouble() } / countA
            val ay = ring.indices.filter { inA[it] }.sumOf { ring[it].y.toDouble() } / countA
            val bx = ring.indices.filter { !inA[it] }.sumOf { ring[it].x.toDouble() } / countB
            val by = ring.indices.filter { !inA[it] }.sumOf { ring[it].y.toDouble() } / countB
            val length = hypot(bx - ax, by - ay)
            if (length < 1.0) return null
            nx = (bx - ax) / length
            ny = (by - ay) / length
            // The threshold along the normal with the fewest samples on the wrong side.
            val projections = ring.indices.map { Pair(ring[it].x * nx + ring[it].y * ny, inA[it]) }.sortedBy { it.first }
            var wrong = countA
            var bestWrong = wrong
            offset = projections.first().first - 1.0
            for (index in projections.indices) {
                wrong += if (projections[index].second) -1 else 1
                if (wrong < bestWrong) {
                    bestWrong = wrong
                    val next = projections.getOrNull(index + 1)?.first ?: (projections[index].first + 2.0)
                    offset = (projections[index].first + next) / 2.0
                }
            }
        }
        // Group A lives on the negative side of the line.
        if (ring.indices.filter { inA[it] }.sumOf { ring[it].x * nx + ring[it].y * ny - offset } > 0) {
            nx = -nx; ny = -ny; offset = -offset
        }
        return SplitFill(
            nx, ny, offset,
            CorrectionField(bounds, ringWidth, ringColours(ring.filterIndexed { index, _ -> inA[index] })),
            CorrectionField(bounds, ringWidth, ringColours(ring.filterIndexed { index, _ -> !inA[index] }))
        )
    }

    private fun colourOf(sample: RingSample) = doubleArrayOf(sample.red.toDouble(), sample.green.toDouble(), sample.blue.toDouble())

    private fun colourDistance(sample: RingSample, centre: DoubleArray): Double {
        val red = sample.red - centre[0]; val green = sample.green - centre[1]; val blue = sample.blue - centre[2]
        return red * red + green * green + blue * blue
    }

    private fun meanColour(ring: List<RingSample>, inA: BooleanArray, wantA: Boolean): DoubleArray? {
        val mean = DoubleArray(3)
        var count = 0
        for (index in ring.indices) {
            if (inA[index] != wantA) continue
            mean[0] += ring[index].red; mean[1] += ring[index].green; mean[2] += ring[index].blue
            count++
        }
        if (count == 0) return null
        for (channel in 0..2) mean[channel] /= count
        return mean
    }

    private class SplitFill(
        private val nx: Double,
        private val ny: Double,
        private val offset: Double,
        private val below: CorrectionField,
        private val above: CorrectionField
    ) {
        private val other = FloatArray(3)
        fun valueAt(x: Double, y: Double, destination: FloatArray) {
            val distance = x * nx + y * ny - offset
            when {
                distance <= -SPLIT_SOFTNESS -> below.valueAt(x, y, destination)
                distance >= SPLIT_SOFTNESS -> above.valueAt(x, y, destination)
                else -> {
                    below.valueAt(x, y, destination)
                    above.valueAt(x, y, other)
                    val t = ((distance / SPLIT_SOFTNESS + 1.0) / 2.0).toFloat()
                    for (channel in 0..2) destination[channel] += (other[channel] - destination[channel]) * t
                }
            }
        }
    }
    private data class RingSample(
        val x: Int,
        val y: Int,
        val red: Float,
        val green: Float,
        val blue: Float,
        val luminance: Float,
        val gradientX: Double,
        val gradientY: Double
    )
    private data class CorrectionSample(val x: Double, val y: Double, val difference: FloatArray)
    private data class InteriorSample(val x: Int, val y: Int, val red: Float, val green: Float, val blue: Float)

    private class StrokeGeometry(stroke: BrushStroke, size: ImageSize) {
        val points = stroke.points.map {
            Point(it.x.toDouble() * size.width, it.y.toDouble() * size.height)
        }
        val radius = stroke.size.toDouble() * min(size.width, size.height) / 2.0
        val ringWidth = max(3.0, radius * .35)
        val centerX get() = points.first().x
        val centerY get() = points.first().y
        private val lengths = DoubleArray(max(0, points.size - 1)) { index ->
            hypot(points[index + 1].x - points[index].x, points[index + 1].y - points[index].y)
        }
        val totalLength = lengths.sum()

        fun ringDistance(band: Int) = .5 + (ringWidth - 1.25) * (band + 1.0) / RING_DEPTHS

        fun locationAt(distance: Double): PathLocation {
            var remaining = distance
            for (index in lengths.indices) {
                val length = lengths[index]
                if (length == 0.0) continue
                if (remaining <= length || index == lengths.lastIndex) {
                    val fraction = (remaining / length).coerceIn(0.0, 1.0)
                    val first = points[index]
                    val second = points[index + 1]
                    return PathLocation(
                        first.x + (second.x - first.x) * fraction,
                        first.y + (second.y - first.y) * fraction,
                        second.x - first.x,
                        second.y - first.y,
                        length
                    )
                }
                remaining -= length
            }
            return PathLocation(centerX, centerY, 1.0, 0.0, 1.0)
        }

        data class Point(val x: Double, val y: Double)
        data class PathLocation(val x: Double, val y: Double, val dx: Double, val dy: Double, val length: Double)
    }

    private class CorrectionField(
        private val bounds: StrokeBounds,
        ringWidth: Double,
        private val samples: List<CorrectionSample>
    ) {
        private val gridWidth: Int
        private val gridHeight: Int
        private val values: FloatArray

        init {
            var spacing = max(MIN_CORRECTION_GRID_SPACING, ringWidth / 2.0)
            val estimatedCells = ceil(bounds.width / spacing) * ceil(bounds.height / spacing)
            if (estimatedCells > MAX_CORRECTION_GRID_CELLS) {
                spacing *= sqrt(estimatedCells / MAX_CORRECTION_GRID_CELLS)
            }
            gridWidth = max(2, ceil((bounds.width - 1) / spacing).toInt() + 1)
            gridHeight = max(2, ceil((bounds.height - 1) / spacing).toInt() + 1)
            values = FloatArray(gridWidth * gridHeight * 3)
            if (samples.isNotEmpty()) {
                val nearestDistances = DoubleArray(CORRECTION_NEIGHBOURS)
                val nearestSamples = arrayOfNulls<CorrectionSample>(CORRECTION_NEIGHBOURS)
                for (gridY in 0 until gridHeight) for (gridX in 0 until gridWidth) {
                    val x = bounds.left + (bounds.width - 1.0) * gridX / (gridWidth - 1)
                    val y = bounds.top + (bounds.height - 1.0) * gridY / (gridHeight - 1)
                    interpolate(
                        x, y, values, (gridY * gridWidth + gridX) * 3,
                        nearestDistances, nearestSamples
                    )
                }
            }
        }

        fun valueAt(x: Double, y: Double, destination: FloatArray) {
            if (samples.isEmpty()) {
                destination.fill(0f)
                return
            }
            val gridX = if (bounds.width == 1) 0.0 else
                (x - bounds.left) * (gridWidth - 1) / (bounds.width - 1)
            val gridY = if (bounds.height == 1) 0.0 else
                (y - bounds.top) * (gridHeight - 1) / (bounds.height - 1)
            val left = floor(gridX).toInt().coerceIn(0, gridWidth - 1)
            val top = floor(gridY).toInt().coerceIn(0, gridHeight - 1)
            val right = (left + 1).coerceAtMost(gridWidth - 1)
            val bottom = (top + 1).coerceAtMost(gridHeight - 1)
            val fractionX = (gridX - left).coerceIn(0.0, 1.0).toFloat()
            val fractionY = (gridY - top).coerceIn(0.0, 1.0).toFloat()
            for (channel in 0..2) {
                val topValue = value(left, top, channel) +
                    (value(right, top, channel) - value(left, top, channel)) * fractionX
                val bottomValue = value(left, bottom, channel) +
                    (value(right, bottom, channel) - value(left, bottom, channel)) * fractionX
                destination[channel] = topValue + (bottomValue - topValue) * fractionY
            }
        }

        private fun interpolate(
            x: Double,
            y: Double,
            destination: FloatArray,
            offset: Int,
            nearestDistances: DoubleArray,
            nearestSamples: Array<CorrectionSample?>
        ) {
            nearestDistances.fill(Double.POSITIVE_INFINITY)
            nearestSamples.fill(null)
            for (sample in samples) {
                val dx = x - sample.x
                val dy = y - sample.y
                val distance = dx * dx + dy * dy
                if (distance >= nearestDistances.last()) continue
                var slot = nearestDistances.lastIndex
                while (slot > 0 && distance < nearestDistances[slot - 1]) {
                    nearestDistances[slot] = nearestDistances[slot - 1]
                    nearestSamples[slot] = nearestSamples[slot - 1]
                    slot--
                }
                nearestDistances[slot] = distance
                nearestSamples[slot] = sample
            }
            var weightSum = 0.0
            for (index in nearestSamples.indices) {
                val sample = nearestSamples[index] ?: break
                val weight = 1.0 / (nearestDistances[index] + 1.0)
                weightSum += weight
                for (channel in 0..2) destination[offset + channel] +=
                    (sample.difference[channel] * weight).toFloat()
            }
            if (weightSum != 0.0) for (channel in 0..2) destination[offset + channel] /= weightSum.toFloat()
        }

        private fun value(x: Int, y: Int, channel: Int) = values[(y * gridWidth + x) * 3 + channel]
    }

    private companion object {
        const val HEAL_CACHE_ENTRIES = 2
        const val FINGERPRINT_GRID = 16
        val healCache = object : LinkedHashMap<HealCacheKey, List<PreparedHealStroke>>(4, .75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<HealCacheKey, List<PreparedHealStroke>>) =
                size > HEAL_CACHE_ENTRIES
        }
        const val HEAL_DIRECTIONS = 32
        val HEAL_DISTANCE_MULTIPLIERS = FloatArray(9) { 1f + it * .25f }
        const val HEAL_REFINED_CANDIDATES = 3
        const val HEAL_REFINEMENT_RADIUS = 2
        const val MAX_HEAL_RING_SAMPLES = 400
        const val MIN_HEAL_RING_SAMPLES = 8
        const val RING_ATTEMPT_MULTIPLIER = 3
        const val RING_DEPTHS = 3
        const val RING_ENDPOINT_ATTEMPTS = 96
        const val HEAL_RING_COVERAGE_LIMIT = 0f
        const val ROBUST_GRADIENT_LIMIT = .04
        const val HEAL_KEPT_SAMPLE_SHARE = .85
        const val HEAL_SMOOTH_FLOOR = .003
        const val MAX_HEAL_INTERIOR_SAMPLES = 200
        const val INTERIOR_WEIGHT = 1.0
        const val HEAL_SMOOTH_SHARE = .3
        const val SPLIT_ITERATIONS = 6
        const val SPLIT_MIN_SHARE = .15
        const val SPLIT_CONTRAST = 4.0
        const val SPLIT_SOFTNESS = 1.0
        const val INPAINT_PATCH_RADIUS = 3
        const val INPAINT_ITERATIONS = 6
        const val INPAINT_MAX_SIDE = 320
        const val INPAINT_COARSE_SIDE = 24
        const val INPAINT_SEED = 0x5DEECE66DL
        const val HEAL_SMOOTH_GRADIENT_SHARE = .25
        const val LUMINANCE_WEIGHT = 2.0
        const val GRADIENT_WEIGHT = 2.0
        const val MIN_CORRECTION_GRID_SPACING = 2.0
        const val MAX_CORRECTION_GRID_CELLS = 4096.0
        const val CORRECTION_NEIGHBOURS = 8
        const val MAX_HEAL_GRID_LONG_SIDE = 2048
        const val MIN_HEAL_GRID_LONG_SIDE = 128
    }
}

private class VignetteNode(private val previous: Node, private val operation: VignetteOperation) : Node {
    override val size = previous.size
    override fun read(x: Double, y: Double, destination: FloatArray) {
        previous.read(x, y, destination)
        val multiplier = 2f.pow(operation.exposureAt(x, y, size.width, size.height))
        for (channel in 0..2) destination[channel] *= multiplier
    }
}

private class GrainNode(private val previous: Node, private val operation: GrainOperation) : Node {
    override val size = previous.size
    override fun read(x: Double, y: Double, destination: FloatArray) {
        previous.read(x, y, destination)
        val grain = operation.offsetAt(x, y, linearLuminance(destination[0], destination[1], destination[2]))
        for (channel in 0..2) destination[channel] += grain
    }
}

private class SharpenNode(private val previous: Node, private val operation: SharpenOperation) : Node {
    override val size = previous.size
    // The renderer walks the picture row by row, so a few cached rows of the previous node serve the whole
    // neighbourhood; without them every upstream node would run once per neighbour. One row more than the
    // neighbourhood is tall: a bilinear reader behind this node alternates between two centre rows.
    private val cachedRows = 2 * operation.extent + 2
    private val rows = Array(cachedRows) { FloatArray(size.width * 4) }
    private val rowIndex = IntArray(cachedRows) { Int.MIN_VALUE }
    private val pixel = FloatArray(4)
    private val sourcePixel = FloatArray(4)
    private val neighbour = FloatArray(4)

    private fun row(y: Int): FloatArray {
        val slot = y % cachedRows
        if (rowIndex[slot] != y) {
            val row = rows[slot]
            for (x in 0 until size.width) {
                previous.read(x.toDouble(), y.toDouble(), pixel)
                pixel.copyInto(row, x * 4)
            }
            rowIndex[slot] = y
        }
        return rows[slot]
    }

    override fun read(x: Double, y: Double, destination: FloatArray) {
        if (x < 0.0 || y < 0.0 || x >= size.width || y >= size.height) { destination.fill(0f); return }
        val ix = x.toInt(); val iy = y.toInt()
        row(iy).copyInto(sourcePixel, 0, ix * 4, ix * 4 + 4)
        operation.sharpenPixel(sourcePixel, destination, 0) { dx, dy ->
            val nx = (ix + dx).coerceIn(0, size.width - 1)
            row((iy + dy).coerceIn(0, size.height - 1)).copyInto(neighbour, 0, nx * 4, nx * 4 + 4)
            neighbour
        }
    }
}

private class NoiseReductionNode(private val previous: Node, operation: NoiseReductionOperation) : Node {
    override val size = previous.size
    private val pixel = FloatArray(4)
    private val reducer = NoiseReducer(operation, size.width, size.height) { y, row ->
        for (x in 0 until size.width) {
            previous.read(x.toDouble(), y.toDouble(), pixel)
            pixel.copyInto(row, x * 4)
        }
    }

    override fun read(x: Double, y: Double, destination: FloatArray) {
        if (x < 0.0 || y < 0.0 || x >= size.width || y >= size.height) { destination.fill(0f); return }
        reducer.read(x.toInt(), y.toInt(), destination)
    }
}

/** Reads the whole picture beneath once, up front, for its blurred maps; then one read per pixel. */
private class LocalContrastNode(private val previous: Node, operation: LocalContrastOperation) : Node {
    override val size = previous.size
    private val maps = run {
        val pixel = FloatArray(4)
        LocalContrastMaps(operation, size) { y, row ->
            for (x in 0 until size.width) {
                previous.read(x.toDouble(), y.toDouble(), pixel)
                pixel.copyInto(row, x * 4)
            }
        }
    }

    override fun read(x: Double, y: Double, destination: FloatArray) {
        previous.read(x, y, destination)
        if (x < 0.0 || y < 0.0 || x >= size.width || y >= size.height) return
        maps.adjust(x.toInt(), y.toInt(), destination)
    }
}

private class LocalAdjustmentNode(
    private val previous: Node,
    operation: LocalAdjustmentOperation,
    lutResolver: LutResolver?,
    onMissingLut: (String) -> Unit
) : Node {
    override val size = previous.size
    private val sourcePixel = FloatArray(4)
    private val first = FloatArray(4)
    private val second = FloatArray(4)
    private val mask = operation.mask.prepareCached(size.width, size.height)
    private val opacity = operation.opacity
    private val adjustments = operation.adjustments.map {
        it.preparePixelOperation(lutResolver, onMissingLut)
    }

    override fun read(x: Double, y: Double, destination: FloatArray) {
        previous.read(x, y, sourcePixel)
        var source = sourcePixel
        var adjusted = first
        adjustments.forEach { operation ->
            operation.apply(source, adjusted)
            source = adjusted.also { adjusted = if (adjusted === first) second else first }
        }
        // Times 1 for a full-opacity layer: exactly the version-1 local adjustment.
        val amount = mask.valueAtNormalized(
            ((x + .5) / size.width).toFloat(), ((y + .5) / size.height).toFloat()
        ) * opacity
        for (channel in 0..2) destination[channel] =
            sourcePixel[channel] + (source[channel] - sourcePixel[channel]) * amount
        destination[3] = sourcePixel[3]
    }
}

private class CropNode(private val previous: Node, operation: CropOperation) : Node {
    private val x0 = (operation.left * previous.size.width).roundToInt().coerceIn(0, previous.size.width - 1)
    private val y0 = (operation.top * previous.size.height).roundToInt().coerceIn(0, previous.size.height - 1)
    private val x1 = (operation.right * previous.size.width).roundToInt().coerceIn(x0 + 1, previous.size.width)
    private val y1 = (operation.bottom * previous.size.height).roundToInt().coerceIn(y0 + 1, previous.size.height)
    override val size = ImageSize(x1 - x0, y1 - y0)
    override fun read(x: Double, y: Double, destination: FloatArray) = previous.read(x + x0, y + y0, destination)
}

private class FlipNode(private val previous: Node, private val operation: FlipOperation) : Node {
    override val size = previous.size
    override fun read(x: Double, y: Double, destination: FloatArray) = previous.read(if (operation.horizontal) size.width - 1 - x else x, if (operation.vertical) size.height - 1 - y else y, destination)
}

private class QuarterRotateNode(private val previous: Node) : Node {
    override val size = ImageSize(previous.size.height, previous.size.width)
    override fun read(x: Double, y: Double, destination: FloatArray) = previous.read(y, previous.size.height - 1 - x, destination)
}

private class FreeRotateNode(private val previous: Node, degrees: Float, cropToFit: Boolean) : Node {
    private val radians = Math.toRadians(degrees.toDouble())
    private val cosInverse = cos(-radians)
    private val sinInverse = sin(-radians)
    private val samples = Array(4) { FloatArray(4) }
    override val size: ImageSize
    init {
        val sine = abs(sin(radians)); val cosine = abs(cos(radians))
        val dimensions = if (cropToFit) inscribed(previous.size.width.toDouble(), previous.size.height.toDouble(), radians)
        else (previous.size.width * cosine + previous.size.height * sine) to (previous.size.width * sine + previous.size.height * cosine)
        require(dimensions.first * dimensions.second <= MAX_RENDER_PIXELS) { "Rotated picture too large" }
        size = ImageSize(max(1, floor(dimensions.first).toInt()), max(1, floor(dimensions.second).toInt()))
    }
    override fun read(x: Double, y: Double, destination: FloatArray) {
        val dx = x + 0.5 - size.width / 2.0; val dy = y + 0.5 - size.height / 2.0
        sampleBilinear(previous, dx * cosInverse - dy * sinInverse + previous.size.width / 2.0 - 0.5, dx * sinInverse + dy * cosInverse + previous.size.height / 2.0 - 0.5, destination, samples)
    }
}

private class ResizeNode(private val previous: Node, override val size: ImageSize) : Node {
    private val samples = Array(4) { FloatArray(4) }
    init { require(size.width > 0 && size.height > 0) }
    override fun read(x: Double, y: Double, destination: FloatArray) = sampleBilinear(previous, (x + 0.5) * previous.size.width / size.width - 0.5, (y + 0.5) * previous.size.height / size.height - 0.5, destination, samples)
}

private class ColorNode(
    private val previous: Node,
    operation: EditOperation,
    lutResolver: LutResolver?,
    onMissingLut: (String) -> Unit
) : Node {
    override val size = previous.size
    private val sourcePixel = FloatArray(4)
    private val preparedOperation = operation.preparePixelOperation(lutResolver, onMissingLut)
    override fun read(x: Double, y: Double, destination: FloatArray) {
        previous.read(x, y, sourcePixel)
        preparedOperation.apply(sourcePixel, destination)
    }
}

private fun sampleBilinear(node: Node, x: Double, y: Double, destination: FloatArray, samples: Array<FloatArray>) {
    val x0 = floor(x); val y0 = floor(y); val fx = (x - x0).toFloat(); val fy = (y - y0).toFloat()
    node.read(x0, y0, samples[0]); node.read(x0 + 1, y0, samples[1]); node.read(x0, y0 + 1, samples[2]); node.read(x0 + 1, y0 + 1, samples[3])
    for (channel in 0..3) destination[channel] = samples[0][channel] * (1-fx)*(1-fy) + samples[1][channel]*fx*(1-fy) + samples[2][channel]*(1-fx)*fy + samples[3][channel]*fx*fy
}

internal fun inscribed(width: Double, height: Double, angle: Double): Pair<Double, Double> {
    val sin = abs(sin(angle)); val cos = abs(cos(angle))
    if (sin < 1e-12 || cos < 1e-12) return width to height
    val long = maxOf(width, height); val short = minOf(width, height)
    if (abs(cos * cos - sin * sin) < 1e-12 && abs(width - height) < 1e-12) return (short / sqrt(2.0)) to (short / sqrt(2.0))
    return if (short <= 2 * sin * cos * long) (0.5 * short / sin) to (0.5 * short / cos)
    else abs((width * cos - height * sin) / (cos*cos - sin*sin)) to abs((height * cos - width * sin) / (cos*cos - sin*sin))
}

/** No step of a render may grow beyond this many pixels (four times a 50-MP photo). */
internal const val MAX_RENDER_PIXELS = 200_000_000.0
