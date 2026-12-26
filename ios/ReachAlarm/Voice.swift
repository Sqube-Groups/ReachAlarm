import Foundation

/// Turns a spoken English sentence into an alarm, on the phone. Same rules as Voice.java in the Android app;
/// shared/voice-cases.json tests both.
struct Voice {
    enum Kind: String { case travel, arrive, leave, time, search }

    var kind = Kind.search
    var place = ""
    var text = ""
    var minutes = 0
    var metres = 0
    /// "2026-12-27" and "18:00", as read on a clock at the place.
    var date: String?
    var time: String?
    var every = Alarm.Every.once
    /// Bit 0 is Monday, as in Alarm.
    var days = 0
    private var monthDay = 0

    private static let words = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"]
    private static let tens = ["twenty", "thirty", "forty", "fifty"]
    private static let months = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]
    private static let dayList = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"]
    private static let go = "(?:i |we )?(?:am |are |'m )?(?:reach(?:ing)?|arriv(?:e|ing)(?: at| in)?|get(?:ting)? (?:to|near)"
        + "|com(?:e|ing) to|go(?:ing)? to|enter(?:ing)?|near(?:ing)?|close to|at|in)"
    private static let exit = "(?:i |we )?(?:am |are |'m )?(?:leav(?:e|ing)|exit(?:ing)?|go(?:ing)? out of|get(?:ting)? out of)"
    private static let when = "(?:when(?:ever)?|once|as soon as|after|while|if)"
    private static let remind = "(?:remind me|set (?:a |an )?reminder|add (?:a |an )?reminder|reminder)"

    static func parse(_ said: String, now: Date = Date(), calendar: Calendar = .current) -> Voice {
        var v = Voice()
        var s = said.trimmingCharacters(in: .whitespacesAndNewlines)
        s = s.replacingOccurrences(of: "\u{2019}", with: "'")
        s = numbers(swap(swap(s, "\\s+", " "), "[.!?]+$", ""))
        s = swap(s, "^(?:(?:hey|ok|okay|please|can you|could you)[, ]+)+", "")
        s = swap(s, ",? please$", "")
        s = v.takeEvery(s)
        s = v.takeTime(s, now, calendar)
        if v.every == .daily || v.every == .weekly { v.date = nil }

        if let m = find("(\\d+(?:\\.\\d+)?) ?(minutes?|mins?|hours?|hrs?|kilomet(?:er|re)s?|kms?|miles?|met(?:er|re)s?|m)"
            + " (?:before|away from|from|prior to|ahead of)(?: \(go))? (.+)$", s) {
            let n = Double(m[1]) ?? 0, unit = m[2].lowercased()
            v.kind = .travel
            if unit.hasPrefix("h") { v.minutes = Int((n * 60).rounded()) }
            else if unit.hasPrefix("min") { v.minutes = Int(n.rounded()) }
            else if unit.hasPrefix("k") { v.metres = Int((n * 1000).rounded()) }
            else if unit.hasPrefix("mile") { v.metres = Int((n * 1609).rounded()) }
            else { v.metres = Int(n.rounded()) }
            v.place = tidyPlace(m[3])
            return v
        }

        if find("^\(remind)\\b", s) != nil || find("\\bremind me\\b", s) != nil {
            if let m = find("^\(when) (\(exit)|\(go)) (.+?),? (?:then )?\(remind) (.+)$", s) {
                v.at(m[1], m[2], m[3])
            } else if let m = find("\(remind) (.*?) ?\\b\(when) (\(exit)|\(go)) (.+)$", s) {
                v.at(m[2], m[3], m[1])
            } else if v.time == nil, let m = find("\(remind) (.+) (at|near) (.+)$", s) {
                v.at(m[2], m[3], m[1])
            } else if v.time != nil, let m = find("\(remind) (.+) (near) (.+)$", s) {
                v.at(m[2], m[3], m[1])
            } else {
                v.kind = v.time != nil || v.every != .once ? .time : .arrive
                v.text = task(find("\(remind) ?(.*)$", s)?[1] ?? "")
            }
            return v
        }

        if let m = find("^(?:wake(?: me)?(?: up)?|alert(?: me)?|alarm(?: me)?|ring|notify me|set (?:an? )?alarm|tell me)"
            + "(?: up)?(?: (?:\(when)|before|for))?(?: \(go))? (.+)$", s) {
            v.kind = .travel
            v.place = tidyPlace(m[1])
            return v
        }
        v.place = tidyPlace(swap(s, "^(?:search(?: for)?|find|show(?: me)?|go to|take me to|navigate to) ", ""))
        return v
    }

    private mutating func at(_ verb: String, _ place: String, _ what: String) {
        kind = Voice.find("^\(Voice.exit)$", verb) != nil ? .leave : .arrive
        self.place = Voice.tidyPlace(place)
        text = Voice.task(what)
    }

    /// Takes "every day", "every Monday and Friday", "every month on the 5th" out of the sentence.
    private mutating func takeEvery(_ input: String) -> String {
        var s = input
        let on = "(?:(?:every|each|on) )", day = "(?:" + Voice.dayList.joined(separator: "|") + ")"
        let list = "\(day)s?(?:(?:,? and |, ?| )\(day)s?)*"
        if Voice.find("\\b(?:every|each) time\\b|\\bwhenever\\b", s) != nil {
            every = .daily // each visit
            s = Voice.swap(s, "\\b(?:every|each) time(?: when)?\\b", "when")
        }
        if let m = Voice.find("\\b(?:every ?day|daily|each day|every (?:morning|evening|night))\\b", s) {
            every = .daily
            s = Voice.cut(s, m[0])
        } else if let m = Voice.find("\\b\(on)?(?:week ?days|(?<=every )week ?day|(?<=each )week ?day)\\b", s) {
            every = .weekly
            days = Alarm.weekdays
            s = Voice.cut(s, m[0])
        } else if let m = Voice.find("\\b\(on)?(?:week ?ends|(?<=every )week ?end)\\b", s) {
            every = .weekly
            days = Alarm.weekend
            s = Voice.cut(s, m[0])
        } else if let m = Voice.find("\\b(?:every|each) \(list)\\b", s) {
            every = .weekly
            for (i, name) in Voice.dayList.enumerated() where m[0].lowercased().contains(name) { days |= 1 << ((i + 6) % 7) }
            s = Voice.cut(s, m[0])
        } else if let m = Voice.find("\\b(?:every month|monthly|each month)(?: on (?:the )?(\\d{1,2})(?:st|nd|rd|th)?)?\\b", s) {
            every = .monthly
            monthDay = Int(m[1]) ?? 0
            s = Voice.cut(s, m[0])
        }
        return s
    }

    private mutating func takeTime(_ input: String, _ now: Date, _ cal: Calendar) -> String {
        var s = input
        if let m = Voice.find("\\b(?:at|after|from|by) (\\d{1,2})(?:[:.](\\d{2}))? ?(a\\.?m\\.?|p\\.?m\\.?)(?![a-z])", s)
            ?? Voice.find("\\b(?:at|after|from|by) (\\d{1,2})[:.](\\d{2})()\\b", s)
            ?? Voice.find("\\b(?:at|after|from|by) (\\d{1,2})() o'?clock()", s) {
            var h = Int(m[1]) ?? 99
            let min = Int(m[2]) ?? 0, half = m[3].lowercased()
            if half.hasPrefix("p") && h < 12 { h += 12 }
            if half.hasPrefix("a") && h == 12 { h = 0 }
            if h < 24 && min < 60 {
                time = String(format: "%02d:%02d", h, min)
                s = Voice.cut(s, m[0])
            }
        }
        func plus(_ days: Int) -> String { Voice.day(cal.date(byAdding: .day, value: days, to: now)!, cal) }
        let dayNames = Voice.dayList.joined(separator: "|"), month = "(" + Voice.months.joined(separator: "|") + ")[a-z]*"
        if let m = Voice.find("\\bday after tomorrow\\b", s) {
            date = plus(2)
            s = Voice.cut(s, m[0])
        } else if let m = Voice.find("\\btomorrow\\b", s) {
            date = plus(1)
            s = Voice.cut(s, m[0])
        } else if let m = Voice.find("\\b(?:today|tonight)\\b", s) {
            date = plus(0)
            s = Voice.cut(s, m[0])
        } else if let m = Voice.find("\\b(?:on|next|this) (\(dayNames))\\b", s) {
            let want = Voice.dayList.firstIndex(of: m[1].lowercased())! + 1
            let ahead = (want - cal.component(.weekday, from: now) + 7) % 7
            date = plus(ahead == 0 ? 7 : ahead)
            s = Voice.cut(s, m[0])
        } else if let m = Voice.find("\\bon (?:the )?(\\d{1,2})(?:st|nd|rd|th)?(?: of)? \(month)\\b", s) {
            if setDay(m[1], m[2], now, cal) { s = Voice.cut(s, m[0]) }
        } else if let m = Voice.find("\\bon \(month) (\\d{1,2})(?:st|nd|rd|th)?\\b", s) {
            if setDay(m[2], m[1], now, cal) { s = Voice.cut(s, m[0]) }
        }
        if every == .monthly, (1...31).contains(monthDay), date == nil {
            // The first month long enough, so that "the 31st" stays the 31st.
            for i in 0..<62 where Int(plus(i).suffix(2)) == monthDay {
                date = plus(i)
                break
            }
        }
        if let t = time, date == nil {
            let c = cal.dateComponents([.hour, .minute], from: now)
            date = plus(t > String(format: "%02d:%02d", c.hour!, c.minute!) ? 0 : 1)
        }
        return s
    }

    private mutating func setDay(_ d: String, _ month: String, _ now: Date, _ cal: Calendar) -> Bool {
        guard let mon = Voice.months.firstIndex(of: month.lowercased()), let dd = Int(d) else { return false }
        for year in [cal.component(.year, from: now), cal.component(.year, from: now) + 1] {
            let c = DateComponents(year: year, month: mon + 1, day: dd)
            guard c.isValidDate(in: cal), let at = cal.date(from: c) else { continue }
            if at >= cal.startOfDay(for: now) {
                date = Voice.day(at, cal)
                return true
            }
        }
        return false
    }

    private static func day(_ d: Date, _ cal: Calendar) -> String {
        let c = cal.dateComponents([.year, .month, .day], from: d)
        return String(format: "%04d-%02d-%02d", c.year!, c.month!, c.day!)
    }

    private static func cut(_ s: String, _ part: String) -> String {
        guard let r = s.range(of: part) else { return s }
        return swap(s.replacingCharacters(in: r, with: " "), "\\s+", " ").trimmingCharacters(in: .whitespaces)
    }

    private static func numbers(_ input: String) -> String {
        var s = swap(input, "\\bhalf an? hour\\b", "30 minutes")
        s = swap(s, "\\ban? (hour|km|kilomet(?:er|re)|mile|minute)\\b", "1 $1")
        for (t, ten) in tens.enumerated() {
            for i in 1...9 { s = swap(s, "\\b\(ten)[ -]\(words[i])\\b", String(20 + 10 * t + i)) }
        }
        // Only where a unit follows, so that names such as "Seven Hills" survive.
        let unit = "(?= ?(?:minutes?|mins?|hours?|hrs?|kilomet|kms?\\b|miles?|met(?:er|re)|a\\.?m|p\\.?m|o'?clock))"
        for (t, ten) in tens.enumerated() { s = swap(s, "\\b\(ten)\\b\(unit)", String(20 + 10 * t)) }
        for (i, w) in words.enumerated() { s = swap(s, "\\b\(w)\\b\(unit)", String(i)) }
        return s
    }

    private static func tidyPlace(_ s: String) -> String {
        swap(swap(s.trimmingCharacters(in: .whitespaces), "^(?:the|my) ", ""), "[ ,]+$", "")
    }

    private static func task(_ s: String) -> String {
        let t = swap(swap(s.trimmingCharacters(in: .whitespaces), "^(?:to|about|that|for) ", ""), "[ ,]+$", "")
        return t.prefix(1).uppercased() + t.dropFirst()
    }

    private static func find(_ pattern: String, _ s: String) -> [String]? {
        guard let r = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive),
              let m = r.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) else { return nil }
        return (0..<m.numberOfRanges).map { i in Range(m.range(at: i), in: s).map { String(s[$0]) } ?? "" }
    }

    private static func swap(_ s: String, _ pattern: String, _ with: String) -> String {
        s.replacingOccurrences(of: pattern, with: with, options: [.regularExpression, .caseInsensitive])
    }
}
