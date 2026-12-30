import Foundation

enum SoundProblem: String, Error {
  /// There is no microphone, or none that gives any sound.
  case noMicrophone = "no_microphone"
  case failed
}

/// A microphone and a speaker that are used together. All of it is called on one queue, and what it calls may
/// come on any thread.
protocol SoundDevice: AnyObject {
  /// [heard] gets what the microphone hears, as PCM16 at 24 kHz. [changed] says that the device stopped or is
  /// another one now, and has to be started again.
  func start(heard: @escaping (Data) -> Void, changed: @escaping () -> Void) throws

  /// Closes both. Also after a start that failed.
  func stop()

  /// Plays [pcm] after what it has. [played] comes once it was heard.
  func play(_ pcm: Data, played: @escaping () -> Void)

  /// Stops what it plays at once and forgets the rest.
  func silence()
  func speed(_ speed: Float)
  func mute(_ muted: Bool)
  func ring(_ on: Bool)
}

/// The sound of one call: what the person says goes out, and what the bot says is played. It keeps going when the
/// headphones are plugged in or a device stops working, and gives up only when nothing works for a while.
/// Nothing that is heard or played is kept or logged.
final class CallSound {
  enum News {
    /// The microphone is open and sound can be played.
    case open
    case heard(Data)
    /// The bot can be heard from now on, or no longer.
    case playing(Bool)
    /// All that was given to it was heard to the end. Stopping the bot, or a device that changes, is not that.
    case finished
    /// A clip cannot be read, and is left out.
    case unplayable
    case gap(Gap)
    /// It gave up, and the microphone is closed.
    case ended(SoundProblem)
  }

  /// Faster than spoken only while there is this much to play, or the sound would run out in the middle of a word.
  private static let enoughForSpeed = 0.3

  /// How long a device may take to settle after a change, as several come at once.
  private static let settle = 0.3
  private static let tryAgain = 0.5
  private static let mostTries = 5

  /// An open microphone that gives nothing for this long does not work.
  private static let deaf = 2.0

  private let device: SoundDevice
  private let news: (News) -> Void
  private let queue = DispatchQueue(label: "call-sound", qos: .userInteractive)
  private var watch: DispatchSourceTimer?

  private var isWanted = false
  private var isOpen = false
  private var saidOpen = false

  /// Each start of the device has a number, so that nothing of an earlier one counts.
  private var start = 0
  private var changes = 0
  private var tries = 0
  private var heardAt: TimeInterval = 0

  private var plays = PlayQueue()
  private var wantedSpeed: Float = 1
  private var speed: Float = 1
  private var isMuted = false
  private var isRinging = false

  /// [news] comes on a queue of its own, in order.
  init(device: SoundDevice, news: @escaping (News) -> Void) {
    self.device = device
    self.news = news
  }

  private var now: TimeInterval { ProcessInfo.processInfo.systemUptime }

  /// Opens the microphone and the speaker, for the first time or after [hold].
  func open() {
    queue.async { [self] in
      guard !isWanted else { return }
      isWanted = true
      tries = 0
      begin()
      let timer = DispatchSource.makeTimerSource(queue: queue)
      timer.schedule(deadline: .now() + 0.5, repeating: 0.5)
      timer.setEventHandler { [weak self] in self?.look() }
      timer.resume()
      watch = timer
    }
  }

  /// Closes both, and keeps what is still to be played for the next [open]. Both are closed when this returns.
  func hold() { queue.sync { pause() } }

  /// Closes both for good. Both are closed when this returns.
  func close() {
    queue.sync {
      pause()
      plays.drop()
    }
  }

  /// Plays [pcm] after [pause] seconds of the speaker's own silence.
  func play(_ pcm: Data, after pause: TimeInterval) {
    queue.async { [self] in add(pcm, after: pause) }
  }

  /// Plays a whole [clip] as the server made it, after what waits.
  func play(clip: Data) {
    queue.async { [self] in
      if let pcm = SpeechClip.pcm(clip) { add(pcm, after: 0) } else { news(.unplayable) }
    }
  }

  private func add(_ pcm: Data, after pause: TimeInterval) {
    plays.add(pcm, after: pause, now: now)
    hand()
    if !plays.isPlaying { queue.asyncAfter(deadline: .now() + plays.reserve) { [weak self] in self?.hand() } }
  }

  /// Stops the bot at once.
  func flush() {
    queue.async { [self] in
      let wasPlaying = plays.isPlaying
      plays.drop()
      if isOpen { device.silence() }
      if wasPlaying { news(.playing(false)) }
    }
  }

  func speed(_ speed: Float) {
    queue.async { [self] in
      wantedSpeed = speed
      setSpeed()
    }
  }

  func mute(_ muted: Bool) {
    queue.async { [self] in
      isMuted = muted
      heardAt = now
      if isOpen { device.mute(muted) }
    }
  }

  /// The tone while the other side is being called.
  func ring(_ on: Bool) {
    queue.async { [self] in
      guard isRinging != on else { return }
      isRinging = on
      if isOpen { device.ring(on) }
    }
  }

  private func begin() {
    start += 1
    let mine = start
    do {
      try device.start(
        heard: { [weak self] pcm in self?.queue.async { self?.heard(pcm, mine) } },
        changed: { [weak self] in self?.queue.async { self?.changed(mine) } })
    } catch {
      device.stop()
      failed(error as? SoundProblem ?? .failed)
      return
    }
    isOpen = true
    heardAt = now
    speed = 1
    device.mute(isMuted)
    if isRinging { device.ring(true) }
    if !saidOpen {
      saidOpen = true
      news(.open)
    }
    hand()
  }

  private func failed(_ problem: SoundProblem) {
    tries += 1
    guard tries < Self.mostTries else {
      pause()
      plays.drop()
      news(.ended(problem))
      return
    }
    let mine = start
    queue.asyncAfter(deadline: .now() + Self.tryAgain) { [weak self] in
      guard let self, isWanted, !isOpen, start == mine else { return }
      begin()
    }
  }

  private func pause() {
    watch?.cancel()
    watch = nil
    isWanted = false
    saidOpen = false
    leaveDevice()
  }

  private func leaveDevice() {
    start += 1
    guard isOpen else { return }
    isOpen = false
    device.stop()
    let wasPlaying = plays.isPlaying
    plays.takeBack()
    if wasPlaying { news(.playing(false)) }
  }

  private func heard(_ pcm: Data, _ from: Int) {
    guard from == start, isOpen else { return }
    heardAt = now
    tries = 0
    if !isMuted { news(.heard(pcm)) }
  }

  private func changed(_ from: Int) {
    guard from == start, isOpen else { return }
    changes += 1
    let mine = changes
    queue.asyncAfter(deadline: .now() + Self.settle) { [weak self] in
      guard let self, mine == changes, from == start, isOpen else { return }
      leaveDevice()
      begin()
    }
  }

  private func look() {
    guard isOpen, !isMuted, now - heardAt > Self.deaf else { return }
    leaveDevice()
    failed(.noMicrophone)
  }

  /// Gives the device what it may play now.
  private func hand() {
    guard isOpen else { return }
    let wasPlaying = plays.isPlaying
    let (pieces, gap) = plays.take(now: now)
    if let gap { news(.gap(gap)) }
    if !wasPlaying && plays.isPlaying { news(.playing(true)) }
    setSpeed()
    let mine = start
    for piece in pieces {
      device.play(piece.pcm) { [weak self] in self?.queue.async { self?.played(piece.id, mine) } }
    }
  }

  private func played(_ id: Int, _ from: Int) {
    guard from == start, isOpen else { return }
    if plays.played(id, now: now) {
      news(.playing(false))
      news(.finished)
    }
    setSpeed()
  }

  private func setSpeed() {
    let next = wantedSpeed > 1 && plays.ahead < Self.enoughForSpeed ? 1 : wantedSpeed
    guard isOpen, next != speed else { return }
    speed = next
    device.speed(next)
  }
}
