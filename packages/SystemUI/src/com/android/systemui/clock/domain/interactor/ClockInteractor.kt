/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.clock.domain.interactor

import android.content.Context
import android.content.Intent
import android.icu.lang.UCharacter
import android.icu.text.DateFormat
import android.icu.text.DateTimePatternGenerator
import android.icu.text.DisplayContext
import android.icu.text.SimpleDateFormat
import android.icu.util.TimeZone as TimeZoneIcu
import android.provider.AlarmClock
import com.android.systemui.clock.data.repository.ClockRepository
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.util.time.DateFormatUtil
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

@SysUISingleton
class ClockInteractor
@Inject
constructor(
    @param:ShadeDisplayAware private val context: Context,
    private val clockRepository: ClockRepository,
    private val activityStarter: ActivityStarter,
    private val dateFormatUtil: DateFormatUtil,
    @param:Background private val backgroundScope: CoroutineScope,
    @param:Background private val backgroundDispatcher: CoroutineDispatcher,
) {
    private val longerDateFormatString =
        context.getString(R.string.abbrev_wday_month_day_no_year_alarm)
    private val shorterDateFormatString = context.getString(R.string.abbrev_month_day_no_year)

    private val currentTimeZone: StateFlow<TimeZone> = clockRepository.currentTimeZone

    val onTimeFormatChange: Flow<Unit> = clockRepository.onTimeFormatChange
    val currentTime: StateFlow<Date> = clockRepository.currentTime
    val showSeconds: StateFlow<Boolean> = clockRepository.showSeconds

    fun launchClockActivity() {
        val nextAlarmIntentValue = clockRepository.nextAlarmIntent.value
        if (nextAlarmIntentValue != null) {
            activityStarter.postStartActivityDismissingKeyguard(nextAlarmIntentValue)
        } else {
            activityStarter.postStartActivityDismissingKeyguard(
                Intent(AlarmClock.ACTION_SHOW_ALARMS),
                0,
            )
        }
    }

    /** The current formatters that can turn a current time into texts to be used on the UI. */
    private val formatters: StateFlow<ClockFormatters> =
        combine(onTimeFormatChange, showSeconds, currentTimeZone) { _, showSeconds, timeZone ->
                createFormatters(showSeconds, timeZone)
            }
            .flowOn(backgroundDispatcher)
            .stateIn(
                scope = backgroundScope,
                started = SharingStarted.Eagerly,
                initialValue = createFormatters(showSeconds.value, currentTimeZone.value),
            )

    /** The current value of the texts to be used for the time on the UI. */
    val formattedClockTexts: StateFlow<FormattedClockTexts> =
        combine(formatters, currentTime) { formatters, currentTime ->
                createFormattedClockTexts(formatters, currentTime)
            }
            .flowOn(backgroundDispatcher)
            .stateIn(
                scope = backgroundScope,
                started = SharingStarted.Eagerly,
                initialValue = createFormattedClockTexts(formatters.value, currentTime.value),
            )

    /** The current value of the texts to be used for the date on the UI. */
    val formattedDateTexts: StateFlow<FormattedDateTexts> =
        combine(formatters, currentTime) { formatters, currentTime ->
                createFormattedDateTexts(formatters, currentTime)
            }
            .flowOn(backgroundDispatcher)
            .stateIn(
                scope = backgroundScope,
                started = SharingStarted.Eagerly,
                initialValue = createFormattedDateTexts(formatters.value, currentTime.value),
            )

    // Formats [currentTime] with the formatters from [formatters] that output the current time.
    // This function is not thread-safe because the formatters are not thread-safe.
    private fun createFormattedClockTexts(
        formatters: ClockFormatters,
        currentTime: Date,
    ): FormattedClockTexts {
        return FormattedClockTexts(
            clockTextAmPmShown = formatters.clockTextAmPmShown.format(currentTime),
            clockTextAmPmGone = formatters.clockTextAmPmGone.format(currentTime),
        )
    }

    // Formats [currentTime] with the formatters from [formatters] that output the current date.
    // This function is not thread-safe because the formatters are not thread-safe.
    private fun createFormattedDateTexts(
        formatters: ClockFormatters,
        currentTime: Date,
    ): FormattedDateTexts {
        val res =
            FormattedDateTexts(
                longerDate = formatters.longerDate.format(currentTime),
                shorterDate = formatters.shorterDate.format(currentTime),
            )
        return res
    }

    private fun createFormatters(showSeconds: Boolean, timeZone: TimeZone): ClockFormatters {
        val clockTextFormatString = getClockTextFormatString(showSeconds)
        return ClockFormatters(
            clockTextAmPmShown = createSimpleDateFormat(clockTextFormatString, timeZone),
            clockTextAmPmGone =
                createSimpleDateFormat(removeDayPeriod(clockTextFormatString), timeZone),
            longerDate = createDateFormat(longerDateFormatString, timeZone),
            shorterDate = createDateFormat(shorterDateFormatString, timeZone),
        )
    }

    /**
     * Returns the locale's pattern for the time in the user's 12- or 24-hour format. The locale
     * decides the hour's padding ("HH:mm" in en_US, "H:mm" in ja), the separator ("H.mm" in fi) and
     * where the day period goes ("h:mm a" in en_US, "a h:mm" in ko).
     */
    private fun getClockTextFormatString(showSeconds: Boolean): String {
        val skeleton = if (dateFormatUtil.is24HourFormat) "Hm" else "hm"
        return DateTimePatternGenerator.getInstance(Locale.getDefault())
            .getBestPattern(if (showSeconds) skeleton + "s" else skeleton)
    }

    /**
     * Returns [pattern] without its day period fields ("a", "b" or "B", e.g. "PM" or "in the
     * evening"), each with the whitespace that separated it from the time. Quoted text is kept.
     */
    private fun removeDayPeriod(pattern: String): String {
        val result = StringBuilder(pattern.length)
        var quoted = false
        // Set after a leading day period, whose separating whitespace follows it.
        var dropWhitespace = false
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            if (c == '\'') {
                quoted = !quoted
            } else if (!quoted && (c == 'a' || c == 'b' || c == 'B')) {
                while (i < pattern.length && pattern[i] == c) i++
                while (result.isNotEmpty() && UCharacter.isUWhiteSpace(result.last().code)) {
                    result.setLength(result.length - 1)
                }
                dropWhitespace = result.isEmpty()
                continue
            } else if (dropWhitespace && !quoted && UCharacter.isUWhiteSpace(c.code)) {
                i++
                continue
            }
            dropWhitespace = false
            result.append(c)
            i++
        }
        return result.toString()
    }

    // ICU rather than java.text, which prints nothing for the "b" and "B" day periods.
    private fun createSimpleDateFormat(formatString: String, timeZone: TimeZone): SimpleDateFormat {
        return SimpleDateFormat(formatString, Locale.getDefault()).apply {
            this.timeZone = timeZone.toIcuTimeZone()
        }
    }

    private fun createDateFormat(formatString: String?, timeZone: TimeZone): DateFormat {
        return DateFormat.getInstanceForSkeleton(formatString, Locale.getDefault()).apply {
            setContext(DisplayContext.CAPITALIZATION_FOR_STANDALONE)
            this.timeZone = timeZone.toIcuTimeZone()
        }
    }

    private fun TimeZone.toIcuTimeZone(): TimeZoneIcu =
        TimeZoneIcu.getFrozenTimeZone(id).takeIf { it != TimeZoneIcu.UNKNOWN_ZONE }
            ?: TimeZoneIcu.getDefault()
}

/**
 * Holds the "formatter" objects that can be used to turn a current time instant into texts that
 * should be used on the UI.
 *
 * Note that ALL OF THESE are not thread-safe:
 * https://developer.android.com/reference/kotlin/android/icu/text/DateFormat#synchronization
 */
private data class ClockFormatters(
    /** Formats the visible text on the clock, with AM/PM shown. */
    val clockTextAmPmShown: SimpleDateFormat,

    /** Formats the visible text on the clock, with AM/PM gone. */
    val clockTextAmPmGone: SimpleDateFormat,

    /** Formats a longer representation of the current date. */
    val longerDate: DateFormat,

    /** Formats a shorter representation of the current date. */
    val shorterDate: DateFormat,
)

/** Holds texts to be used for the time on the UI. */
data class FormattedClockTexts(val clockTextAmPmShown: String, val clockTextAmPmGone: String)

/** Holds texts to be used for the date part on the UI. */
data class FormattedDateTexts(val longerDate: String, val shorterDate: String)
