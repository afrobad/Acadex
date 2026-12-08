package edu.diu.acadex.service;

import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class DeterministicDateResolver {

    private static final Pattern ISO_DATE = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b");
    private static final Pattern DAY_MONTH_YEAR = Pattern.compile(
            "(?i)\\b(\\d{1,2})\\s+(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)(?:,?\\s*(\\d{4}))?\\b");
    private static final Pattern MONTH_DAY_YEAR = Pattern.compile(
            "(?i)\\b(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\s+(\\d{1,2})(?:st|nd|rd|th)?(?:,?\\s*(\\d{4}))?\\b");
    private static final Pattern IN_DAYS = Pattern.compile("(?i)\\bin\\s+(\\d{1,2})\\s+days?\\b");
    private static final Pattern WEEKDAY_PHRASE = Pattern.compile(
            "(?i)\\b(next|this|on)\\s+(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b");
    private static final Pattern TIME_RANGE = Pattern.compile(
            "(?i)\\b(\\d{1,2}:\\d{2})\\s*(am|pm)?\\s*(?:-|to|–)\\s*(\\d{1,2}:\\d{2})\\s*(am|pm)?\\b");
    private static final Pattern SINGLE_TIME = Pattern.compile(
            "(?i)(?:at|@)\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b");

    private static final Map<String, Month> MONTHS = Map.ofEntries(
            Map.entry("jan", Month.JANUARY), Map.entry("january", Month.JANUARY),
            Map.entry("feb", Month.FEBRUARY), Map.entry("february", Month.FEBRUARY),
            Map.entry("mar", Month.MARCH), Map.entry("march", Month.MARCH),
            Map.entry("apr", Month.APRIL), Map.entry("april", Month.APRIL),
            Map.entry("may", Month.MAY),
            Map.entry("jun", Month.JUNE), Map.entry("june", Month.JUNE),
            Map.entry("jul", Month.JULY), Map.entry("july", Month.JULY),
            Map.entry("aug", Month.AUGUST), Map.entry("august", Month.AUGUST),
            Map.entry("sep", Month.SEPTEMBER), Map.entry("september", Month.SEPTEMBER),
            Map.entry("oct", Month.OCTOBER), Map.entry("october", Month.OCTOBER),
            Map.entry("nov", Month.NOVEMBER), Map.entry("november", Month.NOVEMBER),
            Map.entry("dec", Month.DECEMBER), Map.entry("december", Month.DECEMBER)
    );

    public LocalDate resolveDate(String text, LocalDate referenceDate) {
        LocalDate ref = referenceDate != null ? referenceDate : LocalDate.now();
        if (text == null || text.isBlank()) return null;

        Matcher iso = ISO_DATE.matcher(text);
        if (iso.find()) {
            try {
                return LocalDate.parse(iso.group(1));
            } catch (Exception ignored) {}
        }

        Matcher dmy = DAY_MONTH_YEAR.matcher(text);
        if (dmy.find()) {
            LocalDate parsed = buildMonthDay(dmy.group(2), Integer.parseInt(dmy.group(1)), dmy.group(3), ref);
            if (parsed != null) return parsed;
        }

        Matcher mdy = MONTH_DAY_YEAR.matcher(text);
        if (mdy.find()) {
            LocalDate parsed = buildMonthDay(mdy.group(1), Integer.parseInt(mdy.group(2)), mdy.group(3), ref);
            if (parsed != null) return parsed;
        }

        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("today")) return ref;
        if (lower.contains("tomorrow")) return ref.plusDays(1);

        Matcher inDays = IN_DAYS.matcher(lower);
        if (inDays.find()) {
            return ref.plusDays(Integer.parseInt(inDays.group(1)));
        }

        Matcher wd = WEEKDAY_PHRASE.matcher(lower);
        if (wd.find()) {
            String qualifier = wd.group(1);
            DayOfWeek targetDay = DayOfWeek.valueOf(wd.group(2).toUpperCase(Locale.ROOT));
            if ("next".equals(qualifier)) {
                return ref.with(TemporalAdjusters.next(targetDay));
            }
            return ref.with(TemporalAdjusters.nextOrSame(targetDay));
        }
        return null;
    }

    public LocalDateTime[] resolveEventWindow(String text, LocalDate date) {
        if (text == null || date == null) return null;
        Matcher range = TIME_RANGE.matcher(text);
        if (range.find()) {
            LocalTime start = parseTime(range.group(1), range.group(2));
            LocalTime end = parseTime(range.group(3), range.group(4) != null ? range.group(4) : range.group(2));
            if (start != null && end != null && !end.isBefore(start)) {
                return new LocalDateTime[]{LocalDateTime.of(date, start), LocalDateTime.of(date, end)};
            }
        }
        Matcher single = SINGLE_TIME.matcher(text);
        if (single.find()) {
            String min = single.group(2) != null ? single.group(2) : "00";
            LocalTime start = parseTime(single.group(1) + ":" + min, single.group(3));
            if (start != null) {
                return new LocalDateTime[]{LocalDateTime.of(date, start), LocalDateTime.of(date, start.plusHours(1))};
            }
        }
        return null;
    }

    private LocalDate buildMonthDay(String monthRaw, int day, String yearRaw, LocalDate ref) {
        Month month = MONTHS.get(monthRaw.toLowerCase(Locale.ROOT));
        if (month == null) return null;
        int year = yearRaw != null ? Integer.parseInt(yearRaw) : ref.getYear();
        try {
            LocalDate candidate = LocalDate.of(year, month, day);
            if (yearRaw == null && candidate.isBefore(ref.minusMonths(6))) {
                candidate = candidate.plusYears(1);
            }
            return candidate;
        } catch (Exception ex) {
            return null;
        }
    }

    private LocalTime parseTime(String hhmm, String amPm) {
        try {
            String[] parts = hhmm.split(":");
            int h = Integer.parseInt(parts[0]);
            int m = Integer.parseInt(parts[1]);
            if (amPm != null) {
                String ap = amPm.toLowerCase(Locale.ROOT);
                if ("pm".equals(ap) && h < 12) h += 12;
                if ("am".equals(ap) && h == 12) h = 0;
            }
            return LocalTime.of(h, m);
        } catch (Exception ex) {
            return null;
        }
    }
}
