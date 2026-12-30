import Foundation

/// A place in the middle of the bot's speech where the person heard nothing, as there was nothing to play.
struct Gap: Equatable {
  /// How long nothing was heard, and for how much of it no sound had come.
  var silence: TimeInterval
  var late: TimeInterval
}

/// Which of the bot's sound the speaker gets, and when. Sound comes unevenly over a network, so a little of it
/// waits before the first is played, and a little more after each time that was not enough. It holds no clock
/// and no device: both are the caller's.
struct PlayQueue {
  struct Piece {
    let id: Int
    let pcm: Data
  }

  /// PCM16, little-endian, one channel.
  static let samplesPerSecond = 24_000
  private static let bytesPerSecond = samplesPerSecond * 2

  /// Small enough to know closely how much is left to play.
  private static let pieceBytes = bytesPerSecond / 10
  private static let firstReserve = 0.15
  private static let reserveStep = 0.1
  private static let mostReserve = 0.45

  /// After this long without sound, the next is a new sentence and nothing was missing.
  private static let sameSpeech = 2.0

  private var waiting: [Data] = []
  private var waitingSince: TimeInterval = 0

  /// The speaker's own silence before the first that waits.
  private var pause: TimeInterval = 0
  private var handed: [Piece] = []
  private var nextId = 0
  private var ranDryAt: TimeInterval?

  /// How much waits before the first is played.
  private(set) var reserve = firstReserve

  /// Sound is with the speaker, and what comes now follows it.
  private(set) var isPlaying = false

  /// How much sound the speaker still has.
  var ahead: TimeInterval { Self.seconds(handed.reduce(0) { $0 + $1.pcm.count }) }

  private static func seconds(_ bytes: Int) -> TimeInterval { Double(bytes) / Double(bytesPerSecond) }

  private static func silence(_ length: TimeInterval) -> Data { Data(count: Int(length * Double(samplesPerSecond)) * 2) }

  mutating func add(_ pcm: Data, after pause: TimeInterval, now: TimeInterval) {
    // Half a sample cannot be played.
    let whole = pcm.prefix(pcm.count & ~1)
    guard !whole.isEmpty else { return }
    if !isPlaying && waiting.isEmpty {
      waitingSince = now
      self.pause = pause
    } else if pause > 0 {
      cut(Self.silence(pause))
    }
    cut(whole)
  }

  private mutating func cut(_ pcm: Data) {
    var rest = pcm[...]
    while !rest.isEmpty {
      waiting.append(Data(rest.prefix(Self.pieceBytes)))
      rest = rest.dropFirst(Self.pieceBytes)
    }
  }

  /// What the speaker gets now, and the gap that ends with it.
  mutating func take(now: TimeInterval) -> (pieces: [Piece], gap: Gap?) {
    guard !waiting.isEmpty else { return ([], nil) }
    var gap: Gap?
    if !isPlaying {
      let enough = Self.seconds(waiting.reduce(0) { $0 + $1.count }) >= reserve
      guard enough || now - waitingSince >= reserve else { return ([], nil) }
      if let dry = ranDryAt, now - dry < Self.sameSpeech {
        let silent = now - dry
        if pause > silent { waiting.insert(Self.silence(pause - silent), at: 0) }
        if waitingSince - dry > pause {
          gap = Gap(silence: silent, late: waitingSince - dry)
          reserve = min(reserve + Self.reserveStep, Self.mostReserve)
        }
      }
      isPlaying = true
      ranDryAt = nil
    }
    let pieces = waiting.map { pcm in
      nextId += 1
      return Piece(id: nextId, pcm: pcm)
    }
    waiting = []
    handed += pieces
    return (pieces, gap)
  }

  /// The speaker played the piece [id]. True when that was the last one.
  mutating func played(_ id: Int, now: TimeInterval) -> Bool {
    guard let at = handed.firstIndex(where: { $0.id == id }) else { return false }
    handed.removeSubrange(...at)
    guard handed.isEmpty, waiting.isEmpty else { return false }
    isPlaying = false
    ranDryAt = now
    return true
  }

  /// Nothing of what is there is played any more.
  mutating func drop() {
    waiting = []
    handed = []
    isPlaying = false
    ranDryAt = nil
  }

  /// The speaker went away with what it had. It gets that again, and at once, when it is back.
  mutating func takeBack() {
    waiting = handed.map(\.pcm) + waiting
    handed = []
    isPlaying = false
    ranDryAt = nil
    waitingSince = -.infinity
    pause = 0
  }
}
