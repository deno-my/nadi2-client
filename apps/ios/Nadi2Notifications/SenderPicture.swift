import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers

/// The sender's picture made to fit the circle iOS cuts it to.
enum SenderPicture {
    /// How much of the circle's radius the bot may fill, so that its outline stays clear of the edge.
    private static let filled = 0.88
    private static let side = 240

    /// [data] when it is a photo, which fills its picture. Nil for a drawn bot, which has nothing around it, and for what cannot be read.
    static func photo(_ data: Data) -> Data? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil), let image = CGImageSourceCreateImageAtIndex(source, 0, nil) else { return nil }
        return outline(of: image) == nil ? data : nil
    }

    /// A drawn bot smaller and in the middle, so that none of its corners is cut off.
    /// A photo fills its picture and is meant to be cut, so it comes back as it is, as does what cannot be read.
    static func fitted(_ data: Data) -> Data {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let image = CGImageSourceCreateImageAtIndex(source, 0, nil),
              let bot = outline(of: image)
        else { return data }
        let half = Double(max(image.width, image.height)) / 2
        let offCentre = hypot(bot.x - Double(image.width) / 2, bot.y - Double(image.height) / 2)
        if bot.reach + offCentre <= half * filled { return data }

        let scale = Double(side) / 2 * filled / bot.reach
        guard let canvas = CGContext(
            data: nil, width: side, height: side, bitsPerComponent: 8, bytesPerRow: 0,
            space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ) else { return data }
        canvas.interpolationQuality = .high
        // Rows are counted from the top, and the canvas from the bottom.
        canvas.draw(image, in: CGRect(
            x: Double(side) / 2 - bot.x * scale, y: Double(side) / 2 - (Double(image.height) - bot.y) * scale,
            width: Double(image.width) * scale, height: Double(image.height) * scale
        ))
        let written = NSMutableData()
        guard let fitted = canvas.makeImage(),
              let file = CGImageDestinationCreateWithData(written, UTType.png.identifier as CFString, 1, nil)
        else { return data }
        CGImageDestinationAddImage(file, fitted, nil)
        return CGImageDestinationFinalize(file) ? written as Data : data
    }

    /// The middle of what is drawn, and how far it reaches from there. Nil for a picture with nothing see-through around it.
    private static func outline(of image: CGImage) -> (x: Double, y: Double, reach: Double)? {
        let width = image.width, height = image.height
        guard width > 0, height > 0, width <= 512, height <= 512 else { return nil }
        var alpha = [UInt8](repeating: 0, count: width * height)
        let drawn = alpha.withUnsafeMutableBytes { bytes -> Bool in
            guard let canvas = CGContext(
                data: bytes.baseAddress, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width,
                space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.alphaOnly.rawValue
            ) else { return false }
            canvas.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
            return true
        }
        guard drawn else { return nil }
        var points: [(x: Double, y: Double)] = []
        for y in 0 ..< height {
            for x in 0 ..< width where alpha[y * width + x] > 16 { points.append((Double(x) + 0.5, Double(y) + 0.5)) }
        }
        guard !points.isEmpty, points.count < width * height else { return nil }
        let across = points.map(\.x), down = points.map(\.y)
        let middle = (x: (across.min()! + across.max()!) / 2, y: (down.min()! + down.max()!) / 2)
        return (middle.x, middle.y, points.map { hypot($0.x - middle.x, $0.y - middle.y) }.max()! + 0.5)
    }
}
