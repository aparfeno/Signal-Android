/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components

import android.app.Application
import android.net.Uri
import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import assertk.assertThat
import assertk.assertions.isEqualTo
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.RequestManager
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.thoughtcrime.securesms.R

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ZoomingImageViewTest {

  private lateinit var zoomingImageView: ZoomingImageView
  private lateinit var gifView: View
  private lateinit var subsamplingImageView: View

  private val requestBuilder = mockk<RequestBuilder<android.graphics.drawable.Drawable>>(relaxed = true) {
    every { diskCacheStrategy(any()) } returns this@mockk
    every { dontTransform() } returns this@mockk
    every { override(any<Int>(), any<Int>()) } returns this@mockk
    every { addListener(any()) } returns this@mockk
  }
  private val requestManager = mockk<RequestManager>(relaxed = true) {
    every { load(any<Any>()) } returns requestBuilder
  }

  @Before
  fun setUp() {
    zoomingImageView = ZoomingImageView(ContextThemeWrapper(getApplicationContext(), android.R.style.Theme_Material_Light))
    gifView = zoomingImageView.findViewById(R.id.image_view)
    subsamplingImageView = zoomingImageView.findViewById(R.id.subsampling_image_view)
  }

  @Test
  fun `setMirrored flips both image views and restores them`() {
    zoomingImageView.setMirrored(true)
    assertThat(gifView.scaleX).isEqualTo(-1f)
    assertThat(subsamplingImageView.scaleX).isEqualTo(-1f)

    zoomingImageView.setMirrored(false)
    assertThat(gifView.scaleX).isEqualTo(1f)
    assertThat(subsamplingImageView.scaleX).isEqualTo(1f)
  }

  @Test
  fun `setImageUri preserves the mirrored state`() {
    zoomingImageView.setMirrored(true)

    zoomingImageView.setImageUri(requestManager, Uri.parse("content://test/image"), "image/gif") {}

    assertThat(gifView.scaleX).isEqualTo(-1f)
    assertThat(subsamplingImageView.scaleX).isEqualTo(-1f)
  }
}
