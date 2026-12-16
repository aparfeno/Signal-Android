/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import org.thoughtcrime.securesms.database.MessageTagsTable
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * Adds the tables backing local-only, user-created message tags.
 */
@Suppress("ClassName")
object V343_AddMessageTagsTables : SignalDatabaseMigration {

  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    for (statement in MessageTagsTable.CREATE_TABLES) {
      db.execSQL(statement)
    }

    for (statement in MessageTagsTable.CREATE_INDEXES) {
      db.execSQL(statement)
    }
  }
}
