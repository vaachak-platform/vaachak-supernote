//! Study D04: clip centerlines against a continuous swept capsule, not sampled erase dots.
use crate::model::InkPoint;

type Point = (f64, f64);
type Interval = (f64, f64);

fn sub(a: Point, b: Point) -> Point {
    (a.0 - b.0, a.1 - b.1)
}
fn dot(a: Point, b: Point) -> f64 {
    a.0 * b.0 + a.1 * b.1
}
fn cross(a: Point, b: Point) -> f64 {
    a.0 * b.1 - a.1 * b.0
}
fn xy(p: &InkPoint) -> Point {
    (f64::from(p.x), f64::from(p.y))
}
fn intersect(a: Interval, b: Interval) -> Option<Interval> {
    let lo = a.0.max(b.0);
    let hi = a.1.min(b.1);
    (lo <= hi).then_some((lo, hi))
}
fn band(start: f64, delta: f64, lo: f64, hi: f64) -> Option<Interval> {
    if delta.abs() <= 1e-15 {
        return (lo <= start && start <= hi).then_some((0.0, 1.0));
    }
    let a = (lo - start) / delta;
    let b = (hi - start) / delta;
    intersect((a.min(b), a.max(b)), (0.0, 1.0))
}
fn disk(a: Point, d: Point, center: Point, r: f64) -> Option<Interval> {
    let v = sub(a, center);
    let aa = dot(d, d);
    let cc = dot(v, v) - r * r;
    if aa <= 1e-30 {
        return (cc <= 0.0).then_some((0.0, 1.0));
    }
    let bb = dot(v, d);
    let disc = bb * bb - aa * cc;
    if disc < 0.0 {
        return None;
    }
    let q = disc.sqrt();
    intersect(((-bb - q) / aa, (-bb + q) / aa), (0.0, 1.0))
}
fn capsule(a: Point, d: Point, p: Point, q: Point, r: f64, out: &mut Vec<Interval>) {
    out.extend(disk(a, d, p, r));
    let axis = sub(q, p);
    let len2 = dot(axis, axis);
    if len2 <= 1e-30 {
        return;
    }
    out.extend(disk(a, d, q, r));
    let v = sub(a, p);
    let width = r * len2.sqrt();
    if let (Some(along), Some(across)) = (
        band(dot(v, axis), dot(d, axis), 0.0, len2),
        band(cross(v, axis), cross(d, axis), -width, width),
    ) {
        out.extend(intersect(along, across));
    }
}
fn cuts(a: Point, b: Point, path: &[Point], radius: f64) -> Vec<Interval> {
    let mut raw = Vec::new();
    let d = sub(b, a);
    if path.len() == 1 {
        raw.extend(disk(a, d, path[0], radius));
    } else {
        for pair in path.windows(2) {
            capsule(a, d, pair[0], pair[1], radius, &mut raw);
        }
    }
    raw.sort_unstable_by(|a, b| a.0.total_cmp(&b.0));
    let mut merged: Vec<Interval> = Vec::new();
    for (lo, hi) in raw {
        if let Some(last) = merged.last_mut() {
            if lo <= last.1 + 1e-12 {
                last.1 = last.1.max(hi);
                continue;
            }
        }
        merged.push((lo, hi));
    }
    merged
}
fn interpolate(a: InkPoint, b: InkPoint, t: f64) -> InkPoint {
    if t <= 0.0 {
        return a;
    }
    if t >= 1.0 {
        return b;
    }
    let lerp = |x: f32, y: f32| (f64::from(x) + (f64::from(y) - f64::from(x)) * t) as f32;
    InkPoint {
        x: lerp(a.x, b.x),
        y: lerp(a.y, b.y),
        pressure: lerp(a.pressure, b.pressure),
        tilt_x: a.tilt_x.zip(b.tilt_x).map(|(x, y)| lerp(x, y)),
        tilt_y: a.tilt_y.zip(b.tilt_y).map(|(x, y)| lerp(x, y)),
        timestamp_ms: (f64::from(a.timestamp_ms)
            + (f64::from(b.timestamp_ms) - f64::from(a.timestamp_ms)) * t)
            .round() as u32,
    }
}
fn append(run: &mut Vec<InkPoint>, p: InkPoint) {
    if run.last() != Some(&p) {
        run.push(p);
    }
}
fn flush(run: &mut Vec<InkPoint>, runs: &mut Vec<Vec<InkPoint>>) {
    if !run.is_empty() {
        runs.push(std::mem::take(run));
    }
}

/// None = no intersection. Some(empty) = fully erased. Other runs preserve paint order.
pub(super) fn clip(points: &[InkPoint], path: &[Point], radius: f64) -> Option<Vec<Vec<InkPoint>>> {
    if points.len() == 1 {
        return (!cuts(xy(&points[0]), xy(&points[0]), path, radius).is_empty()).then(Vec::new);
    }
    let mut hit = false;
    let mut run = Vec::new();
    let mut runs = Vec::new();
    for pair in points.windows(2) {
        let a = pair[0];
        let b = pair[1];
        let mut cursor = 0.0;
        for (lo, hi) in cuts(xy(&a), xy(&b), path, radius) {
            if hi - lo <= 1e-12 {
                continue;
            }
            hit = true;
            if lo > cursor {
                append(&mut run, interpolate(a, b, cursor));
                append(&mut run, interpolate(a, b, lo));
            }
            flush(&mut run, &mut runs);
            cursor = hi;
        }
        if cursor < 1.0 {
            append(&mut run, interpolate(a, b, cursor));
            append(&mut run, b);
        }
    }
    flush(&mut run, &mut runs);
    hit.then_some(runs)
}
