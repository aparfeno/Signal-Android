/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.attachments

import android.app.Application
import android.os.Parcel
import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.signal.core.models.database.AttachmentId
import org.thoughtcrime.securesms.database.AttachmentTable

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class DatabaseAttachmentTest {

  @Test
  fun `parcel round trip preserves mirrored true`() {
    val restored = roundTrip(attachment(mirrored = true))

    assertThat(restored.mirrored).isEqualTo(true)
  }

  @Test
  fun `parcel round trip preserves mirrored false`() {
    val restored = roundTrip(attachment(mirrored = false))

    assertThat(restored.mirrored).isEqualTo(false)
  }

  private fun roundTrip(attachment: DatabaseAttachment): DatabaseAttachment {
    val parcel = Parcel.obtain()
    attachment.writeToParcel(parcel, 0)
    parcel.setDataPosition(0)
    val restored = Attachment.CREATOR.createFromParcel(parcel) as DatabaseAttachment
    parcel.recycle()
    return restored
  }

  private fun attachment(mirrored: Boolean): DatabaseAttachment {
    return DatabaseAttachment(
      attachmentId = AttachmentId(42L),
      mmsId = 7L,
      hasData = true,
      hasThumbnail = true,
      contentType = "image/jpeg",
      transferProgress = AttachmentTable.TRANSFER_PROGRESS_DONE,
      size = 1_000L,
      fileName = "photo.jpg",
      cdn = Cdn.CDN_3,
      location = "location",
      key = "key",
      digest = byteArrayOf(1, 2, 3),
      incrementalDigest = null,
      incrementalMacChunkSize = 0,
      fastPreflightId = null,
      voiceNote = false,
      borderless = false,
      videoGif = false,
      width = 100,
      height = 200,
      quote = false,
      caption = null,
      stickerLocator = null,
      blurHash = null,
      audioHash = null,
      transformProperties = null,
      displayOrder = 0,
      uploadTimestamp = 0,
      dataHash = null,
      archiveCdn = null,
      thumbnailRestoreState = AttachmentTable.ThumbnailRestoreState.NONE,
      archiveTransferState = AttachmentTable.ArchiveTransferState.NONE,
      archiveThumbnailTransferState = AttachmentTable.ArchiveTransferState.NONE,
      uuid = null,
      quoteTargetContentType = null,
      metadata = null,
      mirrored = mirrored
    )
  }
}
