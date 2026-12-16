/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.tags

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.fragment.findNavController
import org.signal.core.ui.compose.ComposeFragment
import org.signal.core.ui.compose.Scaffolds
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.horizontalGutters
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.database.model.MessageTag
import org.signal.core.ui.R as CoreUiR

/**
 * Lets the user recolor or delete their local-only message tags.
 *
 * Local-only feature; nothing on this screen touches the network.
 */
class MessageTagsSettingsFragment : ComposeFragment() {

  private val viewModel: MessageTagsSettingsViewModel by viewModels()

  @Composable
  override fun FragmentContent() {
    val state by viewModel.state.collectAsStateWithLifecycle()

    MessageTagsSettingsScreen(
      state = state,
      onSetColor = viewModel::setColor,
      onDelete = viewModel::delete,
      onNavigationClick = { findNavController().popBackStack() }
    )
  }
}

@Composable
private fun MessageTagsSettingsScreen(
  state: MessageTagsSettingsState,
  onSetColor: (String, Int) -> Unit,
  onDelete: (String) -> Unit,
  onNavigationClick: () -> Unit
) {
  var recoloring by remember { mutableStateOf<MessageTag?>(null) }
  var deleting by remember { mutableStateOf<MessageTag?>(null) }

  Scaffolds.Settings(
    title = stringResource(R.string.message_tags__settings_title),
    navigationIcon = SignalIcons.ArrowStart.imageVector,
    onNavigationClick = onNavigationClick
  ) { contentPadding ->
    when {
      state.isLoading -> Unit

      state.tags.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .horizontalGutters()
        ) {
          Text(
            text = stringResource(R.string.message_tags__settings_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.Center)
          )
        }
      }

      else -> {
        LazyColumn(contentPadding = contentPadding) {
          items(state.tags, key = { it.tag.name.lowercase() }) { usage ->
            TagRow(
              usage = usage,
              onPickColor = { recoloring = usage.tag },
              onDelete = { deleting = usage.tag }
            )
          }
        }
      }
    }
  }

  recoloring?.let { tag ->
    TagColorDialog(
      tag = tag,
      onPick = { color ->
        onSetColor(tag.name, color)
        recoloring = null
      },
      onDismiss = { recoloring = null }
    )
  }

  deleting?.let { tag ->
    DeleteTagDialog(
      tag = tag,
      onConfirm = {
        onDelete(tag.name)
        deleting = null
      },
      onDismiss = { deleting = null }
    )
  }
}

@Composable
private fun TagRow(
  usage: MessageTag.Usage,
  onPickColor: () -> Unit,
  onDelete: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onPickColor)
      .horizontalGutters()
      .padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(
      modifier = Modifier
        .size(32.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(Color(usage.tag.color))
    )

    Spacer(modifier = Modifier.width(16.dp))

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = usage.tag.name,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface
      )

      Text(
        text = pluralStringResource(
          R.plurals.message_tags__settings_message_count,
          usage.messageCount,
          usage.messageCount
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }

    IconButton(onClick = onDelete) {
      Icon(
        painter = painterResource(CoreUiR.drawable.symbol_trash_24),
        contentDescription = stringResource(R.string.message_tags__delete),
        tint = MaterialTheme.colorScheme.error
      )
    }
  }
}

@Composable
private fun TagColorDialog(
  tag: MessageTag,
  onPick: (Int) -> Unit,
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.message_tags__settings_color_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MessageTag.PALETTE.toList().chunked(SWATCHES_PER_ROW).forEach { rowColors ->
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            rowColors.forEach { color ->
              val isSelected = color == tag.color

              Box(
                modifier = Modifier
                  .size(44.dp)
                  .clip(CircleShape)
                  .background(Color(color))
                  .clickable { onPick(color) }
                  .border(
                    width = 3.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                    shape = CircleShape
                  )
              )
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.message_tags__cancel))
      }
    }
  )
}

@Composable
private fun DeleteTagDialog(
  tag: MessageTag,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.message_tags__delete_tag)) },
    text = { Text(stringResource(R.string.message_tags__delete_tag_confirm, tag.name)) },
    confirmButton = {
      TextButton(onClick = onConfirm) {
        Text(stringResource(R.string.message_tags__delete))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.message_tags__cancel))
      }
    }
  )
}

private const val SWATCHES_PER_ROW = 5
