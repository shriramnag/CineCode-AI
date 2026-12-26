package ai.antigem.myraa

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.theme.ThemeManager

/**
 * Lightweight theme-aware Animated Gold-Round Capsule UI kit for CineCode-AI.
 * Automatically follows Dark (`Cinema Obsidian`), Light (`AntiGem Light`), and
 * Colorful (`Cinema Colorful`, `Nebula`, `Neon Skyline`, etc.) theme modes.
 *
 * Uses pure Compose gradient borders and spring scale animations (zero blur shaders
 * and zero continuous loops on idle/inactive cards) so 4 GB RAM phones stay smooth.
 */
enum class GlowThemeMode { DARK, LIGHT, COLORFUL }

data class GlowPalette(
    val mode: GlowThemeMode,
    val bg: Color,
    val card: Color,
    val pillBg: Color,
    val border: Color,
    val gold: Color,
    val amber: Color,
    val goldRim: Color,
    val cyan: Color,
    val violet: Color,
    val magenta: Color,
    val green: Color,
    val red: Color,
    val text: Color,
    val muted: Color,
    val onAccent: Color,
    val borderColors: List<Color>,
    val progressColors: List<Color>,
    val idleBorderAlpha: Float
) {
    fun glowBrush(phase: Float = 0f, alpha: Float = 1f): Brush {
        val shifted = borderColors.map { it.copy(alpha = it.alpha * alpha) }
        val shift = phase * 360f
        return Brush.linearGradient(
            colors = shifted,
            start = Offset(x = shift, y = 0f),
            end = Offset(x = shift + 420f, y = 180f),
            tileMode = TileMode.Mirror
        )
    }

    fun goldFillBrush(): Brush = when (mode) {
        GlowThemeMode.COLORFUL -> Brush.horizontalGradient(listOf(gold, magenta, violet))
        GlowThemeMode.LIGHT -> Brush.horizontalGradient(listOf(Color(0xFFD97706), Color(0xFFB45309)))
        GlowThemeMode.DARK -> Brush.horizontalGradient(listOf(gold, amber))
    }

    fun activeSwitchTrackColor(): Color = when (mode) {
        GlowThemeMode.COLORFUL -> violet
        GlowThemeMode.LIGHT -> Color(0xFFD97706)
        GlowThemeMode.DARK -> gold
    }
}

private val DarkGlowPalette = GlowPalette(
    mode = GlowThemeMode.DARK,
    bg = Color(0xFF0E121B),
    card = Color(0xFF141A26),
    pillBg = Color(0xFF171D2B),
    border = Color(0xFF2B354B),
    gold = Color(0xFFF5A623),
    amber = Color(0xFFD97706),
    goldRim = Color(0xFFFCD34D),
    cyan = Color(0xFF06B6D4),
    violet = Color(0xFF818CF8),
    magenta = Color(0xFFEC4899),
    green = Color(0xFF34D399),
    red = Color(0xFFF87171),
    text = Color(0xFFF4F6FB),
    muted = Color(0xFF94A0B8),
    onAccent = Color(0xFF0B0E16),
    borderColors = listOf(Color(0xFFF5A623), Color(0xFF06B6D4), Color(0xFFFCD34D)),
    progressColors = listOf(Color(0xFF06B6D4), Color(0xFFF5A623)),
    idleBorderAlpha = 0.24f
)

private val LightGlowPalette = GlowPalette(
    mode = GlowThemeMode.LIGHT,
    bg = Color(0xFFF8FAFC),
    card = Color(0xFFFFFFFF),
    pillBg = Color(0xFFF1F5F9),
    border = Color(0xFFCBD5E1),
    gold = Color(0xFFD97706),
    amber = Color(0xFFB45309),
    goldRim = Color(0xFFF59E0B),
    cyan = Color(0xFF0D9488),
    violet = Color(0xFF7C3AED),
    magenta = Color(0xFFDB2777),
    green = Color(0xFF059669),
    red = Color(0xFFDC2626),
    text = Color(0xFF0F172A),
    muted = Color(0xFF475569),
    onAccent = Color(0xFFFFFFFF),
    borderColors = listOf(Color(0xFFD97706), Color(0xFF0D9488), Color(0xFFF59E0B)),
    progressColors = listOf(Color(0xFF0D9488), Color(0xFFD97706)),
    idleBorderAlpha = 0.28f
)

private val ColorfulGlowPalette = GlowPalette(
    mode = GlowThemeMode.COLORFUL,
    bg = Color(0xFF100B20),
    card = Color(0xFF191230),
    pillBg = Color(0xFF231942),
    border = Color(0xFF3E2E68),
    gold = Color(0xFFF5A623),
    amber = Color(0xFFF97316),
    goldRim = Color(0xFFFDE68A),
    cyan = Color(0xFF06B6D4),
    violet = Color(0xFFA855F7),
    magenta = Color(0xFFEC4899),
    green = Color(0xFF4ADE80),
    red = Color(0xFFFB7185),
    text = Color(0xFFF8F6FF),
    muted = Color(0xFFB6AED6),
    onAccent = Color(0xFF100B20),
    borderColors = listOf(Color(0xFFF5A623), Color(0xFFEC4899), Color(0xFFA855F7), Color(0xFF06B6D4)),
    progressColors = listOf(Color(0xFF06B6D4), Color(0xFFEC4899), Color(0xFFF5A623)),
    idleBorderAlpha = 0.34f
)

private val ColorfulThemeIds = setOf(
    "cinema_colorful",
    "nebula",
    "neon_skyline",
    "midnight_aurora",
    "aurora",
    "twilight_peaks",
    "starry_night"
)

fun currentGlowPalette(): GlowPalette {
    if (!ThemeManager.isDark) return LightGlowPalette
    val id = ThemeManager.current.id.lowercase()
    return if (id in ColorfulThemeIds) ColorfulGlowPalette else DarkGlowPalette
}

@Composable
fun rememberGlowPalette(): GlowPalette = currentGlowPalette()

@Composable
fun rememberGlowPhase(enabled: Boolean, durationMillis: Int = 2800): Float {
    if (!enabled) return 0f
    val transition = rememberInfiniteTransition(label = "glow_sweep")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "glow_phase"
    )
    return phase
}

/**
 * Reusable glass capsule card with optional animated gradient glow border and spring press bounce.
 * Infinite sweep runs ONLY when [active] && [animateSweep] are both true.
 */
@Composable
fun GlowCapsuleBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    active: Boolean = false,
    animateSweep: Boolean = active,
    strokeWidth: Dp = if (active) 1.35.dp else 1.dp,
    containerColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = rememberGlowPalette()
    val shape = RoundedCornerShape(cornerRadius)
    val phase = rememberGlowPhase(enabled = active && animateSweep)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (onClick != null && pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessHigh),
        label = "glow_box_scale"
    )
    val borderBrush = if (active || pressed) {
        palette.glowBrush(phase = phase, alpha = if (pressed) 1f else 0.92f)
    } else {
        palette.glowBrush(phase = 0f, alpha = palette.idleBorderAlpha)
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(containerColor ?: palette.card.copy(alpha = if (palette.mode == GlowThemeMode.LIGHT) 0.98f else 0.94f))
            .border(strokeWidth, borderBrush, shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .padding(contentPadding),
        content = content
    )
}

/**
 * Compact rounded capsule pill button with spring press-bounce (`0.97f -> 1.0f`)
 * and theme-aware Gold / Cyan / Colorful fill or outline.
 */
@Composable
fun GlowPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = true,
    enabled: Boolean = true,
    height: Dp = 36.dp
) {
    val palette = rememberGlowPalette()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessHigh),
        label = "glow_pill_scale"
    )
    val shape = RoundedCornerShape(50)
    val bgModifier = if (selected) {
        Modifier
            .background(palette.goldFillBrush())
            .border(1.dp, palette.goldRim.copy(alpha = 0.78f), shape)
    } else {
        Modifier
            .background(palette.pillBg)
            .border(1.dp, palette.border.copy(alpha = 0.85f), shape)
    }
    val fgColor by animateColorAsState(
        targetValue = if (selected) palette.onAccent else palette.text.copy(alpha = 0.82f),
        animationSpec = tween(160),
        label = "glow_pill_fg"
    )

    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.52f
            }
            .clip(shape)
            .then(bgModifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = text,
            color = fgColor,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Slim rounded progress bar with smooth Gold -> Cyan (or Colorful) gradient fill.
 */
@Composable
fun GlowProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp
) {
    val palette = rememberGlowPalette()
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "glow_progress"
    )
    val shape = RoundedCornerShape(50)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(
                if (palette.mode == GlowThemeMode.LIGHT) palette.border.copy(alpha = 0.45f)
                else Color.White.copy(alpha = 0.12f)
            )
    ) {
        if (animatedProgress > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(Brush.horizontalGradient(palette.progressColors))
            )
        }
    }
}

/**
 * Compact glowing `Active` / `Idle` pill badge (pulses softly ONLY while [active] is true).
 */
@Composable
fun GlowActivePill(
    label: String = "Active",
    active: Boolean = true,
    modifier: Modifier = Modifier
) {
    val palette = rememberGlowPalette()
    val accent = if (active) palette.gold else palette.muted
    val dotAlpha = if (active) {
        val transition = rememberInfiniteTransition(label = "glow_dot")
        val value by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "glow_dot_alpha"
        )
        value
    } else {
        0.65f
    }
    val shape = RoundedCornerShape(50)

    Row(
        modifier = modifier
            .clip(shape)
            .background(accent.copy(alpha = if (active) 0.16f else 0.10f))
            .border(1.dp, accent.copy(alpha = if (active) 0.58f else 0.28f), shape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .graphicsLayer { alpha = dotAlpha }
                .clip(CircleShape)
                .background(if (active) palette.cyan else palette.muted)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
