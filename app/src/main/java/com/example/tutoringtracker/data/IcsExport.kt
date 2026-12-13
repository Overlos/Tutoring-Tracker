package com.example.tutoringtracker.data

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** All lessons that are not skipped as an iCalendar file (times are local "floating" times). */
fun buildIcs(lessons: List<Lesson>, names: Map<Long, String>, summary: (String) -> String): String {
    val stamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    val now = LocalDateTime.now(ZoneOffset.UTC).format(stamp) + "Z"
    fun escape(text: String) =
        text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r", "").replace("\n", "\\n")

    val out = StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Tutoring Tracker//EN\r\n")
    lessons.filter { it.status != LessonStatus.SKIPPED }
        .sortedWith(compareBy<Lesson> { it.epochDay }.thenBy { it.startMinutes })
        .forEach { lesson ->
            out.append("BEGIN:VEVENT\r\n")
                .append("UID:lesson-").append(lesson.id).append("@tutoringtracker\r\n")
                .append("DTSTAMP:").append(now).append("\r\n")
                .append("DTSTART:").append(lesson.startDateTime().format(stamp)).append("\r\n")
                .append("DTEND:").append(lesson.endDateTime().format(stamp)).append("\r\n")
                .append("SUMMARY:").append(escape(summary(names[lesson.studentId] ?: "?"))).append("\r\n")
            if (lesson.notes.isNotBlank()) out.append("DESCRIPTION:").append(escape(lesson.notes)).append("\r\n")
            out.append("END:VEVENT\r\n")
        }
    return out.append("END:VCALENDAR\r\n").toString()
}
