//! Cuts the clear margin off the picture of a window.

use axp_cu::{DisplayGeometry, RawFrame};

use crate::desktop::Bounds;

/// The part of `raw`, a picture of all of `whole`, that shows `part`. None when it is not such a picture.
pub fn cut(raw: RawFrame, whole: Bounds, part: Bounds) -> Option<RawFrame> {
    if part == whole {
        return Some(raw);
    }
    let display = raw.display?;
    // The library cuts off half points where we round them.
    if display.origin_x.abs_diff(whole.x) > 1 || display.origin_y.abs_diff(whole.y) > 1 {
        return None;
    }
    let scale = f64::from(display.effective_scale());
    let pixels = |points: i32| {
        u32::try_from(points)
            .ok()
            .map(|points| (f64::from(points) * scale).round() as u32)
    };
    let (left, top) = (pixels(part.x - whole.x)?, pixels(part.y - whole.y)?);
    let (width, height) = (pixels(part.width)?, pixels(part.height)?);
    let fits = left + width <= raw.width && top + height <= raw.height;
    if !fits || width == 0 || height == 0 {
        return None;
    }
    let size = raw.format.bytes_per_pixel();
    let row = raw.width as usize * size;
    let (from, length) = (left as usize * size, width as usize * size);
    let mut bytes = Vec::with_capacity(length * height as usize);
    for line in raw
        .bytes
        .chunks_exact(row)
        .skip(top as usize)
        .take(height as usize)
    {
        bytes.extend_from_slice(&line[from..from + length]);
    }
    Some(RawFrame {
        width,
        height,
        format: raw.format,
        bytes,
        display: Some(DisplayGeometry {
            origin_x: part.x,
            origin_y: part.y,
            width_pt: part.width.unsigned_abs(),
            height_pt: part.height.unsigned_abs(),
            physical_origin_x: display.physical_origin_x + left as i32,
            physical_origin_y: display.physical_origin_y + top as i32,
            physical_width: width,
            physical_height: height,
            ..display
        }),
    })
}

#[cfg(test)]
mod tests {
    use axp_cu::PixelFormat;

    use super::*;

    const WHOLE: Bounds = Bounds {
        x: 10,
        y: 20,
        width: 6,
        height: 5,
    };
    const PART: Bounds = Bounds {
        x: 12,
        y: 21,
        width: 2,
        height: 3,
    };

    /// Each pixel says in which column and row it is.
    fn picture(scale: u32) -> RawFrame {
        let (width, height) = (6 * scale, 5 * scale);
        let bytes = (0..height).flat_map(|y| (0..width).flat_map(move |x| [x as u8, y as u8, 0]));
        RawFrame {
            width,
            height,
            format: PixelFormat::Rgb8,
            bytes: bytes.collect(),
            display: Some(DisplayGeometry {
                origin_x: 10,
                origin_y: 20,
                scale_factor: scale as f32,
                physical_origin_x: 10 * scale as i32,
                physical_origin_y: 20 * scale as i32,
                ..DisplayGeometry::from_dimensions(width, height)
            }),
        }
    }

    #[test]
    fn only_the_part_is_left_and_knows_where_it_is() {
        for scale in [1, 2] {
            let part = cut(picture(scale), WHOLE, PART).unwrap();
            assert_eq!((part.width, part.height), (2 * scale, 3 * scale));
            assert_eq!(part.bytes.len(), (2 * 3 * 3 * scale * scale) as usize);
            assert_eq!(part.bytes[..2], [2 * scale as u8, scale as u8]);
            let display = part.display.unwrap();
            assert_eq!((display.origin_x, display.origin_y), (12, 21));
            assert_eq!((display.width_pt, display.height_pt), (2, 3));
            assert_eq!(display.physical_origin_x, 12 * scale as i32);
        }
    }

    #[test]
    fn a_picture_of_something_else_is_not_cut() {
        let moved = Bounds { x: 12, ..WHOLE };
        assert_eq!(cut(picture(1), moved, PART), None);
        let outside = Bounds { width: 9, ..PART };
        assert_eq!(cut(picture(1), WHOLE, outside), None);
        let before = Bounds { x: 9, ..PART };
        assert_eq!(cut(picture(1), WHOLE, before), None);
        assert_eq!(cut(picture(1), WHOLE, WHOLE), Some(picture(1)));
    }
}
