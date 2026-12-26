package net.kikin.nubecita.feature.feed.impl

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import net.kikin.nubecita.designsystem.component.PostCardShimmer

private const val SHIMMER_POST_COUNT = 6

/**
 * Placeholder posts for a feed whose own posts are not here yet. Drawn by
 * [FeedScreen] while a feed loads, and by [FeedHost] while it does not yet know
 * which feed to open, so going from one to the other changes nothing on screen.
 */
@Composable
internal fun FeedInitialLoading(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag(FeedTestTags.SHIMMER),
        contentPadding = contentPadding,
    ) {
        items(count = SHIMMER_POST_COUNT, key = { "shimmer-$it" }) { index ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    PostCardShimmer(showImagePlaceholder = index % 2 == 0)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}
