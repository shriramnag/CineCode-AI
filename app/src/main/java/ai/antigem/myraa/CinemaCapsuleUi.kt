package ai.antigem.myraa

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shared lightweight animated capsule UI kit for CineCode-AI Settings dialogs.
 * Smooth spring press-bounce, animated focus/selection borders, breathing status dot,
 * and fade+scale dialog entrance — GPU-accelerated and safe for 4GB RAM Android phones.
 */
object CinemaUiPalette {
    val Bg = Color(0xFF0E121B)
    val Card = Color(0xFF141A26)
    val PillBg = Color(0xFF171D2B)
    val Border = Color(0xFF2B354B)
    val Gold = Color(0xFFF5A623)
    val Amber = Color(0xFFD97706)
    val GoldRim = Color(0xFFFCD34D)
    val Cyan = Color(0xFF38BDF8)
    val Green = Color(0xFF34D399)
    val Red = Color(0xFFF87171)
    val Text = Color(0xFFF4F6FB)
    val Muted = Color(0xFF94A0B8)
    val DarkInk = Color(0xFF0B0E16)
    val Capsule = RoundedCornerShape(50)
}

enum class CapsuleStyle { GOLD, CYAN, GHOST }

@Composable
fun CinemaAnimatedDialogCard(
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "dialog_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
        label = "dialog_alpha"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .clip(RoundedCornerShape(26.dp))
            .background(CinemaUiPalette.Bg)
            .border(1.dp, CinemaUiPalette.Border, RoundedCornerShape(26.dp))
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
        content = content
    )
}

@Composable
fun CinemaCapsuleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: CapsuleStyle = CapsuleStyle.GOLD,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 40.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "btn_scale"
    )

    val bgModifier = when (style) {
        CapsuleStyle.GOLD -> Modifier
            .background(Brush.horizontalGradient(listOf(CinemaUiPalette.Gold, CinemaUiPalette.Amber)))
            .border(1.dp, CinemaUiPalette.GoldRim.copy(alpha = 0.75f), CinemaUiPalette.Capsule)
        CapsuleStyle.CYAN -> Modifier
            .background(CinemaUiPalette.Cyan.copy(alpha = 0.13f))
            .border(1.dp, CinemaUiPalette.Cyan.copy(alpha = 0.6f), CinemaUiPalette.Capsule)
        CapsuleStyle.GHOST -> Modifier
            .background(CinemaUiPalette.PillBg)
            .border(1.dp, CinemaUiPalette.Border, CinemaUiPalette.Capsule)
    }

    val fgColor = when (style) {
        CapsuleStyle.GOLD -> CinemaUiPalette.DarkInk
        CapsuleStyle.CYAN -> CinemaUiPalette.Cyan
        CapsuleStyle.GHOST -> CinemaUiPalette.Muted
    }

    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.55f
            }
            .clip(CinemaUiPalette.Capsule)
            .then(bgModifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = fgColor,
            fontSize = 12.sp,
            fontWeight = if (style == CapsuleStyle.GOLD) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CinemaCapsulePillOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "pill_scale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) CinemaUiPalette.GoldRim else CinemaUiPalette.Border.copy(alpha = 0.7f),
        animationSpec = tween(180),
        label = "pill_border"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) CinemaUiPalette.DarkInk else CinemaUiPalette.Muted,
        animationSpec = tween(180),
        label = "pill_text"
    )

    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CinemaUiPalette.Capsule)
            .then(
                if (selected) {
                    Modifier.background(Brush.horizontalGradient(listOf(CinemaUiPalette.Gold, CinemaUiPalette.Amber)))
                } else {
                    Modifier.background(Color.Transparent)
                }
            )
            .border(1.dp, borderColor, CinemaUiPalette.Capsule)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CinemaCapsuleInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    accent: Color = CinemaUiPalette.Cyan,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) accent else CinemaUiPalette.Border,
        animationSpec = tween(180),
        label = "input_border"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(CinemaUiPalette.Capsule)
            .background(CinemaUiPalette.PillBg)
            .border(1.dp, borderColor, CinemaUiPalette.Capsule)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = CinemaUiPalette.Muted.copy(alpha = 0.8f),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = visualTransformation,
                textStyle = TextStyle(color = CinemaUiPalette.Text, fontSize = 12.sp),
                cursorBrush = SolidColor(accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
    }
}

@Composable
fun CinemaPulseBadge(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val dotColor = if (active) CinemaUiPalette.Green else CinemaUiPalette.Muted
    val transition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = if (active) 0.4f else 0.7f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Row(
        modifier = modifier
            .clip(CinemaUiPalette.Capsule)
            .background(dotColor.copy(alpha = 0.12f))
            .border(1.dp, dotColor.copy(alpha = 0.35f), CinemaUiPalette.Capsule)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .graphicsLayer { alpha = pulseAlpha }
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = dotColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
