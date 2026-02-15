package com.android.systemui.keyguard.smartspace

import android.annotation.DimenRes
import android.annotation.StyleRes
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Handler
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.updateLayoutParams
import com.android.internal.graphics.ColorUtils
import com.android.systemui.plugins.BcSmartspaceConfigPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceView
import com.android.systemui.plugins.FalsingManager
import com.android.systemui.res.R

/** Base class of the lockscreen smartspace views, which use the color of the lockscreen text. */
abstract class LockscreenSmartspaceView(context: Context, attrs: AttributeSet?) :
    LinearLayout(context, attrs), SmartspaceView {
    private var primaryTextColor = Color.WHITE
    private var dozeAmount = 0f
    private val textBounds = Rect()

    override fun registerDataProvider(plugin: BcSmartspaceDataPlugin?) {}

    override fun registerConfigProvider(configProvider: BcSmartspaceConfigPlugin?) {}

    override fun setUiSurface(uiSurface: String?) {}

    override fun setBgHandler(bgHandler: Handler?) {}

    override fun setFalsingManager(falsingManager: FalsingManager?) {}

    override fun setPrimaryTextColor(color: Int) {
        primaryTextColor = color
        updateTextColor()
    }

    override fun setDozeAmount(amount: Float) {
        dozeAmount = amount
        updateTextColor()
    }

    private fun updateTextColor() {
        // The text is white while dozing.
        onTextColorChanged(ColorUtils.blendARGB(primaryTextColor, Color.WHITE, dozeAmount))
    }

    /** Applies the text color to the content of the view. */
    protected abstract fun onTextColorChanged(color: Int)

    /** Returns a copy of the drawable, since a drawable can only be shown by a single view. */
    protected fun copyDrawable(drawable: Drawable): Drawable =
        drawable.constantState?.newDrawable(resources)?.mutate() ?: drawable.mutate()

    /** Applies the text style again, which depends on the configuration. */
    protected fun updateTextDimensions(
        textView: TextView,
        @StyleRes style: Int = R.style.TextAppearance_Keyguard_Smartspace,
    ) {
        textView.setTextAppearance(style)
    }

    /** Applies the dimensions of the lockscreen icons to the icon, which is followed by text. */
    protected fun updateIconDimensions(
        icon: ImageView,
        @DimenRes size: Int = R.dimen.widget_icon_size,
        @DimenRes padding: Int = R.dimen.widget_icon_padding,
    ) {
        icon.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            width = resources.getDimensionPixelSize(size)
            height = width
            marginEnd = resources.getDimensionPixelSize(padding)
        }
    }

    /**
     * Vertically centers the icon on the capital letters and digits of the text that follows it,
     * rather than on the text view, which also has space for ascenders and descenders. They have to
     * be laid out in the same parent.
     */
    protected fun centerIconOnText(icon: View, textView: TextView) {
        textView.paint.getTextBounds("H", 0, 1, textBounds)
        val textCenter = textView.top + textView.baseline + textBounds.exactCenterY()
        icon.translationY = textCenter - (icon.top + icon.height / 2f)
    }
}
