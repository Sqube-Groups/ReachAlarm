import Foundation

/// Decides when a travel alarm rings, from GPS fixes alone. Same rules as Eta.java in the Android app.
/// When the numbers are uncertain it leans towards ringing early: a missed stop is worse than a short wait.
final class Eta {
    enum Ring { case no, time, distance, here, passed }

    static let hereMetres = 250.0
    private let window = 300.0, recentSpan = 60.0

    let lat: Double, lng: Double
    /// One of these is zero.
    let leadSeconds: Double, leadMetres: Double

    private var samples: [(t: Double, odo: Double, left: Double)] = []
    private var anchor: (Double, Double)?
    private var odo = 0.0
    private var lastT: Double?
    private var factor = 1.3
    private var nearest = Double.infinity
    /// Last speed while really moving: a train at a signal has not become infinitely slow.
    private var cruise = 0.0
    /// Last rate at which the straight line was shrinking.
    private var closing = 0.0

    private(set) var straight = -1.0
    private(set) var road = -1.0
    private(set) var speed = 0.0
    /// Seconds to the destination, or -1 before there is any movement to judge by.
    private(set) var eta = -1.0

    init(lat: Double, lng: Double, leadSeconds: Double, leadMetres: Double) {
        self.lat = lat
        self.lng = lng
        self.leadSeconds = leadSeconds
        self.leadMetres = leadMetres
    }

    func setRoad(fromLat: Double, fromLng: Double, metres: Double) {
        let s = Eta.metres(fromLat, fromLng, lat, lng)
        if s > 300 { factor = max(1, min(3, metres / s)) }
    }

    /// - Parameter t: seconds on a steady clock
    func update(t: Double, lat la: Double, lng ln: Double, accuracy: Double) -> Ring {
        let d = Eta.metres(la, ln, lat, lng)
        if let last = lastT, t - last < 0.5 { return .no }
        if accuracy > 200 && accuracy > d / 10 { return .no } // too vague to act on this close
        if let last = lastT, let a = anchor {
            let step = Eta.metres(a.0, a.1, la, ln)
            if step / max(1, t - last) > 350 && step > 2000 { return .no } // glitch, not travel
            // Ignore wobble while standing still; slow walking still adds up.
            if step > 10 + min(accuracy, 40) {
                odo += step
                anchor = (la, ln)
            }
        } else {
            anchor = (la, ln)
        }
        lastT = t
        samples.append((t, odo, d))
        while samples.count > 2 && t - samples[1].t >= window { samples.removeFirst() }

        straight = d
        road = d * factor
        speed = averageSpeed(t)
        if speed >= 0.6 { cruise = speed }
        if speed >= 0.6, let first = samples.first, t - first.t >= 60 { closing = (first.left - d) / (t - first.t) }
        eta = cruise > 0 ? road / cruise : -1
        // The road is the one for cars. A train often runs straighter, so believe the approach itself when it is faster.
        if eta >= 0 && closing > 0.6 { eta = min(eta, d / closing) }

        nearest = min(nearest, d)
        if leadMetres > 0 && d <= leadMetres { return .distance }
        if d <= Eta.hereMetres { return .here }
        if leadSeconds > 0 && eta >= 0 && eta <= leadSeconds { return .time }
        if nearest < 1500 && d > nearest + 800 { return .passed }
        return .no
    }

    private func averageSpeed(_ t: Double) -> Double {
        guard let first = samples.first, t - first.t >= 20 else { return 0 }
        let all = (odo - first.odo) / (t - first.t)
        let from = samples.last { t - $0.t >= recentSpan } ?? first
        let recent = (odo - from.odo) / (t - from.t)
        return max(all, (all + recent) / 2) // speeding up counts at once, slowing down gradually
    }

    /// Seconds until it should ring at the present speed, or -1 if unknown.
    var ringIn: Double {
        if eta < 0 { return -1 }
        return max(0, leadMetres > 0 ? (straight - leadMetres) / cruise : eta - leadSeconds)
    }

    static func metres(_ la1: Double, _ ln1: Double, _ la2: Double, _ ln2: Double) -> Double {
        let r = Double.pi / 180
        let a = pow(sin((la2 - la1) * r / 2), 2) + cos(la1 * r) * cos(la2 * r) * pow(sin((ln2 - ln1) * r / 2), 2)
        return 2 * 6371008.8 * asin(min(1, sqrt(a)))
    }
}
