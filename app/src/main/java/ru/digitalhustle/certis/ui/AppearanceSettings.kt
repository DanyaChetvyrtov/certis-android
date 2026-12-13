package ru.digitalhustle.certis.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.digitalhustle.certis.R

internal enum class AppLanguage(val tag: String, @param:StringRes val label: Int) {
    Russian("ru", R.string.settings_russian),
    English("en", R.string.settings_english),
}

@Composable
internal fun AppearanceSettings(
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (Boolean) -> Unit,
) {
    val locales = LocalConfiguration.current.locales
    val currentLanguage = (0 until locales.size()).firstNotNullOfOrNull { index ->
        AppLanguage.entries.firstOrNull { it.tag == locales[index].language }
    } ?: AppLanguage.English
    CertisCard {
        Text(
            stringResource(R.string.settings_appearance),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        AppearanceChoice(
            label = R.string.settings_language,
            options = AppLanguage.entries.map { it to it.label },
            selected = currentLanguage,
            onSelect = onLanguageChange,
        )
        AppearanceChoice(
            label = R.string.settings_theme,
            options = listOf(false to R.string.settings_light, true to R.string.settings_dark),
            selected = isSystemInDarkTheme(),
            onSelect = onThemeChange,
        )
    }
}

@Composable
private fun <T> AppearanceChoice(
    @StringRes label: Int,
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (option, title) ->
                SegmentedButton(
                    selected = selected == option,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size, MaterialTheme.shapes.medium),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = colors.primaryContainer,
                        activeContentColor = colors.onPrimaryContainer,
                        activeBorderColor = colors.outlineVariant,
                        inactiveContainerColor = colors.surfaceContainer,
                        inactiveBorderColor = colors.outlineVariant,
                    ),
                    icon = {},
                    label = { Text(stringResource(title)) },
                )
            }
        }
    }
}
