package com.android.systemui.keyguard.smartspace

import android.app.smartspace.SmartspaceTarget
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.VisibleForTesting
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.android.systemui.res.R

/**
 * Lockscreen smartspace view, which only shows the media target. Like in SystemUIGoogle, the icon
 * of the media app is shown before the artist.
 */
class LockscreenSmartspaceMediaView(context: Context, attrs: AttributeSet?) :
    LockscreenSmartspaceView(context, attrs) {
    private lateinit var titleView: TextView
    private lateinit var artistGroup: View
    private lateinit var iconView: ImageView
    private lateinit var artistView: TextView

    private var mediaTarget: SmartspaceTarget? = null
    private var previousDozeAmount = 0f
    private var showsMedia = false

    override fun onFinishInflate() {
        super.onFinishInflate()
        titleView = requireViewById(R.id.smartspace_media_title)
        artistGroup = requireViewById(R.id.smartspace_media_artist_group)
        iconView = requireViewById(R.id.smartspace_media_icon)
        artistView = requireViewById(R.id.smartspace_media_artist)
        updateDimensions()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        centerIconOnText(iconView, artistView)
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    public override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // The lockscreen sets the minimum size of this view where it has one for the smartspace
        // cards, which is above the large clock, and doesn't reset it where it doesn't have one.
        minimumWidth = 0
        minimumHeight = 0
        // Configuration changes aren't reported to this view while it's detached, which it is
        // unless it shows media.
        updateDimensions()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // This view isn't recreated when the configuration changes.
        updateDimensions()
    }

    override fun setMediaTarget(target: SmartspaceTarget?) {
        mediaTarget = target
        updateMedia()
    }

    override fun setDozeAmount(amount: Float) {
        super.setDozeAmount(amount)
        // Like in SystemUIGoogle, the media is shown partway through the transition to AOD and
        // hidden partway through the transition from it, rather than for all of the transitions.
        // The lockscreen media carousel is shown in the same place, so it would cover the media
        // here at the start of the transition to AOD and at the end of the transition from it.
        val isTransitioningToAod = amount > previousDozeAmount
        val isTransitioningFromAod = amount < previousDozeAmount
        previousDozeAmount = amount
        val showsMedia =
            when {
                amount == 1f || (isTransitioningToAod && amount >= DOZE_AMOUNT_THRESHOLD) -> true
                amount == 0f || (isTransitioningFromAod && 1f - amount >= DOZE_AMOUNT_THRESHOLD) ->
                    false
                else -> return
            }
        if (showsMedia != this.showsMedia) {
            this.showsMedia = showsMedia
            updateMedia()
        }
    }

    private fun updateMedia() {
        val action = if (showsMedia) mediaTarget?.headerAction else null
        val title = action?.title
        val artist = action?.subtitle
        val icon = action?.icon?.loadDrawable(context)
        titleView.text = title
        titleView.isVisible = !title.isNullOrEmpty()
        artistView.text = artist
        iconView.setImageDrawable(icon)
        iconView.isVisible = icon != null
        artistGroup.isVisible = !artist.isNullOrEmpty()
    }

    // The unlock animation of the launcher uses these.
    override fun getSelectedPage(): Int = -1

    override fun getCurrentCardTopPadding(): Int = 0

    override fun onTextColorChanged(color: Int) {
        titleView.setTextColor(color)
        iconView.imageTintList = ColorStateList.valueOf(color)
        artistView.setTextColor(color)
    }

    private fun updateDimensions() {
        // The lockscreen doesn't add a horizontal margin to the smartspace cards, which are
        // expected to have one themselves. This is the one that it adds to the date row above the
        // cards and to the notification icons below them, which aligns the media with them.
        val padding = resources.getDimensionPixelSize(R.dimen.smartspace_padding_horizontal)
        setPaddingRelative(padding, paddingTop, padding, paddingBottom)
        updateTextDimensions(titleView, R.style.TextAppearance_Keyguard_Smartspace_Title)
        artistGroup.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin =
                resources.getDimensionPixelSize(R.dimen.lockscreen_smartspace_subtitle_margin_top)
        }
        updateIconDimensions(
            iconView,
            R.dimen.lockscreen_smartspace_subtitle_icon_size,
            R.dimen.lockscreen_smartspace_subtitle_icon_padding,
        )
        updateTextDimensions(artistView, R.style.TextAppearance_Keyguard_Smartspace_Subtitle)
    }

    private companion object {
        // The doze amount at which SystemUIGoogle switches the smartspace cards between the
        // lockscreen and AOD ones.
        const val DOZE_AMOUNT_THRESHOLD = 0.36f
    }
}
