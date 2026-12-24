package sh.hnet.music.ui.player

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp

/** What the mini player and now playing both have, beside the cover. */
enum class PlayerPart(val text: Boolean) { TITLE(true), ARTIST(true), PLAY(false), NEXT(false) }

/**
 * Where a part is on the screen: its start, its middle line and its [width] – the whole text's, though it may be cut
 * short, or the icon's. The width against the other place's is the scale between them.
 */
class PartPlace(val left: Float, val middle: Float, val width: () -> Float)

/** The place of a part in the middle of what this is on (an icon), or at its start (a text). */
private fun LayoutCoordinates.partPlace(part: PlayerPart, width: () -> Float): PartPlace {
    val at = positionInRoot()
    return PartPlace(at.x + startIn(size.width.toFloat(), part, width), at.y + size.height / 2f, width)
}

private fun startIn(available: Float, part: PlayerPart, width: () -> Float) = if (part.text) 0f else (available - width()) / 2

/** The width of a text as if it had all the room, known once it is laid out. */
class TextWidth {
    private var width by mutableFloatStateOf(0f)

    fun get(): Float = width

    fun onLayout(result: TextLayoutResult) {
        width = result.multiParagraph.maxIntrinsicWidth
    }
}

/** Where the mini player is, as now playing grows from there; null before it was ever shown. */
class BarPlace {
    var surface: Rect? by mutableStateOf(null)
    var cover: Rect? by mutableStateOf(null)
    internal val parts = mutableStateMapOf<PlayerPart, PartPlace>()

    /** On each part of the bar. */
    fun Modifier.barPlace(part: PlayerPart, width: () -> Float) = onGloballyPositioned { parts[part] = it.partPlace(part, width) }
}

/**
 * The way between the mini player and now playing, all of it drawn by now playing, over the bar: one solid surface
 * grows from the bar's place to the whole screen, the cover, the texts and the buttons both have go from their one
 * place to the other, and the rest comes and goes with a fade. Everything follows one progress and is only drawn
 * elsewhere, never laid out elsewhere. Not shared elements: the side coming in gets its bounds a frame late there, so
 * the cover and the surface came apart.
 */
class PlayerMotion(private val bar: BarPlace, progressState: State<Float>, movingState: State<Boolean>) {
    /** Whether it is on its way, or held there by a finger. */
    val moving by movingState

    /** 0 at the mini player, 1 at now playing. */
    private val progress by progressState

    /** Now playing's own place for the cover. */
    private var cover: Rect? by mutableStateOf(null)

    /** Now playing's own places for the parts. */
    private val parts = mutableStateMapOf<PlayerPart, PartPlace>()

    private var screen by mutableStateOf(Size.Zero)

    // Without a bar the surface comes from the bottom edge
    private fun surfaceNow(): Rect =
        lerp(bar.surface ?: Rect(0f, screen.height, screen.width, screen.height), screen.toRect(), progress)

    /** On the box holding now playing and its pages, the size of the screen; what is in it is cut to the surface. */
    @Composable
    fun Modifier.playerSurface(): Modifier {
        val barColor = MaterialTheme.colorScheme.surfaceContainerHigh
        val screenColor = MaterialTheme.colorScheme.surface
        return this
            .onSizeChanged { screen = it.toSize() }
            .graphicsLayer {
                shape = outline(surfaceNow(), lerp(MINI_PLAYER_RADIUS, 0.dp, progress).toPx())
                clip = true
                // None at the bar's own place, where the bar's is still there
                shadowElevation = lerp(0.dp, MINI_PLAYER_ELEVATION, (progress * 8).coerceAtMost(1f)).toPx()
            }
            .drawBehind { drawRect(lerp(barColor, screenColor, progress)) }
    }

    /**
     * On what only now playing has: there in the last part of the way, when it has its room. It keeps its height above
     * or below the part it stands [by], or else its place on the surface. With [until] it lies between the two parts,
     * nearer to each as they come together.
     */
    @Composable
    fun Modifier.playerContent(by: PlayerPart? = null, until: PlayerPart? = null): Modifier {
        var middle by remember { mutableFloatStateOf(0f) }
        return this
            .onGloballyPositioned { middle = it.positionInRoot().y + it.size.height / 2f }
            .drawWithContent {
                val first = by?.let { shift(it) } ?: surfaceNow().top
                val from = parts[by]?.middle
                val to = parts[until]?.middle
                val last = until?.let { shift(it) }
                val top = if (from == null || to == null || last == null) first else lerp(first, last, (middle - from) / (to - from))
                translate(top = top) { this@drawWithContent.drawContent() }
            }
            .graphicsLayer { alpha = span(CONTENT_START, 1f) }
    }

    /** How far down a part is from its own place in now playing. */
    private fun shift(part: PlayerPart): Float? = parts[part]?.let { own -> now(part)?.let { it.middle - own.middle } }

    /** On now playing's own of a part. */
    fun Modifier.playerPart(part: PlayerPart, width: () -> Float): Modifier = this
        .onGloballyPositioned { parts[part] = it.partPlace(part, width) }
        .moved(part) { parts[part] }
        .graphicsLayer { alpha = ownAlpha(part); compositingStrategy = strategy(part) }
        .endsBeforePlay(part, width)

    /** On the bar's of a part, in the copy of the bar's content that is on the surface while it moves. */
    @Composable
    fun Modifier.barPart(part: PlayerPart, width: () -> Float): Modifier {
        var own by remember { mutableStateOf<PartPlace?>(null) }
        return this
            .onGloballyPositioned { own = it.partPlace(part, width) }
            .moved(part) { own }
            .graphicsLayer { alpha = 1 - ownAlpha(part); compositingStrategy = strategy(part) }
            .endsBeforePlay(part, width)
    }

    // The two of a part lie exactly over each other on the way, one fading into the other: it looks like one.
    // Now playing's own text takes over at once: it is drawn over the cover, whose bottom edge is a little
    // below the title for a part of the way (everything goes straight and evenly, owner's choice).
    // A button's container comes and goes around its icon together with what only now playing has (owner)
    private fun ownAlpha(part: PlayerPart) = if (part.text) span(0f, 0.04f) else span(CONTENT_START, 1f)

    private fun Modifier.moved(part: PlayerPart, own: () -> PartPlace?) = drawWithContent {
        val from = own()
        val now = now(part)
        if (from == null || now == null) return@drawWithContent drawContent()
        val scale = if (from.width() > 0) now.width() / from.width() else 1f
        withTransform({
            translate(now.left - from.left, now.middle - from.middle)
            scale(scale, scale, Offset(startIn(size.width, part, from.width), size.height / 2))
        }) { this@drawWithContent.drawContent() }
    }

    // Play's icon grows into the end of a long text: until the text is above it, it fades out before it
    private fun nearPlay(part: PlayerPart) = part.text && progress > 0f && progress < PAST_PLAY

    private fun strategy(part: PlayerPart) = if (nearPlay(part)) CompositingStrategy.Offscreen else CompositingStrategy.Auto

    private fun Modifier.endsBeforePlay(part: PlayerPart, width: () -> Float) = drawWithContent {
        drawContent()
        val text = now(part)
        val play = now(PlayerPart.PLAY)
        if (!nearPlay(part) || text == null || play == null || width() <= 0) return@drawWithContent
        val edge = play.left + screen.width * span(0.1f, PAST_PLAY)
        val end = (edge - text.left) / (text.width() / width())
        drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = end - TEXT_FADE.toPx(), endX = end), blendMode = BlendMode.DstIn)
    }

    /** Where a part is at the moment. */
    private fun now(part: PlayerPart): PartPlace? {
        val to = parts[part] ?: return null
        val from = bar.parts[part]
        // Nothing to come from: it stays on the surface
        if (from == null) return surfaceNow().let { PartPlace(to.left + it.left, to.middle + it.top, to.width) }
        // Straight from place to place, all at the same pace
        val width = lerp(from.width(), to.width(), progress)
        return PartPlace(lerp(from.left, to.left, progress), lerp(from.middle, to.middle, progress)) { width }
    }

    /** 0 up to [from] of the progress, 1 after [to], evenly in between. */
    private fun span(from: Float, to: Float): Float = ((progress - from) / (to - from)).coerceIn(0f, 1f)

    /** On now playing's cover, which it also cuts to its corners. */
    fun Modifier.playerCover(): Modifier = this
        .onGloballyPositioned { cover = it.boundsInRoot() }
        .drawWithContent {
            val at = cover
            val from = bar.cover
            if (at == null || from == null) return@drawWithContent drawContent()
            val now = lerp(from, at, progress)
            withTransform({
                translate(now.left - at.left, now.top - at.top)
                scale(now.width / at.width, now.width / at.width, Offset.Zero)
            }) { this@drawWithContent.drawContent() }
        }
        .graphicsLayer {
            shape = RoundedCornerShape(lerp(MINI_COVER_RADIUS, COVER_RADIUS, progress) / coverScale())
            clip = true
        }

    /** What the icon of a missing cover is scaled by within the cover, to end at the size the bar has it. */
    fun coverIconScale(): Float = (0.5f + 0.5f * progress) / coverScale()

    private fun coverScale(): Float {
        val at = cover ?: return 1f
        val from = bar.cover ?: return 1f
        return lerp(from, at, progress).width / at.width
    }
}

/** A rounded rectangle in its own place, whatever is asked for. */
private fun outline(place: Rect, radius: Float) = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Rounded(RoundRect(place, CornerRadius(radius)))
}

@Composable
fun rememberPlayerMotion(bar: BarPlace, side: AnimatedVisibilityScope, moving: Boolean): PlayerMotion {
    val movingState = rememberUpdatedState(moving)
    // Of this side's own visibility: an animation of the seekable transition above it fell back to its first value
    // when that one ended
    val progress = side.transition.animateFloat(
        // Quick at first, gently to a stop; the parts all share it, so their ways stay straight and even (owner)
        transitionSpec = { spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.0005f) },
        label = "playerProgress",
    ) { if (it == EnterExitState.Visible) 1f else 0f }
    return remember(bar, progress) { PlayerMotion(bar, progress, movingState) }
}

/** The progress at which what only now playing has starts to appear. */
private const val CONTENT_START = 0.6f

/** The progress at which the texts are above play. */
private const val PAST_PLAY = 0.25f

/** The width over which a text fades out before play. */
private val TEXT_FADE = 16.dp
