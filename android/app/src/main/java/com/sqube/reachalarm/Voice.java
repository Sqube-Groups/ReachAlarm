package com.sqube.reachalarm;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a spoken or shared English sentence into an alarm, on the phone, without any online service.
 * The iPhone app has the same rules in Voice.swift; shared/voice-cases.json tests both.
 */
final class Voice {
    /** "travel", "arrive", "leave", "time", or "search" when it is just a place. */
    String kind = "search";
    String place = "";
    String text = "";
    int minutes, metres;
    LocalDate date;
    LocalTime time;
    /** How often, as in Alarm. */
    int every, days;

    private static final String[] WORDS = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight",
            "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen",
            "nineteen"};
    private static final String[] TENS = {"twenty", "thirty", "forty", "fifty"};
    private static final String[] MONTHS = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct",
            "nov", "dec"};
    private static final String MONTH = "(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*";
    private static final String DAY = "(monday|tuesday|wednesday|thursday|friday|saturday|sunday)";
    private static final String GO = "(?:i |we )?(?:am |are |'m )?(?:reach(?:ing)?|arriv(?:e|ing)(?: at| in)?|get(?:ting)? (?:to|near)"
            + "|com(?:e|ing) to|go(?:ing)? to|enter(?:ing)?|near(?:ing)?|close to|at|in)";
    private static final String EXIT = "(?:i |we )?(?:am |are |'m )?(?:leav(?:e|ing)|exit(?:ing)?|go(?:ing)? out of|get(?:ting)? out of)";
    private static final String WHEN = "(?:when(?:ever)?|once|as soon as|after|while|if)";
    private static final String REMIND = "(?:remind me|set (?:a |an )?reminder|add (?:a |an )?reminder|reminder)";

    static Voice parse(String said, LocalDateTime now) {
        Voice v = new Voice();
        String s = numbers(said.trim().replaceAll("\\s+", " ").replaceAll("[.!?]+$", ""));
        s = replace(s, "^(?:(?:hey|ok|okay|please|can you|could you)[, ]+)+", "");
        s = replace(s, ",? please$", "");
        s = v.every(s);
        s = v.when(s, now);
        if (v.every == Alarm.DAILY || v.every == Alarm.WEEKLY) v.date = null;

        Matcher m = find("(\\d+(?:\\.\\d+)?) ?(minutes?|mins?|hours?|hrs?|kilomet(?:er|re)s?|kms?|miles?|met(?:er|re)s?|m)"
                + " (?:before|away from|from|prior to|ahead of)(?: " + GO + ")? (.+)$", s);
        if (m != null) {
            double n = Double.parseDouble(m.group(1));
            String unit = m.group(2).toLowerCase(Locale.ROOT);
            v.kind = "travel";
            if (unit.startsWith("h")) v.minutes = (int) Math.round(n * 60);
            else if (unit.startsWith("min")) v.minutes = (int) Math.round(n);
            else if (unit.startsWith("k")) v.metres = (int) Math.round(n * 1000);
            else if (unit.startsWith("mile")) v.metres = (int) Math.round(n * 1609);
            else v.metres = (int) Math.round(n);
            v.place = place(m.group(3));
            return v;
        }

        boolean remind = find("^" + REMIND + "\\b", s) != null || find("\\bremind me\\b", s) != null;
        if (remind) {
            // "when I reach X remind me to Y", then "remind me to Y when I reach X", then "... at X"
            if ((m = find("^" + WHEN + " (" + EXIT + "|" + GO + ") (.+?),? (?:then )?" + REMIND + " (.+)$", s)) != null) {
                v.at(m.group(1), m.group(2), m.group(3));
            } else if ((m = find(REMIND + " (.*?) ?\\b" + WHEN + " (" + EXIT + "|" + GO + ") (.+)$", s)) != null) {
                v.at(m.group(2), m.group(3), m.group(1));
            } else if (v.time == null && (m = find(REMIND + " (.+) (at|near) (.+)$", s)) != null) {
                v.at(m.group(2), m.group(3), m.group(1));
            } else if (v.time != null && (m = find(REMIND + " (.+) (near) (.+)$", s)) != null) {
                v.at(m.group(2), m.group(3), m.group(1));
            } else {
                m = find(REMIND + " ?(.*)$", s);
                v.kind = v.time != null || v.every != Alarm.ONCE ? "time" : "arrive";
                v.text = task(m == null ? "" : m.group(1));
            }
            return v;
        }

        if ((m = find("^(?:wake(?: me)?(?: up)?|alert(?: me)?|alarm(?: me)?|ring|notify me|set (?:an? )?alarm|tell me)"
                + "(?: up)?(?: (?:" + WHEN + "|before|for))?(?: " + GO + ")? (.+)$", s)) != null) {
            v.kind = "travel";
            v.place = place(m.group(1));
            return v;
        }
        v.place = place(replace(s, "^(?:search(?: for)?|find|show(?: me)?|go to|take me to|navigate to) ", ""));
        return v;
    }

    private void at(String verb, String where, String what) {
        kind = find("^" + EXIT + "$", verb) != null ? "leave" : "arrive";
        place = place(where);
        text = task(what);
    }

    /** Takes "every day", "every Monday and Friday", "every month on the 5th" out of the sentence. */
    private String every(String s) {
        Matcher m;
        String on = "(?:(?:every|each|on) )", list = DAY + "s?(?:(?:,? and |, ?| )" + DAY + "s?)*";
        if (find("\\b(?:every|each) time\\b|\\bwhenever\\b", s) != null) {
            every = Alarm.DAILY; // each visit
            s = replace(s, "\\b(?:every|each) time(?: when)?\\b", "when");
        }
        if ((m = find("\\b(?:every ?day|daily|each day|every (morning|evening|night))\\b", s)) != null) {
            every = Alarm.DAILY;
            s = cut(s, m);
        } else if ((m = find("\\b" + on + "?(?:week ?days|(?<=every )week ?day|(?<=each )week ?day)\\b", s)) != null) {
            every = Alarm.WEEKLY;
            days = Alarm.WEEKDAYS;
            s = cut(s, m);
        } else if ((m = find("\\b" + on + "?(?:week ?ends|(?<=every )week ?end)\\b", s)) != null) {
            every = Alarm.WEEKLY;
            days = Alarm.WEEKEND;
            s = cut(s, m);
        } else if ((m = find("\\b(?:every|each) " + list + "\\b", s)) != null) {
            every = Alarm.WEEKLY;
            Matcher d = Pattern.compile(DAY, Pattern.CASE_INSENSITIVE).matcher(m.group());
            while (d.find()) days |= 1 << (DayOfWeek.valueOf(d.group(1).toUpperCase(Locale.ROOT)).getValue() - 1);
            s = cut(s, m);
        } else if ((m = find("\\b(?:every month|monthly|each month)(?: on (?:the )?(\\d{1,2})(?:st|nd|rd|th)?)?\\b", s)) != null) {
            every = Alarm.MONTHLY;
            monthDay = m.group(1) == null ? 0 : Integer.parseInt(m.group(1));
            s = cut(s, m);
        }
        return s;
    }

    private int monthDay;

    /** Takes the day and time out of the sentence. */
    private String when(String s, LocalDateTime now) {
        Matcher m;
        if ((m = find("\\b(?:at|after|from|by) (\\d{1,2})(?:[:.](\\d{2}))? ?(a\\.?m\\.?|p\\.?m\\.?)(?![a-z])", s)) != null
                || (m = find("\\b(?:at|after|from|by) (\\d{1,2})[:.](\\d{2})()\\b", s)) != null
                || (m = find("\\b(?:at|after|from|by) (\\d{1,2})() o'?clock()", s)) != null) {
            int h = Integer.parseInt(m.group(1));
            int min = m.group(2) == null || m.group(2).isEmpty() ? 0 : Integer.parseInt(m.group(2));
            String half = m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.ROOT);
            if (half.startsWith("p") && h < 12) h += 12;
            if (half.startsWith("a") && h == 12) h = 0;
            if (h < 24 && min < 60) {
                time = LocalTime.of(h, min);
                s = cut(s, m);
            }
        }
        if ((m = find("\\bday after tomorrow\\b", s)) != null) {
            date = now.toLocalDate().plusDays(2);
            s = cut(s, m);
        } else if ((m = find("\\btomorrow\\b", s)) != null) {
            date = now.toLocalDate().plusDays(1);
            s = cut(s, m);
        } else if ((m = find("\\b(?:today|tonight)\\b", s)) != null) {
            date = now.toLocalDate();
            s = cut(s, m);
        } else if ((m = find("\\b(?:on|next|this) " + DAY + "\\b", s)) != null) {
            date = now.toLocalDate().with(TemporalAdjusters.next(
                    DayOfWeek.valueOf(m.group(1).toUpperCase(Locale.ROOT))));
            s = cut(s, m);
        } else if ((m = find("\\bon (?:the )?(\\d{1,2})(?:st|nd|rd|th)?(?: of)? " + MONTH + "\\b", s)) != null) {
            if (day(m.group(1), m.group(2), now)) s = cut(s, m);
        } else if ((m = find("\\bon " + MONTH + " (\\d{1,2})(?:st|nd|rd|th)?\\b", s)) != null) {
            if (day(m.group(2), m.group(1), now)) s = cut(s, m);
        }
        if (every == Alarm.MONTHLY && monthDay >= 1 && monthDay <= 31 && date == null) {
            date = now.toLocalDate();
            // The first month long enough, so that "the 31st" stays the 31st.
            while (date.getDayOfMonth() != monthDay) date = date.plusDays(1);
        }
        if (time != null && date == null) {
            date = now.toLocalDate();
            if (!time.isAfter(now.toLocalTime())) date = date.plusDays(1);
        }
        return s;
    }

    private boolean day(String d, String month, LocalDateTime now) {
        int mon = java.util.Arrays.asList(MONTHS).indexOf(month.toLowerCase(Locale.ROOT)) + 1;
        try {
            date = LocalDate.of(now.getYear(), mon, Integer.parseInt(d));
            if (date.isBefore(now.toLocalDate())) date = date.plusYears(1);
            return true;
        } catch (DateTimeException e) {
            return false;
        }
    }

    private static String cut(String s, Matcher m) {
        return (s.substring(0, m.start()) + " " + s.substring(m.end())).replaceAll("\\s+", " ").trim();
    }

    private static String numbers(String s) {
        s = replace(s, "\\bhalf an? hour\\b", "30 minutes");
        s = replace(s, "\\ban? (hour|km|kilomet(?:er|re)|mile|minute)\\b", "1 $1");
        for (int t = 0; t < TENS.length; t++) {
            for (int i = 9; i > 0; i--) {
                s = replace(s, "\\b" + TENS[t] + "[ -]" + WORDS[i] + "\\b", String.valueOf(20 + 10 * t + i));
            }
        }
        // Only where a unit follows, so that names such as "Seven Hills" survive.
        String unit = "(?= ?(?:minutes?|mins?|hours?|hrs?|kilomet|kms?\\b|miles?|met(?:er|re)|a\\.?m|p\\.?m|o'?clock))";
        for (int t = 0; t < TENS.length; t++) s = replace(s, "\\b" + TENS[t] + "\\b" + unit, String.valueOf(20 + 10 * t));
        for (int i = 0; i < WORDS.length; i++) s = replace(s, "\\b" + WORDS[i] + "\\b" + unit, String.valueOf(i));
        return s;
    }

    private static String place(String s) {
        s = replace(s.trim(), "^(?:the|my) ", "");
        return replace(s, "[ ,]+$", "");
    }

    private static String task(String s) {
        s = replace(s.trim(), "^(?:to|about|that|for) ", "");
        s = replace(s, "[ ,]+$", "");
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    private static Matcher find(String regex, String s) {
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(s);
        return m.find() ? m : null;
    }

    private static String replace(String s, String regex, String with) {
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(s).replaceAll(with);
    }
}
