package ru.thepirate.bunny.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

/** Иконка интерфейса: линейный вектор из ChatIcons или готовая картинка из ресурсов. */
sealed interface UiIcon {
    data class Vector(val image: ImageVector) : UiIcon

    data class Picture(@param:DrawableRes val res: Int) : UiIcon
}

/** Рисует иконку: вектор тонируется цветом темы, картинка показывается как есть. */
@Composable
fun UiIconImage(
    icon: UiIcon,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    tint: Color = LocalContentColor.current,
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
