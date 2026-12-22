//! Time since something happened.

/// Starts with the first step after it was made. That step also covers the
/// time before, when the pet was resting, so its length must not count.
#[derive(Clone, Copy, Debug, Default)]
pub(crate) struct Since(Option<f32>);

impl Since {
    pub fn advance(&mut self, dt: f32) {
        self.0 = Some(self.0.map_or(0.0, |secs| secs + dt));
    }

    pub fn secs(self) -> f32 {
        self.0.unwrap_or(0.0)
    }
}
