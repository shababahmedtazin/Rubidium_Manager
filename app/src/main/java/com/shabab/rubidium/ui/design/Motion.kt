package com.shabab.rubidium.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

object Motion {
    const val PRESS_SCALE = 0.96f
    const val SPRING_DAMPING_RATIO = 0.7f
    const val SPRING_STIFFNESS = 400f

    const val DURATION_FAST_MS = 150
    const val DURATION_DEFAULT_MS = 350

    val EmphasizedEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    fun <T> springSpec(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = SPRING_DAMPING_RATIO,
                stiffness = SPRING_STIFFNESS
            )
        }

    fun <T> springAnimation(): SpringSpec<T> = spring(
        dampingRatio = SPRING_DAMPING_RATIO,
        stiffness = SPRING_STIFFNESS
    )

    fun <T> fastTween(reducedMotion: Boolean = false): TweenSpec<T> = tween(
        durationMillis = if (reducedMotion) 0 else DURATION_FAST_MS,
        easing = EmphasizedEasing
    )

    fun <T> defaultTween(reducedMotion: Boolean = false): TweenSpec<T> = tween(
        durationMillis = if (reducedMotion) 0 else DURATION_DEFAULT_MS,
        easing = EmphasizedEasing
    )

    fun durationMs(reducedMotion: Boolean, ms: Int = DURATION_DEFAULT_MS): Int =
        if (reducedMotion) 0 else ms
}

/**
 * Shared tactile press feedback modifier implemented with Modifier.Node:
 * scales down to [Motion.PRESS_SCALE] (0.96f) in the graphics layer using [Motion.springSpec]
 * and emits a subtle haptic tick on press, respecting reduced motion with zero subcomposition.
 */
fun Modifier.pressFeedback(
    enabled: Boolean = true,
    interactionSource: InteractionSource? = null
): Modifier = this then PressFeedbackElement(
    enabled = enabled,
    interactionSource = interactionSource
)

private data class PressFeedbackElement(
    val enabled: Boolean,
    val interactionSource: InteractionSource?
) : ModifierNodeElement<PressFeedbackNode>() {

    override fun create(): PressFeedbackNode = PressFeedbackNode(
        enabled = enabled,
        interactionSource = interactionSource
    )

    override fun update(node: PressFeedbackNode) {
        node.updateParams(enabled = enabled, interactionSource = interactionSource)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pressFeedback"
        properties["enabled"] = enabled
        properties["interactionSource"] = interactionSource
    }
}

private class PressFeedbackNode(
    private var enabled: Boolean,
    private var interactionSource: InteractionSource?
) : DelegatingNode(),
    LayoutModifierNode,
    CompositionLocalConsumerModifierNode {

    private val scaleAnim = Animatable(1f)
    private var interactionJob: Job? = null
    private var scaleJob: Job? = null

    private val pointerInputNode = delegate(
        SuspendingPointerInputModifierNode {
            if (!enabled || interactionSource != null) return@SuspendingPointerInputModifierNode
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                onPressStarted()
                waitForUpOrCancellation(pass = PointerEventPass.Final)
                onPressEnded()
            }
        }
    )

    override fun onAttach() {
        restartInteractionObserver()
    }

    override fun onDetach() {
        interactionJob?.cancel()
        interactionJob = null
        scaleJob?.cancel()
        scaleJob = null
    }

    fun updateParams(enabled: Boolean, interactionSource: InteractionSource?) {
        val enabledChanged = this.enabled != enabled
        val sourceChanged = this.interactionSource != interactionSource
        this.enabled = enabled
        this.interactionSource = interactionSource

        if (!enabled) {
            animateScale(target = 1f)
        }
        if (enabledChanged || sourceChanged) {
            pointerInputNode.resetPointerInputHandler()
            if (isAttached) {
                restartInteractionObserver()
            }
        }
    }

    private fun restartInteractionObserver() {
        interactionJob?.cancel()
        val source = interactionSource ?: return
        if (!enabled) return
        interactionJob = coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> onPressStarted()
                    is PressInteraction.Release,
                    is PressInteraction.Cancel -> onPressEnded()
                }
            }
        }
    }

    private fun onPressStarted() {
        if (!enabled) return
        val reducedMotion = currentValueOf(LocalRubidiumMotion).isReducedMotion
        val hapticsEnabled = currentValueOf(LocalRubidiumHapticsEnabled)
        if (hapticsEnabled && !reducedMotion) {
            currentValueOf(LocalHapticFeedback)
                .performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        animateScale(target = if (reducedMotion) 1f else Motion.PRESS_SCALE)
    }

    private fun onPressEnded() {
        animateScale(target = 1f)
    }

    private fun animateScale(target: Float) {
        if (!isAttached) return
        val reducedMotion = currentValueOf(LocalRubidiumMotion).isReducedMotion
        scaleJob?.cancel()
        scaleJob = coroutineScope.launch {
            if (reducedMotion) {
                scaleAnim.snapTo(target)
            } else {
                scaleAnim.animateTo(
                    targetValue = target,
                    animationSpec = Motion.springSpec(reducedMotion = false)
                )
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val s = scaleAnim.value
                scaleX = s
                scaleY = s
            }
        }
    }
}
