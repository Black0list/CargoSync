package com.spring.logitrack.util;

import java.time.DayOfWeek;
import java.time.LocalDateTime;

public class DateUtils {

    public static LocalDateTime getNextBusinessDay(LocalDateTime date) {
        LocalDateTime nextDay = date.plusDays(1);
        while (isWeekend(nextDay)) {
            nextDay = nextDay.plusDays(1);
        }
        return nextDay;
    }

    private static boolean isWeekend(LocalDateTime date) {
        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }
}
