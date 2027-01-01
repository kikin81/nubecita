package net.kikin.nubecita.feature.onboarding.impl.welcome.steps

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import net.kikin.nubecita.feature.onboarding.impl.R

/** Step 2: interest chips, any number selected (none is fine). */
@Composable
internal fun InterestsStep(
    tags: ImmutableList<String>,
    selectedTags: ImmutableSet<String>,
    onToggleTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        StepHeader(
            title = stringResource(R.string.new_account_interests_title),
            body = stringResource(R.string.new_account_interests_body),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tags.forEach { tag ->
                FilterChip(
                    selected = tag in selectedTags,
                    onClick = { onToggleTag(tag) },
                    label = { Text(interestLabel(tag)) },
                    shapes = FilterChipDefaults.shapes(),
                )
            }
        }
    }
}

@Composable
private fun interestLabel(tag: String): String = interestLabelRes(tag)?.let { stringResource(it) } ?: tag

@StringRes
private fun interestLabelRes(tag: String): Int? =
    when (tag) {
        "animals" -> R.string.new_account_interest_animals
        "art" -> R.string.new_account_interest_art
        "books" -> R.string.new_account_interest_books
        "comedy" -> R.string.new_account_interest_comedy
        "comics" -> R.string.new_account_interest_comics
        "culture" -> R.string.new_account_interest_culture
        "dev" -> R.string.new_account_interest_dev
        "education" -> R.string.new_account_interest_education
        "finance" -> R.string.new_account_interest_finance
        "food" -> R.string.new_account_interest_food
        "gaming" -> R.string.new_account_interest_gaming
        "journalism" -> R.string.new_account_interest_journalism
        "movies" -> R.string.new_account_interest_movies
        "music" -> R.string.new_account_interest_music
        "nature" -> R.string.new_account_interest_nature
        "news" -> R.string.new_account_interest_news
        "pets" -> R.string.new_account_interest_pets
        "photography" -> R.string.new_account_interest_photography
        "politics" -> R.string.new_account_interest_politics
        "science" -> R.string.new_account_interest_science
        "sports" -> R.string.new_account_interest_sports
        "tech" -> R.string.new_account_interest_tech
        "tv" -> R.string.new_account_interest_tv
        "writers" -> R.string.new_account_interest_writers
        else -> null
    }
