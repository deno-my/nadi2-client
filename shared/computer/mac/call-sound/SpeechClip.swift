import AudioToolbox
import Foundation

/// A part of the bot's speech as the server made it, such as an MP3. It is read in memory and never becomes a file.
enum SpeechClip {
  /// What it may be, as the system cannot tell each of them from the first bytes. Zero lets it try.
  private static let kinds: [AudioFileTypeID] = [0, kAudioFileMP3Type, kAudioFileM4AType, kAudioFileAAC_ADTSType, kAudioFileWAVEType, kAudioFileFLACType]

  private final class Bytes {
    let data: Data
    init(_ data: Data) { self.data = data }
  }

  /// The sound of [clip] as PCM16 with one channel at 24 kHz; nil when the system cannot read it, or nothing is in it.
  static func pcm(_ clip: Data) -> Data? {
    let bytes = Bytes(clip)
    return withExtendedLifetime(bytes) {
      for kind in kinds {
        if let sound = read(bytes, as: kind), !sound.isEmpty { return sound }
      }
      return nil
    }
  }

  private static func read(_ bytes: Bytes, as kind: AudioFileTypeID) -> Data? {
    var opened: AudioFileID?
    let read: AudioFile_ReadProc = { from, position, wanted, buffer, got in
      let data = Unmanaged<Bytes>.fromOpaque(from).takeUnretainedValue().data
      let start = min(max(Int(position), 0), data.count)
      let count = min(Int(wanted), data.count - start)
      if count > 0 { data.copyBytes(to: buffer.assumingMemoryBound(to: UInt8.self), from: data.startIndex + start..<data.startIndex + start + count) }
      got.pointee = UInt32(count)
      return noErr
    }
    let size: AudioFile_GetSizeProc = { from in Int64(Unmanaged<Bytes>.fromOpaque(from).takeUnretainedValue().data.count) }
    guard AudioFileOpenWithCallbacks(Unmanaged.passUnretained(bytes).toOpaque(), read, nil, size, nil, kind, &opened) == noErr, let file = opened else { return nil }
    defer { AudioFileClose(file) }
    var wrapped: ExtAudioFileRef?
    guard ExtAudioFileWrapAudioFileID(file, false, &wrapped) == noErr, let sound = wrapped else { return nil }
    defer { ExtAudioFileDispose(sound) }
    var format = AudioStreamBasicDescription(
      mSampleRate: Double(PlayQueue.samplesPerSecond), mFormatID: kAudioFormatLinearPCM, mFormatFlags: kAudioFormatFlagIsSignedInteger | kAudioFormatFlagIsPacked,
      mBytesPerPacket: 2, mFramesPerPacket: 1, mBytesPerFrame: 2, mChannelsPerFrame: 1, mBitsPerChannel: 16, mReserved: 0)
    guard ExtAudioFileSetProperty(sound, kExtAudioFileProperty_ClientDataFormat, UInt32(MemoryLayout.size(ofValue: format)), &format) == noErr else { return nil }
    var pcm = Data()
    var part = [Int16](repeating: 0, count: PlayQueue.samplesPerSecond)
    while true {
      var count = UInt32(part.count)
      let problem = part.withUnsafeMutableBytes { room in
        var list = AudioBufferList(mNumberBuffers: 1, mBuffers: AudioBuffer(mNumberChannels: 1, mDataByteSize: UInt32(room.count), mData: room.baseAddress))
        return ExtAudioFileRead(sound, &count, &list)
      }
      // A clip that breaks off is played as far as it goes.
      guard problem == noErr, count > 0 else { return pcm }
      part.withUnsafeBytes { pcm.append(contentsOf: $0.prefix(Int(count) * 2)) }
    }
  }
}
