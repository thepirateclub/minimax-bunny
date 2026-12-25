package ru.thepirate.bunny.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

/** Иконка интерфейса: вектор из ChatIcons или готовая картинка из ресурсов. */
sealed interface UiIcon {
    data class Vector(val image: ImageVector) : UiIcon

    data class Picture(@param:DrawableRes val res: Int) : UiIcon
}

/**
 * Рисует иконку: вектор набора - в его собственных цветах, картинка - как есть.
 * Цветной вид не тонируется; одноцветный вид (вариант Mono) передаётся вместе с tint.
 */
@Composable
fun UiIconImage(
    icon: UiIcon,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    tint: Color = Color.Unspecified,
) {
    when (icon) {
        is UiIcon.Vector -> Icon(
            imageVector = icon.image,
            contentDescription = contentDescription,
            modifier = modifier,
            tint = tint,
        )
        is UiIcon.Picture -> Image(
            painter = painterResource(icon.res),
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit,
        )
    }
}

/** Иконка набора в её цветах: оранжевое тело, зелёный лист, тёмный контур. */
@Composable
fun BunnyIcon(
    imageVector: ImageVector,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    tint: Color = Color.Unspecified,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
    )
}
