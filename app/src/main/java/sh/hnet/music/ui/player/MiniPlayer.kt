@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package sh.hnet.music.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.hnet.music.R
import sh.hnet.music.data.LibraryTrack
import sh.hnet.music.playback.PlayerState
import sh.hnet.music.ui.components.Cover
import sh.hnet.music.ui.components.TooltipIconButton

/** The bar above the navigation bar while something is queued (SPEC §9.1). */
@Composable
fun MiniPlayer(
    track: LibraryTrack?,
    state: PlayerState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpen: () -> Unit,
    place: BarPlace,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(MINI_PLAYER_RADIUS),
        // It floats over the content, as a floating toolbar does: a light shadow sets it apart where the
        // tone alone is too close to the rows under it (Settings)
        shadowElevation = MINI_PLAYER_ELEVATION,
        modifier = modifier
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .onGloballyPositioned { place.surface = it.boundsInRoot() }
            .fillMaxWidth()
            .heightIn(min = 64.dp),
    ) {
        BarContent(track, state, onPlayPause, onNext, { part, width -> with(place) { Modifier.barPlace(part, width) } }, Modifier.clickable(onClick = onOpen)) {
            Cover(track, RoundedCornerShape(MINI_COVER_RADIUS), Modifier.size(MINI_COVER_SIZE).onGloballyPositioned { place.cover = it.boundsInRoot() }, player = true)
        }
    }
}

/**
 * What the bar shows on its surface: here, and over now playing's while that grows from the bar, without the [cover].
 * [part] is on each part now playing has too, given the width of its text or icon; [still]: a long title doesn't scroll.
 */
@Composable
fun BarContent(
    track: LibraryTrack?,
    state: PlayerState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    part: @Composable (PlayerPart, () -> Float) -> Modifier,
    modifier: Modifier = Modifier,
    still: Boolean = false,
    cover: @Composable () -> Unit = { Spacer(Modifier.size(MINI_COVER_SIZE)) },
) {
    val title = track?.displayTitle.orEmpty()
    val artists = track?.artists?.joinToString(", ").orEmpty()
    val description = stringResource(R.string.content_description_now_playing, title, artists)
    val playLabel = stringResource(if (state.isPlaying) R.string.content_description_pause else R.string.content_description_play)
    val nextLabel = stringResource(R.string.content_description_next)
    // An icon button's icon
    val icon = with(LocalDensity.current) { 24.dp.toPx() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        cover()
        Spacer(Modifier.width(COVER_GAP))
        Column(
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {
                contentDescription = description
                customActions = listOf(
                    CustomAccessibilityAction(playLabel) { onPlayPause(); true },
                    CustomAccessibilityAction(nextLabel) { onNext(); true },
                )
            },
        ) {
            // As in the player: a long title scrolls, a new track starts from the beginning. The fade fits the
            // gap after the cover
            key(title) {
                val width = remember { TextWidth() }
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, softWrap = false, onTextLayout = width::onLayout, modifier = part(PlayerPart.TITLE, width::get).titleMarquee(fade = COVER_GAP, still = still))
            }
            if (artists.isNotEmpty()) {
                val width = remember { TextWidth() }
                Text(
                    artists,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = width::onLayout,
                    modifier = part(PlayerPart.ARTIST, width::get),
                )
            }
        }
        TooltipIconButton(if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow, playLabel, onPlayPause, part(PlayerPart.PLAY) { icon })
        TooltipIconButton(R.drawable.ic_skip_next, nextLabel, onNext, part(PlayerPart.NEXT) { icon }, enabled = state.hasNext)
    }
}

/** The cover's corners; on the way to now playing they grow to [COVER_RADIUS]. */
val MINI_COVER_RADIUS = 12.dp

private val MINI_COVER_SIZE = 48.dp

/** Between the cover and the texts. */
private val COVER_GAP = 12.dp

/** The bar's corners; now playing has none. */
val MINI_PLAYER_RADIUS = 24.dp

/** M3 elevation level 2. */
val MINI_PLAYER_ELEVATION = 3.dp
