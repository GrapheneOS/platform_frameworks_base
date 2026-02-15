package com.android.systemui.keyguard.smartspace

import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.systemui.SysuiTestCase
import com.android.systemui.shared.R as sharedR
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@SmallTest
@RunWith(AndroidJUnit4::class)
class LockscreenSmartspaceDatePluginTest : SysuiTestCase() {
    private val plugin = LockscreenSmartspaceDatePlugin()
    private val listener = mock<View.OnAttachStateChangeListener>()

    @Test
    fun getView_returnsDateViews() {
        val view = plugin.getView(context)
        val largeClockView = plugin.getLargeClockView(context)

        assertThat(view).isInstanceOf(LockscreenSmartspaceDateView::class.java)
        assertThat((view as View).id).isEqualTo(sharedR.id.date_smartspace_view)
        assertThat(largeClockView).isInstanceOf(LockscreenSmartspaceDateView::class.java)
        assertThat((largeClockView as View).id).isEqualTo(sharedR.id.date_smartspace_view_large)
    }

    @Test
    fun addOnAttachStateChangeListener_notifiesAboutAttachedViews() {
        val attachedView = plugin.getView(context) as View
        val detachedView = plugin.getLargeClockView(context) as View
        plugin.viewAttachListener.onViewAttachedToWindow(attachedView)

        plugin.addOnAttachStateChangeListener(listener)

        verify(listener).onViewAttachedToWindow(attachedView)
        verify(listener, never()).onViewAttachedToWindow(detachedView)
    }

    @Test
    fun viewAttachStateChange_notifiesListeners() {
        plugin.addOnAttachStateChangeListener(listener)
        val view = plugin.getView(context) as View

        plugin.viewAttachListener.onViewAttachedToWindow(view)
        verify(listener).onViewAttachedToWindow(view)

        plugin.viewAttachListener.onViewDetachedFromWindow(view)
        verify(listener).onViewDetachedFromWindow(view)

        // Detached views aren't reported to listeners that are added later.
        val laterListener = mock<View.OnAttachStateChangeListener>()
        plugin.addOnAttachStateChangeListener(laterListener)
        verify(laterListener, never()).onViewAttachedToWindow(any())
    }
}
