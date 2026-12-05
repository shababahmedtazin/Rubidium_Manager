package com.shabab.rubidium.ui.design.shapes

import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import java.util.EnumMap

enum class RubidiumShape(val displayName: String) {
    COOKIE_9("Cookie9Sided"),
    CLOVER_4("Clover4Leaf"),
    SUNNY("Sunny"),
    FLOWER("Flower"),
    BURST("Burst"),
    GEM("Gem"),
    PENTAGON("Pentagon"),
    SOFT_BURST("SoftBurst"),
    PILL("Pill")
}

private val hexPolygonPair: Pair<RoundedPolygon, RoundedPolygon> by lazy {
    RoundedPolygon(
        numVertices = 6,
        rounding = CornerRounding(0.22f)
    ).normalized() to RoundedPolygon.circle(numVertices = 6).normalized()
}

private val hexMorphSequencePolygons: List<RoundedPolygon> by lazy {
    listOf(
        RoundedPolygon(numVertices = 6, rounding = CornerRounding(0.22f)).normalized(),
        RoundedPolygon.star(
            numVerticesPerRadius = 6,
            innerRadius = 0.78f,
            rounding = CornerRounding(0.28f),
            innerRounding = CornerRounding(0.22f)
        ).normalized(),
        RoundedPolygon(numVertices = 6, rounding = CornerRounding(0.36f)).normalized(),
        RoundedPolygon.star(
            numVerticesPerRadius = 6,
            innerRadius = 0.86f,
            rounding = CornerRounding(0.16f),
            innerRounding = CornerRounding(0.18f)
        ).normalized()
    )
}

private val shapePolygonCache: Map<RubidiumShape, Pair<RoundedPolygon, RoundedPolygon>> by lazy {
    EnumMap<RubidiumShape, Pair<RoundedPolygon, RoundedPolygon>>(RubidiumShape::class.java).apply {
        put(
            RubidiumShape.COOKIE_9,
            RoundedPolygon.star(
                numVerticesPerRadius = 9,
                innerRadius = 0.80f,
                rounding = CornerRounding(0.24f),
                innerRounding = CornerRounding(0.24f)
            ).normalized() to RoundedPolygon.circle(numVertices = 9).normalized()
        )
        put(
            RubidiumShape.CLOVER_4,
            RoundedPolygon.star(
                numVerticesPerRadius = 4,
                innerRadius = 0.56f,
                rounding = CornerRounding(0.42f),
                innerRounding = CornerRounding(0.18f)
            ).normalized() to RoundedPolygon.star(
                numVerticesPerRadius = 4,
                innerRadius = 0.78f,
                rounding = CornerRounding(0.32f),
                innerRounding = CornerRounding(0.32f)
            ).normalized()
        )
        put(
            RubidiumShape.SUNNY,
            RoundedPolygon.star(
                numVerticesPerRadius = 8,
                innerRadius = 0.76f,
                rounding = CornerRounding(0.18f),
                innerRounding = CornerRounding(0.18f)
            ).normalized() to RoundedPolygon.circle(numVertices = 8).normalized()
        )
        put(
            RubidiumShape.FLOWER,
            RoundedPolygon.star(
                numVerticesPerRadius = 6,
                innerRadius = 0.64f,
                rounding = CornerRounding(0.38f),
                innerRounding = CornerRounding(0.20f)
            ).normalized() to RoundedPolygon.star(
                numVerticesPerRadius = 6,
                innerRadius = 0.84f,
                rounding = CornerRounding(0.28f),
                innerRounding = CornerRounding(0.28f)
            ).normalized()
        )
        put(
            RubidiumShape.BURST,
            RoundedPolygon.star(
                numVerticesPerRadius = 12,
                innerRadius = 0.72f,
                rounding = CornerRounding(0.10f),
                innerRounding = CornerRounding(0.10f)
            ).normalized() to RoundedPolygon.star(
                numVerticesPerRadius = 12,
                innerRadius = 0.86f,
                rounding = CornerRounding(0.18f),
                innerRounding = CornerRounding(0.18f)
            ).normalized()
        )
        put(
            RubidiumShape.GEM,
            RoundedPolygon(
                numVertices = 8,
                rounding = CornerRounding(0.18f)
            ).normalized() to RoundedPolygon.circle(numVertices = 8).normalized()
        )
        put(
            RubidiumShape.PENTAGON,
            RoundedPolygon(
                numVertices = 5,
                rounding = CornerRounding(0.22f)
            ).normalized() to RoundedPolygon.circle(numVertices = 5).normalized()
        )
        put(
            RubidiumShape.SOFT_BURST,
            RoundedPolygon.star(
                numVerticesPerRadius = 10,
                innerRadius = 0.78f,
                rounding = CornerRounding(0.26f),
                innerRounding = CornerRounding(0.26f)
            ).normalized() to RoundedPolygon.circle(numVertices = 10).normalized()
        )
        put(
            RubidiumShape.PILL,
            RoundedPolygon.rectangle(
                width = 1.45f,
                height = 1.0f,
                rounding = CornerRounding(0.50f)
            ).normalized() to RoundedPolygon.circle(numVertices = 8).normalized()
        )
    }
}

private val hexMorphCache: Morph by lazy {
    Morph(hexPolygonPair.first, hexPolygonPair.second)
}

private val shapeMorphCache: Map<RubidiumShape, Morph> by lazy {
    EnumMap<RubidiumShape, Morph>(RubidiumShape::class.java).apply {
        shapePolygonCache.forEach { (shape, pair) ->
            put(shape, Morph(pair.first, pair.second))
        }
    }
}

private val staticHexBaseAndroidPath: AndroidPath by lazy {
    AndroidPath().also { hexPolygonPair.first.toPath(it) }
}

private val staticShapeBaseAndroidPathCache: Map<RubidiumShape, AndroidPath> by lazy {
    EnumMap<RubidiumShape, AndroidPath>(RubidiumShape::class.java).apply {
        shapePolygonCache.forEach { (shape, pair) ->
            put(shape, AndroidPath().also { pair.first.toPath(it) })
        }
    }
}

private val staticShapeInstances: Map<RubidiumShape, ExpressivePolygonShape> by lazy {
    EnumMap<RubidiumShape, ExpressivePolygonShape>(RubidiumShape::class.java).apply {
        RubidiumShape.entries.forEach { shape ->
            put(shape, ExpressivePolygonShape(shape = shape, pressProgress = 0f, hexOverride = false))
        }
    }
}

private val staticHexShapeInstances: Map<RubidiumShape, ExpressivePolygonShape> by lazy {
    EnumMap<RubidiumShape, ExpressivePolygonShape>(RubidiumShape::class.java).apply {
        RubidiumShape.entries.forEach { shape ->
            put(shape, ExpressivePolygonShape(shape = shape, pressProgress = 0f, hexOverride = true))
        }
    }
}

fun staticExpressiveShape(shape: RubidiumShape, hexOverride: Boolean = false): Shape =
    if (hexOverride) staticHexShapeInstances.getValue(shape) else staticShapeInstances.getValue(shape)

fun buildExpressiveComposePath(
    shape: RubidiumShape,
    pressProgress: Float,
    width: Float,
    height: Float,
    hexOverride: Boolean = false
): Path {
    val androidPath = AndroidPath()
    if (pressProgress <= 0.001f) {
        val base = if (hexOverride) staticHexBaseAndroidPath else staticShapeBaseAndroidPathCache.getValue(shape)
        androidPath.set(base)
    } else {
        val morph = if (hexOverride) hexMorphCache else shapeMorphCache.getValue(shape)
        morph.toPath(progress = pressProgress.coerceIn(0f, 1f), path = androidPath)
    }
    val matrix = Matrix().apply { setScale(width, height) }
    androidPath.transform(matrix)
    return androidPath.asComposePath()
}

fun buildHexAndroidPath(
    width: Float,
    height: Float,
    pressProgress: Float = 0f
): AndroidPath {
    val androidPath = AndroidPath()
    if (pressProgress <= 0.001f) {
        androidPath.set(staticHexBaseAndroidPath)
    } else {
        hexMorphCache.toPath(progress = pressProgress.coerceIn(0f, 1f), path = androidPath)
    }
    val matrix = Matrix().apply { setScale(width, height) }
    androidPath.transform(matrix)
    return androidPath
}

fun rubidiumMorph(
    from: RubidiumShape,
    to: RubidiumShape
): Morph {
    val start = shapePolygonCache.getValue(from).first
    val end = shapePolygonCache.getValue(to).first
    return Morph(start, end)
}

fun rubidiumHexBadgeMorph(): Morph {
    val start = hexMorphSequencePolygons[1]
    val end = hexMorphSequencePolygons[0]
    return Morph(start, end)
}

fun rubidiumMorphPath(
    from: RubidiumShape,
    to: RubidiumShape,
    progress: Float,
    width: Float,
    height: Float
): Path {
    val start = shapePolygonCache.getValue(from).first
    val end = shapePolygonCache.getValue(to).first
    val androidPath = AndroidPath()
    Morph(start, end).toPath(progress = progress.coerceIn(0f, 1f), path = androidPath)
    val matrix = Matrix().apply { setScale(width, height) }
    androidPath.transform(matrix)
    return androidPath.asComposePath()
}

fun rubidiumHexMorphPath(
    stepIndex: Int,
    progress: Float,
    width: Float,
    height: Float
): Path {
    val count = hexMorphSequencePolygons.size
    val start = hexMorphSequencePolygons[stepIndex % count]
    val end = hexMorphSequencePolygons[(stepIndex + 1) % count]
    val androidPath = AndroidPath()
    Morph(start, end).toPath(progress = progress.coerceIn(0f, 1f), path = androidPath)
    val matrix = Matrix().apply { setScale(width, height) }
    androidPath.transform(matrix)
    return androidPath.asComposePath()
}

class ExpressivePolygonShape(
    private val shape: RubidiumShape,
    private val pressProgress: Float = 0f,
    private val hexOverride: Boolean = false
) : Shape {
    private var cachedWidth: Float = -1f
    private var cachedHeight: Float = -1f
    private var cachedOutline: Outline? = null

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val current = cachedOutline
        if (current != null && cachedWidth == size.width && cachedHeight == size.height) {
            return current
        }
        val path = buildExpressiveComposePath(
            shape = shape,
            pressProgress = pressProgress,
            width = size.width,
            height = size.height,
            hexOverride = hexOverride
        )
        return Outline.Generic(path).also {
            cachedWidth = size.width
            cachedHeight = size.height
            cachedOutline = it
        }
    }
}
