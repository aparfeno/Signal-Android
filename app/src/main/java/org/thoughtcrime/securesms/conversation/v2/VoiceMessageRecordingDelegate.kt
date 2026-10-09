/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversation.v2

import android.content.pm.ActivityInfo
import android.view.WindowManager
import android.widget.Toast
import androidx.fragment.app.Fragment
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.core.SingleObserver
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.disposables.Disposable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.signal.core.util.ServiceUtil
import org.signal.core.util.concurrent.LifecycleDisposable
import org.signal.core.util.concurrent.addTo
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.audio.AudioRecorder
import org.thoughtcrime.securesms.audio.BluetoothRecordingUtil
import org.thoughtcrime.securesms.components.voice.VoiceNoteDraft
import org.thoughtcrime.securesms.conversation.VoiceRecorderWakeLock
import org.thoughtcrime.securesms.keyvalue.SignalStore
import java.util.concurrent.TimeUnit

/**
 * Delegate class for VoiceMessage recording.
 */
class VoiceMessageRecordingDelegate(
  private val fragment: Fragment,
  private val audioRecorder: AudioRecorder,
  private val sessionCallback: SessionCallback
) {

  companion object {
    private val TAG = Log.tag(VoiceMessageRecordingDelegate::class.java)
    private const val PERIODIC_DRAFT_SAVE_INTERVAL_MS = 1000L
  }

  private val disposables = LifecycleDisposable().apply {
    bindTo(fragment.viewLifecycleOwner)
  }

  private val voiceRecorderWakeLock = VoiceRecorderWakeLock(fragment.requireActivity())

  private var session: Session? = null

  /** Routing through a Bluetooth headset, established for the duration of a recording when the setting is on. */
  private var bluetoothRecordingUtil: BluetoothRecordingUtil? = null

  /** True while a Bluetooth connection attempt is in flight, so a late callback cannot start an abandoned recording. */
  private var bluetoothRecordingPending: Boolean = false

  init {
    disposables.add(Disposable.fromAction { teardownBluetoothRecording() })
  }

  fun hasActiveSession(): Boolean = session != null

  fun onRecorderStarted() {
    beginRecording()
  }

  fun onRecorderLocked() {
    voiceRecorderWakeLock.acquire()
    fragment.requireActivity().requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
  }

  fun onRecorderFinished() {
    voiceRecorderWakeLock.release()
    vibrateAndResetOrientation(20)
    session?.completeRecording()
    teardownBluetoothRecording()
  }

  fun onRecorderCanceled(byUser: Boolean) {
    voiceRecorderWakeLock.release()
    vibrateAndResetOrientation(50)

    if (byUser) {
      session?.discardRecording()
    } else {
      session?.saveDraft()
    }

    teardownBluetoothRecording()
  }

  fun onRecordSaveDraft() {
    voiceRecorderWakeLock.release()
    vibrateAndResetOrientation(50)
    session?.saveDraft()
    teardownBluetoothRecording()
  }

  @Suppress("DEPRECATION")
  private fun vibrateAndResetOrientation(milliseconds: Long) {
    val activity = fragment.activity
    if (activity != null) {
      val vibrator = ServiceUtil.getVibrator(activity)
      vibrator.vibrate(milliseconds)

      activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
  }

  @Suppress("DEPRECATION")
  private fun beginRecording() {
    val vibrator = ServiceUtil.getVibrator(fragment.requireContext())
    vibrator.vibrate(20)

    fragment.requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    fragment.requireActivity().requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED

    sessionCallback.onSessionWillBegin()

    if (SignalStore.settings.isBluetoothMicForRecordingEnabled) {
      beginRecordingWithBluetooth()
    } else {
      startSession()
    }
  }

  /**
   * Connects to a Bluetooth headset first, then starts the actual recording once the route is resolved (successfully
   * or not). The [BluetoothRecordingUtil] callback runs on the main thread.
   */
  private fun beginRecordingWithBluetooth() {
    Log.d(TAG, "Attempting to record voice note with a Bluetooth microphone.")
    bluetoothRecordingPending = true

    bluetoothRecordingUtil = BluetoothRecordingUtil.create(
      context = fragment.requireContext(),
      listener = { connected ->
        Log.d(TAG, "Bluetooth microphone routing finished. connected: $connected")
        if (bluetoothRecordingPending) {
          bluetoothRecordingPending = false
          startSession()
        }
      },
      bluetoothPermissionDeniedHandler = {
        Toast.makeText(fragment.requireContext(), R.string.VoiceMessageRecordingDelegate__bluetooth_permission_denied, Toast.LENGTH_LONG).show()
      }
    ).also {
      it.connectBluetoothScoConnection()
    }
  }

  private fun startSession() {
    session = Session(audioRecorder.startRecording(), sessionCallback).apply {
      addTo(disposables)
    }
  }

  private fun teardownBluetoothRecording() {
    bluetoothRecordingPending = false
    bluetoothRecordingUtil?.let {
      it.disconnectBluetoothScoConnection()
      it.destroy()
    }
    bluetoothRecordingUtil = null
  }

  interface SessionCallback {
    fun onSessionWillBegin()
    fun sendVoiceNote(draft: VoiceNoteDraft)
    fun cancelEphemeralVoiceNoteDraft(draft: VoiceNoteDraft)
    fun saveEphemeralVoiceNoteDraft(draft: VoiceNoteDraft)
  }

  private inner class Session(
    observable: Single<VoiceNoteDraft>,
    private val sessionCallback: SessionCallback
  ) : SingleObserver<VoiceNoteDraft>, Disposable {

    private var saveDraft = true
    private var shouldSend = false
    private val compositeDisposable = CompositeDisposable()

    init {
      observable
        .observeOn(AndroidSchedulers.mainThread())
        .subscribe(this)

      Flowable.interval(PERIODIC_DRAFT_SAVE_INTERVAL_MS, TimeUnit.MILLISECONDS)
        .onBackpressureDrop()
        .observeOn(Schedulers.single())
        .subscribe { savePeriodicDraftSnapshot() }
        .let { compositeDisposable.add(it) }
    }

    override fun onSubscribe(d: Disposable) {
      compositeDisposable.add(d)
    }

    override fun onSuccess(draft: VoiceNoteDraft) {
      when {
        shouldSend -> sessionCallback.sendVoiceNote(draft)
        !saveDraft -> sessionCallback.cancelEphemeralVoiceNoteDraft(draft)
        else -> sessionCallback.saveEphemeralVoiceNoteDraft(draft)
      }

      session?.dispose()
      session = null
    }

    override fun onError(e: Throwable) {
      Toast.makeText(fragment.requireContext(), R.string.ConversationActivity_unable_to_record_audio, Toast.LENGTH_LONG).show()
      Log.e(TAG, "Error in RecordingSession.", e)

      val currentSnapshot = audioRecorder.getCurrentRecordingSnapshot()
      if (currentSnapshot != null) {
        sessionCallback.cancelEphemeralVoiceNoteDraft(currentSnapshot)
      }

      session?.dispose()
      session = null
    }

    override fun dispose() {
      compositeDisposable.dispose()
    }

    override fun isDisposed(): Boolean = compositeDisposable.isDisposed

    private fun savePeriodicDraftSnapshot() {
      val snapshot = audioRecorder.getCurrentRecordingSnapshot()
      if (snapshot != null) {
        sessionCallback.saveEphemeralVoiceNoteDraft(snapshot)
      }
    }

    fun completeRecording() {
      shouldSend = true
      audioRecorder.stopRecording()
    }

    fun discardRecording() {
      saveDraft = false
      shouldSend = false

      val currentSnapshot = audioRecorder.getCurrentRecordingSnapshot()
      audioRecorder.discardRecording()

      if (currentSnapshot != null) {
        sessionCallback.cancelEphemeralVoiceNoteDraft(currentSnapshot)
      }

      session?.dispose()
      session = null
    }

    fun saveDraft() {
      saveDraft = true
      shouldSend = false
      audioRecorder.stopRecording()
    }
  }
}
