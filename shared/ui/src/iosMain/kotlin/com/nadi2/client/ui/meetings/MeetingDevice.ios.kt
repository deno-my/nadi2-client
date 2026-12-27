@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.meetings

import com.nadi2.client.data.meetings.MeetingMicrophone
import com.nadi2.client.data.meetings.MeetingSound
import com.nadi2.client.data.meetings.MicrophoneEnd
import com.nadi2.client.ui.offline.IosOfflineDisk
import com.nadi2.client.ui.offline.supportFolder
import com.nadi2.client.ui.phone.IosPhone
import com.nadi2.client.ui.speech.systemRecorder
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.value
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetoothHFP
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryOptionMixWithOthers
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionMediaServicesWereLostNotification
import platform.AVFAudio.AVAudioSessionMediaServicesWereResetNotification
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive
import platform.AudioToolbox.AudioQueueAllocateBuffer
import platform.AudioToolbox.AudioQueueBufferRef
import platform.AudioToolbox.AudioQueueBufferRefVar
import platform.AudioToolbox.AudioQueueDispose
import platform.AudioToolbox.AudioQueueEnqueueBuffer
import platform.AudioToolbox.AudioQueueNewInput
import platform.AudioToolbox.AudioQueueRef
import platform.AudioToolbox.AudioQueueRefVar
import platform.AudioToolbox.AudioQueueStart
import platform.AudioToolbox.AudioQueueStop
import platform.CoreAudioTypes.AudioStreamBasicDescription
import platform.CoreAudioTypes.AudioStreamPacketDescription
import platform.CoreAudioTypes.AudioTimeStamp
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskInvalid

/**
 * The microphone keeps an iPhone's app running while the phone is locked, so what is recorded can be
 * written then too, once the phone was unlocked after it started. It is left out of backups.
 */
actual fun meetingDevice(): MeetingDevice? {
    val folder = supportFolder("nadi2-meetings") ?: return null
    return MeetingDevice(PhoneMeetingMicrophone, IosOfflineDisk(folder, whenLocked = true), finish = ::finishInBackground, card = IosPhone.meetingCard)
}

/** iOS gives a little time, and takes it back when it wants: what is not done then goes on when the person asks. */
private fun finishInBackground(): () -> Unit {
    val app = UIApplication.sharedApplication
    var task = UIBackgroundTaskInvalid
    val end = {
        if (task != UIBackgroundTaskInvalid) app.endBackgroundTask(task)
        task = UIBackgroundTaskInvalid
    }
    task = app.beginBackgroundTaskWithName("meeting", end)
    return end
}

private object PhoneMeetingMicrophone : MeetingMicrophone {
    /** A second of sound, in buffers of one packet, for when the phone is busy. */
    private const val BUFFERS = 16

    private class Listener(val packed: PackedSound)

    override suspend fun allowed(): Boolean = systemRecorder().allowed()

    override suspend fun listen(stop: Deferred<Unit>, onSound: (MeetingSound) -> Unit): MicrophoneEnd = withContext(Dispatchers.Main) {
        val taken = CompletableDeferred<Unit>()
        val center = NSNotificationCenter.defaultCenter
        // A phone call or Siri. It is not picked up again by itself: people would not know that a part is missing.
        val interruption = center.addObserverForName(AVAudioSessionInterruptionNotification, null, null) { news ->
            if ((news?.userInfo?.get(AVAudioSessionInterruptionTypeKey) as? NSNumber)?.unsignedLongValue == AVAudioSessionInterruptionTypeBegan) taken.complete(Unit)
        }
        val lost = listOf(AVAudioSessionMediaServicesWereLostNotification, AVAudioSessionMediaServicesWereResetNotification).map { name ->
            center.addObserverForName(name, null, null) { _ -> taken.complete(Unit) }
        }
        val session = AVAudioSession.sharedInstance()
        val encoder = AacEncoder.create()
        val listener = encoder?.let { StableRef.create(Listener(PackedSound(it::encode, onSound))) }
        var queue: AudioQueueRef? = null
        try {
            if (listener == null) return@withContext MicrophoneEnd.FAILED
            // Sound of other apps goes on, and a video in this one plays from the speaker.
            session.setCategory(AVAudioSessionCategoryPlayAndRecord, AVAudioSessionCategoryOptionMixWithOthers or AVAudioSessionCategoryOptionAllowBluetoothHFP or AVAudioSessionCategoryOptionDefaultToSpeaker, null)
            session.setAllowHapticsAndSystemSoundsDuringRecording(true, null)
            if (!session.setActive(true, null)) return@withContext MicrophoneEnd.FAILED
            queue = open(listener) ?: return@withContext MicrophoneEnd.FAILED
            val end = select {
                stop.onAwait { MicrophoneEnd.STOPPED }
                taken.onAwait { MicrophoneEnd.INTERRUPTED }
            }
            // Once this returns nothing is heard any more, so the rest can be packed here.
            AudioQueueStop(queue, true)
            listener.get().packed.finish()
            end
        } finally {
            queue?.let { AudioQueueDispose(it, true) }
            listener?.dispose()
            encoder?.close()
            center.removeObserver(interruption)
            lost.forEach(center::removeObserver)
            session.setActive(false, AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, null)
        }
    }

    private fun open(listener: StableRef<Listener>): AudioQueueRef? = memScoped {
        val format = alloc<AudioStreamBasicDescription>().apply { samples() }
        val made = alloc<AudioQueueRefVar>()
        // Called on a thread of the queue's own.
        if (AudioQueueNewInput(format.ptr, heard, listener.asCPointer(), null, null, 0u, made.ptr) != 0) return null
        val queue = made.value ?: return null
        repeat(BUFFERS) {
            val buffer = alloc<AudioQueueBufferRefVar>()
            if (AudioQueueAllocateBuffer(queue, PackedSound.BYTES.convert(), buffer.ptr) == 0) AudioQueueEnqueueBuffer(queue, buffer.value, 0u, null)
        }
        if (AudioQueueStart(queue, null) == 0) return queue
        AudioQueueDispose(queue, true)
        null
    }

    private val heard = staticCFunction { user: COpaquePointer?, queue: AudioQueueRef?, buffer: AudioQueueBufferRef?, _: CPointer<AudioTimeStamp>?, _: UInt, _: CPointer<AudioStreamPacketDescription>? ->
        val sound = buffer!!.pointed
        val size = sound.mAudioDataByteSize.toInt()
        if (size > 0) user!!.asStableRef<Listener>().get().packed.add(sound.mAudioData!!.readBytes(size))
        AudioQueueEnqueueBuffer(queue, buffer, 0u, null)
        Unit
    }
}
