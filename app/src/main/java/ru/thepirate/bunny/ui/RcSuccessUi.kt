package ru.thepirate.bunny.ui

import androidx.annotation.StringRes
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.PcStatus

/** Куда ведёт единственная главная кнопка успешного подключения. */
object RcSuccessDestination {
    /** Стартовый экран Bunny: при привязанном ПК он сразу открывает главный диалог. */
    const val MAIN_DIALOG = Routes.CHAT
}

/** Одно действие на экране успеха: кнопка «Написать Bunny» в главный диалог. */
data class RcSuccessAction(
    @param:StringRes val labelRes: Int,
    val destination: String,
    val primary: Boolean,
)

/**
 * Честная модель экрана успеха Remote control: «Всё готово» и кнопка «Написать Bunny»
 * только при реально подтверждённом статусе Connected. Имя компьютера - вторичная подпись
 * к человеческому ярлыку «Компьютер», без технических ID и повторов.
 */
data class RcSuccessUi(
    val connected: Boolean,
    @param:StringRes val titleRes: Int,
    @param:StringRes val pcLabelRes: Int,
    val pcName: String?,
    @param:StringRes val connectionRes: Int,
    val action: RcSuccessAction?,
)

fun rcSuccessUi(status: PcStatus, pcName: String?): RcSuccessUi {
    val connected = status == PcStatus.Connected
    return RcSuccessUi(
        connected = connected,
        titleRes = R.string.rc_wizard_success_title,
        pcLabelRes = R.string.rc_pc_name,
        pcName = pcName?.trim()?.takeIf { it.isNotEmpty() },
        connectionRes = R.string.rc_success_connection,
        action = if (connected) {
            RcSuccessAction(
                labelRes = R.string.rc_success_write_bunny,
                destination = RcSuccessDestination.MAIN_DIALOG,
                primary = true,
            )
        } else {
            null
        },
    )
}

/** Ограниченная галочка успеха: короткий показ и полный конечный кадр без анимаций. */
object SuccessCheck {
    const val DURATION_MS = 700

    fun shouldAnimate(animationsEnabled: Boolean): Boolean = animationsEnabled

    fun scale(progress: Float): Float = 0.88f + 0.12f * progress.coerceIn(0f, 1f)

    fun alpha(progress: Float): Float = progress.coerceIn(0f, 1f)
}
