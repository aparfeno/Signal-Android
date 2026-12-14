/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import android.content.ContentValues
import androidx.test.core.app.ApplicationProvider
import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.thoughtcrime.securesms.testutil.SignalDatabaseMigrationRule

@Suppress("ClassName")
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class V342_AddMirroredColumnToAttachmentTableTest {

  @get:Rule val signalDatabaseRule = SignalDatabaseMigrationRule(341)

  @Test
  fun `existing attachment rows default to unmirrored`() {
    val id = insertAttachment()

    runMigration()

    assertThat(mirroredOf(id)).isEqualTo(0)
  }

  @Test
  fun `the mirrored column accepts true`() {
    val id = insertAttachment()

    runMigration()
    signalDatabaseRule.database.execSQL("UPDATE attachment SET mirrored = 1 WHERE _id = $id")

    assertThat(mirroredOf(id)).isEqualTo(1)
  }

  private fun runMigration() {
    V342_AddMirroredColumnToAttachmentTable.migrate(ApplicationProvider.getApplicationContext(), signalDatabaseRule.database, 341, 342)
  }

  private fun insertAttachment(): Long {
    val values = ContentValues().apply {
      put("content_type", "image/jpeg")
      put("message_id", 1L)
      put("transfer_state", 0)
    }

    return signalDatabaseRule.database.insert("attachment", null, values)
  }

  private fun mirroredOf(id: Long): Int {
    signalDatabaseRule.database.query("attachment", arrayOf("mirrored"), "_id = ?", arrayOf(id.toString()), null, null, null).use {
      it.moveToFirst()
      return it.getInt(0)
    }
  }
}
