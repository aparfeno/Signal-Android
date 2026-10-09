/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.camera

import android.app.Application

/**
 * Camera Feature Module dependencies
 */
object CameraDependencies {
  /** Bitrate used when the embedder has no transcoding config of its own. Matches the highest default 720p target. */
  const val DEFAULT_MAX_VIDEO_BITRATE_BPS = 4_000_000

  private lateinit var _application: Application
  private lateinit var _provider: Provider

  @Synchronized
  fun init(application: Application, provider: Provider) {
    if (this::_application.isInitialized || this::_provider.isInitialized) {
      return
    }

    _application = application
    _provider = provider
  }

  val application
    get() = _application

  fun isStoriesFeatureEnabled(): Boolean {
    return _provider.isStoriesFeatureEnabled()
  }

  fun getMaxVideoBitrateBps(): Int {
    return _provider.getMaxVideoBitrateBps()
  }

  /**
   * Whether the user has asked for recordings to capture from a connected Bluetooth microphone instead of the
   * built-in one.
   */
  fun isBluetoothMicForRecordingEnabled(): Boolean {
    return _provider.isBluetoothMicForRecordingEnabled()
  }

  /**
   * Routes microphone capture through a connected Bluetooth headset for an upcoming recording, if the user has enabled
   * it and a device is available. [onResult] is invoked once the attempt has resolved with true if the Bluetooth
   * route is active. The route is torn down with [disconnectBluetoothMicrophoneForRecording].
   */
  fun connectBluetoothMicrophoneForRecording(onResult: (Boolean) -> Unit) {
    _provider.connectBluetoothMicrophoneForRecording(onResult)
  }

  /** Tears down a Bluetooth microphone route established by [connectBluetoothMicrophoneForRecording]. */
  fun disconnectBluetoothMicrophoneForRecording() {
    _provider.disconnectBluetoothMicrophoneForRecording()
  }

  interface Provider {
    fun isStoriesFeatureEnabled(): Boolean

    /** The highest video bitrate, in bits per second, that captured video may be transcoded to. */
    fun getMaxVideoBitrateBps(): Int = DEFAULT_MAX_VIDEO_BITRATE_BPS

    /** Whether recordings should be captured with a connected Bluetooth microphone when one is available. */
    fun isBluetoothMicForRecordingEnabled(): Boolean = false

    /** Connects a Bluetooth microphone for an upcoming recording. Defaults to reporting that no Bluetooth route is available. */
    fun connectBluetoothMicrophoneForRecording(onResult: (Boolean) -> Unit) {
      onResult(false)
    }

    /** Tears down a Bluetooth microphone route. No-op by default. */
    fun disconnectBluetoothMicrophoneForRecording() = Unit
  }
}
