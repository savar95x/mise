package dev.savar.rivedi

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The tab bar's press feedback (0.54): a soft glow centred on the touch point, strongest under the finger and fading
 * to nothing at its edge. No hard circle and no clip, so the tab's rectangle is never seen. It grows from the touch in
 * 120 ms, holds while pressed, and fades in 200 ms on release; a quick tap still plays the whole grow before fading.
 * Only gradients, drawn on demand, so it costs nothing between presses.
 */
internal class SoftGlow(private val color: Color, private val radius: Dp, private val peak: Float) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, color, radius, peak)

    override fun equals(other: Any?) = other is SoftGlow && other.color == color && other.radius == radius && other.peak == peak
    override fun hashCode() = (color.hashCode() * 31 + radius.hashCode()) * 31 + peak.hashCode()

    private class Node(
        private val source: InteractionSource,
        private val color: Color,
        private val radius: Dp,
        private val peak: Float,
    ) : Modifier.Node(), DrawModifierNode {
        private val grow = Animatable(0f)
        private val alpha = Animatable(0f)
        private var at = Offset.Zero
        private var growing: Job? = null

        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collect { i ->
                    when (i) {
                        is PressInteraction.Press -> {
                            at = i.pressPosition
                            growing?.cancel()
                            growing = launch {
                                alpha.snapTo(1f)
                                grow.snapTo(0.35f)
                                grow.animateTo(1f, tween(120, easing = LinearOutSlowInEasing)) { invalidateDraw() }
                            }
                        }
                        is PressInteraction.Release, is PressInteraction.Cancel -> launch {
                            growing?.join()
                            alpha.animateTo(0f, tween(200, easing = FastOutSlowInEasing)) { invalidateDraw() }
                        }
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            val a = alpha.value
            if (a <= 0f) return
            val r = radius.toPx() * grow.value
            if (r <= 0f) return
            drawCircle(
                Brush.radialGradient(
                    0f to color.copy(alpha = peak * a),
                    0.45f to color.copy(alpha = peak * a * 0.55f),
                    1f to Color.Transparent,
                    center = at,
                    radius = r,
                ),
                radius = r,
                center = at,
            )
        }
    }
}
