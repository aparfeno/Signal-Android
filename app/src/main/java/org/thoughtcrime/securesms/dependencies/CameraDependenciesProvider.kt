/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.dependencies

import org.signal.camera.CameraDependencies
import org.thoughtcrime.securesms.audio.BluetoothRecordingUtil
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.mms.TranscodingConfigProvider
import org.thoughtcrime.securesms.stories.Stories

object CameraDependenciesProvider : CameraDependencies.Provider {

  private var bluetoothRecordingUtil: BluetoothRecordingUtil? = null

  override fun isStoriesFeatureEnabled(): Boolean {
    return Stories.isFeatureEnabled()
  }

  override fun getMaxVideoBitrateBps(): Int {
    return TranscodingConfigProvider.getMaxVideoBitrateBps()
  }

  override fun isBluetoothMicForRecordingEnabled(): Boolean {
    return SignalStore.settings.isBluetoothMicForRecordingEnabled
  }

  override fun connectBluetoothMicrophoneForRecording(onResult: (Boolean) -> Unit) {
    bluetoothRecordingUtil = BluetoothRecordingUtil.create(
      context = AppDependencies.application,
      listener = onResult,
      bluetoothPermissionDeniedHandler = {}
    ).also {
      it.connectBluetoothScoConnection()
    }
  }

  override fun disconnectBluetoothMicrophoneForRecording() {
    bluetoothRecordingUtil?.let {
      it.disconnectBluetoothScoConnection()
      it.destroy()
    }
    bluetoothRecordingUtil = null
  }
}
