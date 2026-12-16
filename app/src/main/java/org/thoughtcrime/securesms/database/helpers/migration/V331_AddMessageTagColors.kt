/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import org.signal.core.util.readToList
import org.signal.core.util.requireLong
import org.thoughtcrime.securesms.database.MessageTagsTable
import org.thoughtcrime.securesms.database.SQLiteDatabase
import org.thoughtcrime.securesms.database.model.MessageTag

/**
 * Gives local-only message tags a color.
 *
 * The column is added with the palette's default, and then every existing tag is handed a random
 * color so that tags created before this migration do not all come out looking identical.
 */
@Suppress("ClassName")
object V331_AddMessageTagColors : SignalDatabaseMigration {

  private const val TAG_TABLE = MessageTagsTable.TAG_TABLE_NAME
  private const val ID = MessageTagsTable.ID
  private const val COLOR = MessageTagsTable.COLOR

  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    val hasColor = db.rawQuery("PRAGMA table_info($TAG_TABLE)").readToList { cursor -> cursor.getString(1) }.contains(COLOR)
    if (hasColor) {
      return
    }

    db.execSQL("ALTER TABLE $TAG_TABLE ADD COLUMN $COLOR INTEGER NOT NULL DEFAULT ${MessageTag.DEFAULT_COLOR}")

    val tagIds = db.rawQuery("SELECT $ID FROM $TAG_TABLE").readToList { cursor -> cursor.requireLong(ID) }

    for (tagId in tagIds) {
      db.execSQL("UPDATE $TAG_TABLE SET $COLOR = ? WHERE $ID = ?", arrayOf<Any>(MessageTag.randomColor(), tagId))
    }
  }
}
