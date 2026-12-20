package com.android.systemui.cocoon

import com.android.systemui.cocoon.domain.CocoonInteractor
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionType
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionFilter
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionDecisionProvider
import com.android.systemui.statusbar.notification.collection.NotificationEntry
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import javax.inject.Inject

@SysUISingleton
class CocoonStartable
@Inject
constructor(
    private val interactor: CocoonInteractor,
    private val interruptionDecisionProvider: VisualInterruptionDecisionProvider,
) : CoreStartable {

    override fun start() {
        interactor.init()
        // What the bar shows does not also pop up as a heads-up notification
        interruptionDecisionProvider.addFilter(
            object :
                VisualInterruptionFilter(
                    types = setOf(VisualInterruptionType.PEEK),
                    reason = "shown in the Cocoon",
                ) {
                override fun shouldSuppress(entry: NotificationEntry): Boolean =
                    interactor.settings.shouldSuppressHeadsUp(entry.sbn)
            }
        )
    }
}

