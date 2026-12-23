package ru.thepirate.bunny.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.data.PcStatus
import ru.thepirate.bunny.data.RcDeviceBinding

/**
 * Экран после подключения: честный успех с конкретным ПК и единственной кнопкой
 * «Написать Bunny». Пока статус не Connected, показывается прежняя карточка статуса.
 */
@Composable
internal fun ConnectedPcScreen(
    pc: RcDeviceBinding,
    status: PcStatus,
    onAction: (PcStatusAction) -> Unit,
    onWriteBunny: () -> Unit,
) {
    val ui = rcSuccessUi(status, pc.deviceName)
    Column(modifier = Modifier.fillMaxWidth()) {
        if (ui.connected) {
            SuccessContent(ui = ui, onWriteBunny = onWriteBunny)
        } else {
            PcStatusCard(
                status = status,
                subject = stringResource(ui.pcLabelRes),
                onAction = onAction,
            )
        }
    }
}

@Composable
private fun SuccessContent(ui: RcSuccessUi, onWriteBunny: () -> Unit) {
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        SuccessCheckBadge()
        Spacer(Modifier.width(12.dp))
        Text(
            text = stringResource(ui.titleRes),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    Spacer(Modifier.height(16.dp))
    BunnyCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = ChatIcons.Monitor, size = 40.dp, iconSize = 20.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(ui.pcLabelRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (ui.pcName != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = ui.pcName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(ui.connectionRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
    val action = ui.action
    if (action != null && action.primary) {
        Spacer(Modifier.height(16.dp))
        BunnyButton(
            text = stringResource(action.labelRes),
            onClick = onWriteBunny,
            icon = ChatIcons.Edit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Галочка успеха: один короткий конечный показ, без анимации при выключенных анимациях. */
@Composable
private fun SuccessCheckBadge() {
    val animationsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val animate = SuccessCheck.shouldAnimate(animationsEnabled)
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) {
        if (animate) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = SuccessCheck.DURATION_MS,
                    easing = FastOutSlowInEasing,
                ),
            )
        } else {
            progress.snapTo(1f)
        }
    }
    val value = progress.value
    Box(
        modifier = Modifier
            .size(40.dp)
            .graphicsLayer {
                scaleX = SuccessCheck.scale(value)
                scaleY = SuccessCheck.scale(value)
                alpha = SuccessCheck.alpha(value)
            }
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = ChatIcons.Check,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}
