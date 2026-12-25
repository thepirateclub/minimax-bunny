package ru.thepirate.bunny.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.ui.icons.CarrotGlyph

/**
 * Витрина набора иконок на экране проверки: весь набор из ChatIcons в цвете, в одноцветном виде,
 * в малом размере и на светлой и тёмной подложке. Набор берётся из реестра, поэтому витрина
 * показывает ровно те иконки, которые использует код.
 */
@Composable
internal fun IconAtlasSection() {
    SectionTitle(stringResource(R.string.icon_check_section_menu))
    AtlasGrid(colored = true, iconSize = BunnyIconSize.Large)
    SectionTitle(stringResource(R.string.icon_check_section_actions))
    AtlasGrid(colored = false, iconSize = BunnyIconSize.Medium)
    SectionTitle(stringResource(R.string.icon_check_section_activity))
    AtlasGrid(colored = true, iconSize = BunnyIconSize.Small)
    SectionTitle(stringResource(R.string.icon_check_section_panels))
    PanelGrid(background = Color.White, border = true)
    Spacer(Modifier.height(6.dp))
    PanelGrid(background = Color(0xFF1B1B1F), border = false)
}

@Composable
private fun AtlasGrid(colored: Boolean, iconSize: Dp) {
    ChatIcons.all.chunked(4).forEach { row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            row.forEach { glyph ->
                AtlasCell(
                    glyph = glyph,
                    iconSize = iconSize,
                    colored = colored,
                    modifier = Modifier.weight(1f),
                )
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun AtlasCell(glyph: CarrotGlyph, iconSize: Dp, colored: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
            shape = RoundedCornerShape(BunnyRadius.Control),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (colored) {
                    BunnyIcon(imageVector = glyph.color, modifier = Modifier.size(iconSize))
                } else {
                    Icon(
                        imageVector = glyph.mono,
                        contentDescription = null,
                        modifier = Modifier.size(iconSize),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = stringResource(glyph.nameRes),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

/** Весь набор на фиксированной подложке: светлой и тёмной, независимо от темы приложения. */
@Composable
private fun PanelGrid(background: Color, border: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(BunnyRadius.Control),
        color = background,
        border = if (border) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ChatIcons.all.chunked(10).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    row.forEach { glyph ->
                        BunnyIcon(
                            imageVector = glyph.color,
                            modifier = Modifier.size(BunnyIconSize.Medium),
                        )
                    }
                }
            }
        }
    }
}
