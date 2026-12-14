/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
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
import org.thoughtcrime.securesms.mms.Slide
import org.thoughtcrime.securesms.mms.StickerSlide
import org.thoughtcrime.securesms.mms.VideoSlide
import org.thoughtcrime.securesms.stickers.StickerLocator
import org.thoughtcrime.securesms.testutil.MockSignalStoreRule

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ThumbnailViewTest {

  @get:Rule
  val signalStore = MockSignalStoreRule(relaxed = setOf(InternalValues::class))

  private val requestManager = mockk<RequestManager>(relaxed = true)

  private lateinit var thumbnailView: ThumbnailView
  private lateinit var image: ImageView
  private lateinit var blurHash: ImageView

  @Before
  fun setUp() {
    thumbnailView = ThumbnailView(ContextThemeWrapper(getApplicationContext(), R.style.Signal_DayNight))
    image = thumbnailView.findViewById(R.id.thumbnail_image)
    blurHash = thumbnailView.findViewById(R.id.thumbnail_blurhash)
  }

  @Test
  fun `mirrored image attachment flips the image and blur hash when opting in`() {
    bind(ImageSlide(attachment(mirrored = true)), mirror = true)

    assertScale(-1f)
  }

  @Test
  fun `non-mirrored image attachment stays unflipped`() {
    bind(ImageSlide(attachment(mirrored = false)), mirror = true)

    assertScale(1f)
  }

  @Test
  fun `mirrored image gif attachment flips the image when opting in`() {
    bind(ImageSlide(attachment(contentType = "image/gif", mirrored = true)), mirror = true)

    assertScale(-1f)
  }

  @Test
  fun `default overloads do not mirror even when the attachment is marked mirrored`() {
    thumbnailView.setImageResource(requestManager, ImageSlide(attachment(mirrored = true)), false, false)
    assertScale(1f)

    thumbnailView.setImageResource(requestManager, ImageSlide(attachment(mirrored = true)), false, false, 0, 0, Color.TRANSPARENT)
    assertScale(1f)
  }

  @Test
  fun `video slide is never mirrored even when the attachment is marked mirrored`() {
    bind(
      VideoSlide(attachment(contentType = "video/mp4", transferProgress = AttachmentTable.TRANSFER_PROGRESS_PERMANENT_FAILURE, mirrored = true)),
      mirror = true
    )

    assertScale(1f)
  }

  @Test
  fun `sticker slide is never mirrored even when the attachment is marked mirrored`() {
    val stickerLocator = StickerLocator("pack-id", "pack-key", 1, "😀")
    bind(StickerSlide(attachment(contentType = "image/webp", stickerLocator = stickerLocator, mirrored = true)), mirror = true)

    assertScale(1f)
  }

  @Test
  fun `recycled view resets to unflipped when rebound to a non-mirrored slide`() {
    bind(ImageSlide(attachment(attachmentId = 1L, mirrored = true)), mirror = true)
    assertScale(-1f)

    bind(ImageSlide(attachment(attachmentId = 2L, mirrored = false)), mirror = true)

    assertScale(1f)
  }

  @Test
  fun `permanently failed slide still applies the mirror settlement`() {
    bind(
      ImageSlide(attachment(transferProgress = AttachmentTable.TRANSFER_PROGRESS_PERMANENT_FAILURE, mirrored = true)),
      mirror = true
    )
    assertScale(-1f)

    bind(
      ImageSlide(attachment(attachmentId = 2L, transferProgress = AttachmentTable.TRANSFER_PROGRESS_PERMANENT_FAILURE, mirrored = false)),
      mirror = true
    )

    assertScale(1f)
  }

  @Test
  fun `same contents early return still applies the mirror settlement`() {
    bind(ImageSlide(attachment(mirrored = true)), mirror = true)
    assertScale(-1f)

    bind(ImageSlide(attachment(mirrored = false)), mirror = true)

    assertScale(1f)
  }

  @Test
  fun `fast preflight early return sets and resets the mirror settlement`() {
    bind(ImageSlide(attachment(attachmentId = 1L, fastPreflightId = "same", digest = null, mirrored = true)), mirror = true)
    image.setImageDrawable(ColorDrawable(Color.RED))
    assertScale(-1f)

    bind(ImageSlide(attachment(attachmentId = 2L, fastPreflightId = "same", digest = byteArrayOf(1), mirrored = false)), mirror = true)
    assertScale(1f)

    bind(ImageSlide(attachment(attachmentId = 3L, fastPreflightId = "same", digest = byteArrayOf(2), mirrored = true)), mirror = true)

    assertScale(-1f)
  }

  @Test
  fun `clear resets the mirror settlement`() {
    bind(ImageSlide(attachment(mirrored = true)), mirror = true)
    assertScale(-1f)

    thumbnailView.clear(requestManager)

    assertScale(1f)
  }

  @Test
  fun `setImageDrawable resets the mirror settlement`() {
    bind(ImageSlide(attachment(mirrored = true)), mirror = true)
    assertScale(-1f)

    thumbnailView.setImageDrawable(requestManager, ColorDrawable(Color.RED))

    assertScale(1f)
  }

  private fun bind(slide: Slide, mirror: Boolean = false) {
    thumbnailView.setImageResource(requestManager, slide, false, false, mirror)
  }

  private fun assertScale(expected: Float) {
    assertThat(image.scaleX).isEqualTo(expected)
    assertThat(blurHash.scaleX).isEqualTo(expected)
  }

  private fun attachment(
    attachmentId: Long = 1L,
    contentType: String = "image/jpeg",
    transferProgress: Int = AttachmentTable.TRANSFER_PROGRESS_DONE,
    fastPreflightId: String? = null,
    digest: ByteArray? = null,
    stickerLocator: StickerLocator? = null,
    mirrored: Boolean = false
  ): DatabaseAttachment {
    return DatabaseAttachment(
      attachmentId = AttachmentId(attachmentId),
      mmsId = 1L,
      hasData = false,
      hasThumbnail = false,
      contentType = contentType,
      transferProgress = transferProgress,
      size = 100L,
      fileName = null,
      cdn = Cdn.CDN_0,
      location = null,
      key = null,
      digest = digest,
      incrementalDigest = null,
      incrementalMacChunkSize = 0,
      fastPreflightId = fastPreflightId,
      voiceNote = false,
      borderless = false,
      videoGif = false,
      width = 0,
      height = 0,
      quote = false,
      caption = null,
      stickerLocator = stickerLocator,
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
