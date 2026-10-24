package com.hareskhan.parkinsonvoicepoc

import java.time.ZonedDateTime

object SnoozeTime {
    fun resolve(input: String, now: ZonedDateTime = ZonedDateTime.now()): Long {
        var text = input.lowercase().trim().removeSuffix(".").replace("a.m.","am").replace("p.m.","pm").replace("a.m","am").replace("p.m","pm")
            .replace(Regex("^(snooze|remind me)(\\s+for)?\\s+"), "")
        val words = mapOf("one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9", "ten" to "10", "eleven" to "11", "twelve" to "12", "thirty" to "30", "sixty" to "60", "ninety" to "90")
        for ((word, number) in words) text = text.replace(Regex("\\b" + word + "\\b"), number)
        val duration = Regex("^(\\d+)\\s*(?:minutes?|mins?)?$").matchEntire(text)
        if (duration != null) {
            val minutes = duration.groupValues[1].toLongOrNull() ?: error("Enter a smaller number of minutes.")
            require(minutes in 1..1440) { "Choose 1 to 1440 minutes." }
            return now.plusMinutes(minutes).toInstant().toEpochMilli()
        }
        val clock = Regex("^(?:until\\s+|at\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)$").matchEntire(text)
            ?: error("Enter minutes, such as 60, or a time with AM or PM, such as until 4 PM.")
        val hour = clock.groupValues[1].toInt()
        val minute = clock.groupValues[2].ifBlank { "0" }.toInt()
        require(hour in 1..12 && minute in 0..59) { "Enter a valid clock time." }
        val hour24 = hour % 12 + if (clock.groupValues[3] == "pm") 12 else 0
        var target = now.withHour(hour24).withMinute(minute).withSecond(0).withNano(0)
        if (!target.isAfter(now)) target = target.plusDays(1)
        return target.toInstant().toEpochMilli()
    }
}
