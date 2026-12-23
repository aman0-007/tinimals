//! A character is a sprite sheet plus a small TOML file naming its animations.

use crate::{Motion, Move};
use serde::Deserialize;
use std::collections::HashMap;

/// Animations every character must define.
const REQUIRED: [&str; 6] = ["idle", "walk", "sleep", "drag", "fall", "land"];
const MAX_SHEET_BYTES: usize = 64 * 1024 * 1024;

#[derive(Clone, Debug)]
pub struct Frame {
    /// Straight (not premultiplied) RGBA, row by row.
    pub rgba: Vec<u8>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Animation {
    /// Cell numbers in the sheet, counted left to right, top to bottom.
    pub frames: Vec<usize>,
    /// How long each frame shows, in milliseconds.
    pub ms: Vec<u32>,
    /// The rest is for moves: how they carry the pet along,
    #[serde(default)]
    pub motion: Motion,
    /// the move that comes after,
    pub follow: Option<String>,
    /// what to say to see it, and what the pet answers.
    #[serde(default)]
    pub called: Vec<String>,
    pub says: Option<String>,
}

impl Animation {
    pub fn secs(&self) -> f32 {
        self.ms.iter().sum::<u32>() as f32 / 1000.0
    }
}

#[derive(Clone, Debug)]
pub struct Character {
    pub name: String,
    /// The size of the pet itself, without the spare room in its cells.
    pub width: usize,
    pub height: usize,
    pub frames: Vec<Frame>,
    pub animations: HashMap<String, Animation>,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Manifest {
    name: String,
    frame_width: usize,
    frame_height: usize,
    /// Spare room in every cell, for hats, ears and tails.
    #[serde(default)]
    room_above: usize,
    #[serde(default)]
    room_beside: usize,
    animations: HashMap<String, Animation>,
}

impl Character {
    /// Looks up an animation, using a similar required one for characters
    /// that do not have it.
    pub fn animation(&self, name: &str) -> &Animation {
        let fallback = match name {
            "run" => "walk",
            "leap" => "fall",
            "happy" | "sit" | "groom" | "stretch" | "yawn" | "grumpy" | "eat" | "tired" | "peek" | "watch" | "aim" | "snap" => "idle",
            other if Move::named(other).is_some() => "idle",
            other => other,
        };
        self.animations.get(name).unwrap_or_else(|| &self.animations[fallback])
    }

    pub fn load(manifest: &str, sheet_png: &[u8]) -> Result<Self, String> {
        let m: Manifest = toml::from_str(manifest).map_err(|e| e.to_string())?;
        if !(1..=256).contains(&m.frame_width) || !(1..=256).contains(&m.frame_height) {
            return Err("frame_width and frame_height must be between 1 and 256".into());
        }
        if m.room_above >= m.frame_height || m.room_beside >= m.frame_width.div_ceil(2) {
            return Err("room_above and room_beside leave nothing of the frame".into());
        }
        let frames = slice_sheet(sheet_png, m.frame_width, m.frame_height)?;
        for name in REQUIRED {
            if !m.animations.contains_key(name) {
                return Err(format!("missing animation \"{name}\""));
            }
        }
        for (name, a) in &m.animations {
            if a.frames.is_empty() || a.frames.len() != a.ms.len() {
                return Err(format!("\"{name}\" needs one ms value per frame"));
            }
            if a.frames.iter().any(|&f| f >= frames.len()) {
                return Err(format!("\"{name}\" uses a frame that is not in the sheet"));
            }
            if a.follow.as_ref().is_some_and(|f| Move::named(f).is_none()) {
                return Err(format!("\"{name}\" is followed by a move that does not exist"));
            }
            if a.ms.iter().any(|&ms| ms < 16) {
                return Err(format!("\"{name}\" has a frame shorter than 16 ms"));
            }
        }
        Ok(Self {
            name: m.name,
            width: m.frame_width - 2 * m.room_beside,
            height: m.frame_height - m.room_above,
            frames,
            animations: m.animations,
        })
    }
}

fn slice_sheet(png_bytes: &[u8], fw: usize, fh: usize) -> Result<Vec<Frame>, String> {
    let mut decoder = png::Decoder::new(std::io::Cursor::new(png_bytes));
    decoder.set_transformations(png::Transformations::EXPAND | png::Transformations::STRIP_16);
    let mut reader = decoder.read_info().map_err(|e| e.to_string())?;
    let size = reader
        .output_buffer_size()
        .filter(|&s| s <= MAX_SHEET_BYTES)
        .ok_or("the sprite sheet is too large")?;
    let mut buf = vec![0; size];
    let info = reader.next_frame(&mut buf).map_err(|e| e.to_string())?;
    if info.color_type != png::ColorType::Rgba {
        return Err("the sprite sheet must be a PNG with transparency (RGBA)".into());
    }
    let (w, h) = (info.width as usize, info.height as usize);
    let (cols, rows) = (w / fw, h / fh);
    if cols == 0 || rows == 0 {
        return Err("the sprite sheet is smaller than one frame".into());
    }
    let mut frames = Vec::with_capacity(cols * rows);
    for cell in 0..cols * rows {
        let (cx, cy) = (cell % cols * fw, cell / cols * fh);
        let mut rgba = Vec::with_capacity(fw * fh * 4);
        for y in cy..cy + fh {
            let start = (y * w + cx) * 4;
            rgba.extend_from_slice(&buf[start..start + fw * 4]);
        }
        frames.push(Frame { rgba });
    }
    Ok(frames)
}
