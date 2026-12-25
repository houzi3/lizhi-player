package dev.bside.lizhi

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

// Draw inside the original hit area. Foundation still owns scrolling, cancellation and clicks.
fun Modifier.pressClick(pressedScale: Float = .94f, onClick: () -> Unit): Modifier =
    clickable(interactionSource = null, indication = PressInk(pressedScale), onClick = onClick)

internal data class PressInk(val pressedScale: Float, val mark: Mark? = null) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource, this)
}

private class PressNode(
    private val source: InteractionSource,
    private val ink: PressInk
) : Modifier.Node(), DrawModifierNode {
    private var pressure = Animatable(0f)
    private var focused by mutableStateOf(false)

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.onEach {
                if (it is FocusInteraction) focused = it is FocusInteraction.Focus
            }.filterIsInstance<PressInteraction>().collectLatest { event ->
                when (event) {
                    is PressInteraction.Press -> pressure.animateTo(1f, tween(85))
                    is PressInteraction.Cancel -> pressure.animateTo(0f, tween(90))
                    is PressInteraction.Release -> {
                        // A quick tap inside a LazyColumn can deliver both events in one frame.
                        if (pressure.value < .8f) pressure.animateTo(1f, tween(55))
                        if (ink.mark == Mark.Heart) pressure.animateTo(-.55f, tween(110))
                        pressure.animateTo(0f, spring(dampingRatio = .68f, stiffness = 700f))
                    }
                    else -> Unit
                }
            }
        }
    }

    override fun onDetach() {
        pressure = Animatable(0f)
        focused = false
    }

    override fun ContentDrawScope.draw() {
        // IconButton supplies its own focus indication.
        if (focused && ink.mark == null) drawRect(Red.copy(alpha = .12f))
        val amount = pressure.value
        if (amount == 0f) return drawContent()
        val factor = 1f - (1f - ink.pressedScale) * amount
        val nudge = 2.5.dp.toPx() * amount
        withTransform({
            when (ink.mark) {
                Mark.Heart -> rotate(-9f * amount)
                Mark.Repeat -> rotate(30f * amount)
                Mark.Previous, Mark.Return -> translate(left = -nudge)
                Mark.Next, Mark.Forward -> translate(left = nudge)
                Mark.Down -> translate(top = nudge)
                else -> Unit
            }
            scale(factor, factor)
        }) { this@draw.drawContent() }
    }
}
