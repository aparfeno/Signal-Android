/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components

import android.app.Application
import android.view.ContextThemeWrapper
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import assertk.assertThat
import assertk.assertions.isEqualTo
import com.bumptech.glide.RequestManager
import io.mockk.mockk
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.signal.core.models.database.AttachmentId
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.attachments.Cdn
import org.thoughtcrime.securesms.attachments.DatabaseAttachment
import org.thoughtcrime.securesms.database.AttachmentTable
import org.thoughtcrime.securesms.keyvalue.InternalValues
import org.thoughtcrime.securesms.mms.ImageSlide
import org.thoughtcrime.securesms.testutil.MockSignalStoreRule

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AlbumThumbnailViewTest {

  @get:Rule
  val signalStore = MockSignalStoreRule(relaxed = setOf(InternalValues::class))

  private val requestManager = mockk<RequestManager>(relaxed = true)

  private lateinit var albumView: AlbumThumbnailView

  @Before
  fun setUp() {
    albumView = AlbumThumbnailView(ContextThemeWrapper(getApplicationContext(), R.style.Signal_DayNight))
  }

  @Test
  fun `album cell mirrors a mirrored image slide`() {
    albumView.setSlides(
      requestManager,
      listOf(ImageSlide(attachment(1L, mirrored = true)), ImageSlide(attachment(2L, mirrored = false))),
      false
    )

    assertThat(imageIn(R.id.album_cell_1).scaleX).isEqualTo(-1f)
    assertThat(imageIn(R.id.album_cell_2).scaleX).isEqualTo(1f)
  }

  private fun imageIn(cellId: Int): ImageView {
    return albumView.findViewById<ThumbnailView>(cellId).findViewById(R.id.thumbnail_image)
  }

  private fun attachment(attachmentId: Long, mirrored: Boolean): DatabaseAttachment {
    return DatabaseAttachment(
      attachmentId = AttachmentId(attachmentId),
      mmsId = 1L,
      hasData = false,
      hasThumbnail = false,
      contentType = "image/jpeg",
      transferProgress = AttachmentTable.TRANSFER_PROGRESS_DONE,
      size = 100L,
      fileName = null,
      cdn = Cdn.CDN_0,
      location = null,
      key = null,
      digest = null,
      incrementalDigest = null,
      incrementalMacChunkSize = 0,
      fastPreflightId = null,
      voiceNote = false,
      borderless = false,
      videoGif = false,
      width = 0,
      height = 0,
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
