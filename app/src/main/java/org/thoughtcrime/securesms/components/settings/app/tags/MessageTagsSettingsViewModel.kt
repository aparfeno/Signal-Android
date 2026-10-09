/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.tags

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageTag

/**
 * Backs the editor for local-only message tags: recoloring and deleting.
 *
 * Local-only feature; nothing here touches the network.
 */
class MessageTagsSettingsViewModel : ViewModel() {

  private val internalState = MutableStateFlow(MessageTagsSettingsState())

  val state: StateFlow<MessageTagsSettingsState> = internalState.asStateFlow()

  init {
    viewModelScope.launch(Dispatchers.IO) { load() }
  }

  fun setColor(tag: String, color: Int) {
    viewModelScope.launch(Dispatchers.IO) {
      SignalDatabase.messageTags.setTagColor(tag, color)
      load()
    }
  }

  /**
   * Deletes the tag from every message it was applied to.
   */
  fun delete(tag: String) {
    viewModelScope.launch(Dispatchers.IO) {
      SignalDatabase.messageTags.deleteTag(tag)
      load()
    }
  }

  private fun load() {
    val usage = SignalDatabase.messageTags.getTagUsage()

    internalState.update { it.copy(tags = usage, isLoading = false) }
  }
}

data class MessageTagsSettingsState(
  val tags: List<MessageTag.Usage> = emptyList(),
  val isLoading: Boolean = true
)
