//! An area of the screen a person drags over: which windows show in it, and the picture of it.

use axp_cu::RawFrame;
use axp_cu::core::frame_delta::convert_to_rgb8;
use image::codecs::png::PngEncoder;
use image::imageops::{FilterType, resize};
use image::{ExtendedColorType, ImageEncoder, RgbImage};

use crate::desktop::{Answer, Bounds, Window, failed};
use crate::protocol::{Code, Refusal};

/// The longest side of the picture, in pixels.
const MAX_SIDE: u32 = 1600;

/// A window and the parts of the area where it can be seen.
#[derive(Debug, Clone, PartialEq)]
pub struct Shown {
    pub window: Window,
    pub parts: Vec<Bounds>,
}

impl Shown {
    /// The middle of the largest part: a place that is certainly this window's.
    pub fn middle(&self) -> (i32, i32) {
        let size = |part: &&Bounds| i64::from(part.width) * i64::from(part.height);
        let largest = self.parts.iter().max_by_key(size);
        largest.map_or((0, 0), |p| (p.x + p.width / 2, p.y + p.height / 2))
    }
}

pub fn common(a: Bounds, b: Bounds) -> Option<Bounds> {
    let (x, y) = (a.x.max(b.x), a.y.max(b.y));
    let width = (a.x + a.width).min(b.x + b.width) - x;
    let height = (a.y + a.height).min(b.y + b.height) - y;
    (width > 0 && height > 0).then_some(Bounds {
        x,
        y,
        width,
        height,
    })
}

/// What is left of `from` where `over` is not.
pub fn without(from: Bounds, over: Bounds) -> Vec<Bounds> {
    let Some(hole) = common(from, over) else {
        return vec![from];
    };
    let (right, bottom) = (from.x + from.width, from.y + from.height);
    let (hole_right, hole_bottom) = (hole.x + hole.width, hole.y + hole.height);
    let part = |x, y, right: i32, bottom: i32| Bounds {
        x,
        y,
        width: right - x,
        height: bottom - y,
    };
    [
        part(from.x, from.y, right, hole.y),
        part(from.x, hole_bottom, right, bottom),
        part(from.x, hole.y, hole.x, hole_bottom),
        part(hole_right, hole.y, right, hole_bottom),
    ]
    .into_iter()
    .filter(|part| part.width > 0 && part.height > 0)
    .collect()
}

/// Nine places over all of a part, to ask what shows there.
pub fn places(part: Bounds) -> impl Iterator<Item = (i32, i32)> {
    let at = |from: i32, length: i32, tenths: i32| from + length * tenths / 10;
    [1, 5, 9].into_iter().flat_map(move |down| {
        [1, 5, 9].map(|along| (at(part.x, part.width, along), at(part.y, part.height, down)))
    })
}

/// The picture of an area as PNG, with its width and height. Refused when it does not have the shape of the
/// area: then it shows something else.
pub fn pack(raw: &RawFrame, area: Bounds) -> Answer<(u32, u32, Vec<u8>)> {
    let (across, down) = (area.width.unsigned_abs(), area.height.unsigned_abs());
    let scale = raw.width / across.max(1);
    if scale == 0 || raw.width != across * scale || raw.height != down * scale {
        let message = "The picture is not of that area";
        return Err(Refusal::new(Code::Failed, message));
    }
    let picture = convert_to_rgb8(&raw.bytes, raw.width, raw.height, raw.format)
        .ok()
        .and_then(|bytes| RgbImage::from_raw(raw.width, raw.height, bytes))
        .ok_or_else(|| Refusal::new(Code::Failed, "The picture could not be read"))?;
    let longest = raw.width.max(raw.height);
    let picture = if longest > MAX_SIDE {
        let fitted = |side: u32| (side * MAX_SIDE / longest).max(1);
        let (width, height) = (fitted(raw.width), fitted(raw.height));
        resize(&picture, width, height, FilterType::Triangle)
    } else {
        picture
    };
    let (width, height) = picture.dimensions();
    let mut png = Vec::new();
    PngEncoder::new(&mut png)
        .write_image(picture.as_raw(), width, height, ExtendedColorType::Rgb8)
        .map_err(|e| failed("Packing the picture", &e))?;
    Ok((width, height, png))
}

#[cfg(test)]
mod tests {
    use axp_cu::PixelFormat;

    use super::*;

    fn bounds(x: i32, y: i32, width: i32, height: i32) -> Bounds {
        Bounds {
            x,
            y,
            width,
            height,
        }
    }

    #[test]
    fn what_is_left_beside_a_window_has_no_gap_and_no_overlap() {
        let area = bounds(-2, 3, 9, 8);
        for over in [
            bounds(0, 5, 3, 2),
            bounds(-5, 0, 6, 6),
            bounds(4, 8, 20, 20),
            bounds(-2, 3, 9, 8),
            bounds(50, 50, 4, 4),
        ] {
            let left = without(area, over);
            for y in 0..14 {
                for x in -5..10 {
                    let wanted = area.contains(x, y) && !over.contains(x, y);
                    let times = left.iter().filter(|part| part.contains(x, y)).count();
                    assert_eq!(times, usize::from(wanted), "{over:?} at {x},{y}");
                }
            }
        }
    }

    /// Each pixel says where it is.
    fn picture(width: u32, height: u32) -> RawFrame {
        let row = |y: u32| (0..width).flat_map(move |x| [x as u8, y as u8, 7, 255]);
        RawFrame {
            width,
            height,
            format: PixelFormat::Bgra8,
            bytes: (0..height).flat_map(row).collect(),
            display: None,
        }
    }

    #[test]
    fn a_picture_keeps_every_pixel_on_sharp_and_on_normal_screens() {
        let area = bounds(3, 4, 30, 20);
        for scale in [1, 2] {
            let (width, height, png) = pack(&picture(30 * scale, 20 * scale), area).unwrap();
            assert_eq!((width, height), (30 * scale, 20 * scale));
            let read = image::load_from_memory(&png).unwrap().to_rgb8();
            assert_eq!(read.get_pixel(0, 0).0, [7, 0, 0]);
            let last = [7, height as u8 - 1, width as u8 - 1];
            assert_eq!(read.get_pixel(width - 1, height - 1).0, last);
        }
    }

    #[test]
    fn a_large_picture_is_made_smaller_and_keeps_its_shape() {
        let (width, height, _) = pack(&picture(3000, 500), bounds(0, 0, 1500, 250)).unwrap();
        assert_eq!((width, height), (1600, 266));
        let (width, height, _) = pack(&picture(2, 3200), bounds(0, 0, 1, 1600)).unwrap();
        assert_eq!((width, height), (1, 1600));
    }

    #[test]
    fn a_picture_of_another_shape_is_refused() {
        let area = bounds(0, 0, 30, 20);
        for (width, height) in [(30, 21), (60, 20), (45, 30), (15, 10)] {
            let refusal = pack(&picture(width, height), area).unwrap_err();
            assert_eq!(refusal.code, Code::Failed, "{width}x{height}");
        }
    }
}
