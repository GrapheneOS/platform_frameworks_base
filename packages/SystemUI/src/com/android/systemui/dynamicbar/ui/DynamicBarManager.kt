package com.android.systemui.dynamicbar.ui

import com.android.systemui.statusbar.notification.interruption.VisualInterruptionType
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionFilter
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionDecisionProvider
import com.android.systemui.statusbar.notification.collection.NotificationEntry
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import javax.inject.Inject

@SysUISingleton
class DynamicBarManager
@Inject
constructor(
    private val viewModel: DynamicBarChipViewModel,
    private val interruptionDecisionProvider: VisualInterruptionDecisionProvider,
) : CoreStartable {

    override fun start() {
        viewModel.interactor.init()
        // What the bar shows does not also pop up as a heads-up notification
        interruptionDecisionProvider.addFilter(
            object :
                VisualInterruptionFilter(
                    types = setOf(VisualInterruptionType.PEEK),
                    reason = "shown in the Dynamic Bar",
                ) {
                override fun shouldSuppress(entry: NotificationEntry): Boolean =
                    viewModel.interactor.settings.shouldSuppressHeadsUp(entry.sbn)
            }
        )
    }
}

