//! The usable screen areas (one per monitor) the pet can move in.

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Rect {
    pub x: f32,
    pub y: f32,
    pub w: f32,
    pub h: f32,
}

impl Rect {
    pub fn new(x: f32, y: f32, w: f32, h: f32) -> Self {
        Self { x, y, w, h }
    }
    pub fn right(&self) -> f32 {
        self.x + self.w
    }
    pub fn bottom(&self) -> f32 {
        self.y + self.h
    }
    pub fn contains(&self, x: f32, y: f32) -> bool {
        self.spans_x(x) && y >= self.y && y < self.bottom()
    }
    fn spans_x(&self, x: f32) -> bool {
        x >= self.x && x < self.right()
    }
    pub fn intersect(&self, o: &Rect) -> Option<Rect> {
        let (x, y) = (self.x.max(o.x), self.y.max(o.y));
        let (r, b) = (self.right().min(o.right()), self.bottom().min(o.bottom()));
        (r > x && b > y).then(|| Rect::new(x, y, r - x, b - y))
    }
    fn distance_sq(&self, x: f32, y: f32) -> f32 {
        let dx = (self.x - x).max(x - self.right()).max(0.0);
        let dy = (self.y - y).max(y - self.bottom()).max(0.0);
        dx * dx + dy * dy
    }
}

#[derive(Clone, Debug, PartialEq)]
pub struct World {
    areas: Vec<Rect>,
}

impl World {
    /// `areas` must not be empty; an empty list falls back to one 1280x720 area.
    pub fn new(mut areas: Vec<Rect>) -> Self {
        if areas.is_empty() {
            areas.push(Rect::new(0.0, 0.0, 1280.0, 720.0));
        }
        Self { areas }
    }

    pub fn is_open(&self, x: f32, y: f32) -> bool {
        self.areas.iter().any(|a| a.contains(x, y))
    }

    pub fn nearest(&self, x: f32, y: f32) -> Rect {
        *self
            .areas
            .iter()
            .min_by(|a, b| a.distance_sq(x, y).total_cmp(&b.distance_sq(x, y)))
            .expect("World always has an area")
    }

    /// The first ground at or below `y` in column `x`.
    pub fn floor(&self, x: f32, y: f32) -> f32 {
        let below = self
            .areas
            .iter()
            .filter(|a| a.spans_x(x) && a.bottom() >= y - 0.5)
            .map(Rect::bottom)
            .min_by(f32::total_cmp);
        below.unwrap_or_else(|| self.nearest(x, y).bottom())
    }

    /// The top of the highest area in column `x`.
    pub fn ceiling(&self, x: f32, y: f32) -> f32 {
        self.areas
            .iter()
            .filter(|a| a.spans_x(x))
            .map(|a| a.y)
            .min_by(f32::total_cmp)
            .unwrap_or_else(|| self.nearest(x, y).y)
    }

    /// Moves a pet (feet at `x`,`y`, size `w`x`h`) fully inside the area
    /// its middle is closest to.
    pub fn clamp(&self, x: f32, y: f32, w: f32, h: f32) -> (f32, f32) {
        let a = self.nearest(x, y - h / 2.0);
        let half = (w / 2.0).min(a.w / 2.0);
        (
            x.clamp(a.x + half, a.right() - half),
            y.clamp((a.y + h).min(a.bottom()), a.bottom()),
        )
    }
}
