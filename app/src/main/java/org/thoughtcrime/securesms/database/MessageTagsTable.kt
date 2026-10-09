package org.thoughtcrime.securesms.database

import android.content.Context
import org.signal.core.util.SqlUtil
import org.signal.core.util.delete
import org.signal.core.util.insertInto
import org.signal.core.util.logging.Log
import org.signal.core.util.readToList
import org.signal.core.util.requireLong
import org.signal.core.util.requireNonNullString
import org.signal.core.util.select
import org.signal.core.util.withinTransaction

/**
 * Local-only, user-created tags that can be applied to individual messages.
 *
 * This data never leaves the device: it is never synced, backed up, or uploaded anywhere.
 *
 * Two tables back this feature:
 *  - [TAG_TABLE_NAME]  : the set of distinct tags the user has created.
 *  - [LINK_TABLE_NAME] : the many-to-many association between messages and tags.
 */
class MessageTagsTable(context: Context, databaseHelper: SignalDatabase) : DatabaseTable(context, databaseHelper) {

  companion object {
    private val TAG = Log.tag(MessageTagsTable::class)

    const val TAG_TABLE_NAME = "message_tag"
    const val LINK_TABLE_NAME = "message_tag_link"

    const val ID = "_id"
    const val NAME = "name"
    const val MESSAGE_ID = "message_id"
    const val TAG_ID = "tag_id"

    /** Maximum number of characters allowed in a user-created tag. */
    const val MAX_TAG_LENGTH = 40

    const val CREATE_TAG_TABLE = """
      CREATE TABLE $TAG_TABLE_NAME (
        $ID INTEGER PRIMARY KEY AUTOINCREMENT,
        $NAME TEXT NOT NULL COLLATE NOCASE
      )
    """

    const val CREATE_LINK_TABLE = """
      CREATE TABLE $LINK_TABLE_NAME (
        $ID INTEGER PRIMARY KEY AUTOINCREMENT,
        $MESSAGE_ID INTEGER NOT NULL REFERENCES ${MessageTable.TABLE_NAME} (${MessageTable.ID}) ON DELETE CASCADE,
        $TAG_ID INTEGER NOT NULL REFERENCES $TAG_TABLE_NAME ($ID) ON DELETE CASCADE,
        UNIQUE($MESSAGE_ID, $TAG_ID) ON CONFLICT IGNORE
      )
    """

    @JvmField
    val CREATE_TABLES = arrayOf(CREATE_TAG_TABLE, CREATE_LINK_TABLE)

    @JvmField
    val CREATE_INDEXES = arrayOf(
      "CREATE UNIQUE INDEX IF NOT EXISTS message_tag_name_index ON $TAG_TABLE_NAME ($NAME)",
      "CREATE INDEX IF NOT EXISTS message_tag_link_message_id_index ON $LINK_TABLE_NAME ($MESSAGE_ID)",
      "CREATE INDEX IF NOT EXISTS message_tag_link_tag_id_index ON $LINK_TABLE_NAME ($TAG_ID)"
    )

    /**
     * Cleans up a raw, user-typed tag into a canonical form. Returns null when the input is
     * blank after trimming.
     */
    @JvmStatic
    fun normalizeTag(raw: String): String? {
      val collapsed = raw.trim().replace(Regex("\\s+"), " ")
      if (collapsed.isEmpty()) {
        return null
      }

      return if (collapsed.length > MAX_TAG_LENGTH) collapsed.substring(0, MAX_TAG_LENGTH) else collapsed
    }
  }

  /**
   * @return Every tag the user has ever created, alphabetically.
   */
  fun getAllTags(): List<String> {
    return readableDatabase
      .select(NAME)
      .from(TAG_TABLE_NAME)
      .orderBy("$NAME COLLATE NOCASE ASC")
      .run()
      .readToList { cursor -> cursor.requireNonNullString(NAME) }
  }

  /**
   * @return Every created tag paired with the number of messages currently carrying it. A tag that
   * no message carries any more is included, with a count of zero.
   */
  fun getTagCounts(): Map<String, Int> {
    val output = LinkedHashMap<String, Int>()

    readableDatabase
      .select("$TAG_TABLE_NAME.$NAME", "COUNT($LINK_TABLE_NAME.$ID)")
      .from("$TAG_TABLE_NAME LEFT JOIN $LINK_TABLE_NAME ON $LINK_TABLE_NAME.$TAG_ID = $TAG_TABLE_NAME.$ID")
      // Without the grouping SQLite folds every tag into one row, so the caller would see a single,
      // arbitrary tag and a count of every link in the table. The builder only offers groupBy after
      // a where, and offers no orderBy once grouped, hence the dummy predicate and the sort below.
      .where("1 = 1")
      .groupBy("$TAG_TABLE_NAME.$ID")
      .run()
      .use { cursor ->
        while (cursor.moveToNext()) {
          output[cursor.requireNonNullString(NAME)] = cursor.getInt(1)
        }
      }

    return output.entries
      .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.key })
      .associateTo(LinkedHashMap()) { it.key to it.value }
  }

  fun getTagsForMessage(messageId: Long): List<String> {
    return getTagsForMessages(listOf(messageId))[messageId] ?: emptyList()
  }

  /**
   * Batch lookup of tags for a set of messages, keyed by message id.
   */
  fun getTagsForMessages(messageIds: Collection<Long>): Map<Long, List<String>> {
    if (messageIds.isEmpty()) {
      return emptyMap()
    }

    val query = SqlUtil.buildFastCollectionQuery("$LINK_TABLE_NAME.$MESSAGE_ID", messageIds)
    val output = mutableMapOf<Long, MutableList<String>>()

    readableDatabase
      .select("$LINK_TABLE_NAME.$MESSAGE_ID", "$TAG_TABLE_NAME.$NAME")
      .from("$LINK_TABLE_NAME INNER JOIN $TAG_TABLE_NAME ON $TAG_TABLE_NAME.$ID = $LINK_TABLE_NAME.$TAG_ID")
      .where(query.where, query.whereArgs)
      .run()
      .use { cursor ->
        while (cursor.moveToNext()) {
          val messageId = cursor.requireLong(MESSAGE_ID)
          output.getOrPut(messageId) { mutableListOf() }.add(cursor.requireNonNullString(NAME))
        }
      }

    return output
  }

  /**
   * @return The ids of every message in the database carrying [rawTag].
   */
  fun getMessageIdsForTag(rawTag: String): List<Long> {
    val tag = normalizeTag(rawTag) ?: return emptyList()

    return readableDatabase
      .select("$LINK_TABLE_NAME.$MESSAGE_ID")
      .from("$LINK_TABLE_NAME INNER JOIN $TAG_TABLE_NAME ON $TAG_TABLE_NAME.$ID = $LINK_TABLE_NAME.$TAG_ID")
      .where("$TAG_TABLE_NAME.$NAME = ? COLLATE NOCASE", tag)
      .run()
      .readToList { cursor -> cursor.requireLong(MESSAGE_ID) }
  }

  /**
   * Attaches [rawTag] to a single message, creating the tag on the fly if needed.
   *
   * @return true if the tag was applied (i.e. the input was not blank).
   */
  fun addTagToMessage(messageId: Long, rawTag: String): Boolean {
    val tag = normalizeTag(rawTag) ?: return false

    writableDatabase.withinTransaction { db ->
      val tagId = getOrCreateTagId(tag)
      db.insertInto(LINK_TABLE_NAME)
        .values(MESSAGE_ID to messageId, TAG_ID to tagId)
        .run()
    }

    return true
  }

  /**
   * Attaches [rawTag] to every message in [messageIds], creating the tag on the fly if needed.
   */
  fun addTagToMessages(messageIds: Collection<Long>, rawTag: String): Boolean {
    val tag = normalizeTag(rawTag) ?: return false
    if (messageIds.isEmpty()) {
      return false
    }

    writableDatabase.withinTransaction { db ->
      val tagId = getOrCreateTagId(tag)
      for (messageId in messageIds) {
        db.insertInto(LINK_TABLE_NAME)
          .values(MESSAGE_ID to messageId, TAG_ID to tagId)
          .run()
      }
    }

    return true
  }

  fun removeTagFromMessage(messageId: Long, rawTag: String) {
    val tag = normalizeTag(rawTag) ?: return
    val tagId = getTagId(tag) ?: return

    writableDatabase.delete(LINK_TABLE_NAME)
      .where("$MESSAGE_ID = ? AND $TAG_ID = ?", messageId, tagId)
      .run()
  }

  /**
   * Replaces the entire set of tags on [messageId] with [rawTags]. Blank entries are ignored.
   */
  fun setTagsForMessage(messageId: Long, rawTags: Collection<String>) {
    val tags = rawTags.mapNotNull { normalizeTag(it) }.distinct()

    writableDatabase.withinTransaction { db ->
      db.delete(LINK_TABLE_NAME).where("$MESSAGE_ID = ?", messageId).run()

      for (tag in tags) {
        val tagId = getOrCreateTagId(tag)
        db.insertInto(LINK_TABLE_NAME)
          .values(MESSAGE_ID to messageId, TAG_ID to tagId)
          .run()
      }
    }
  }

  /**
   * Deletes a tag everywhere, removing it from every message it was applied to.
   */
  fun deleteTag(rawTag: String) {
    val tag = normalizeTag(rawTag) ?: return

    writableDatabase.withinTransaction { db ->
      val tagId = getTagId(tag) ?: return@withinTransaction

      db.delete(LINK_TABLE_NAME).where("$TAG_ID = ?", tagId).run()
      db.delete(TAG_TABLE_NAME).where("$ID = ?", tagId).run()
    }
  }

  private fun getTagId(tag: String): Long? {
    return writableDatabase
      .select(ID)
      .from(TAG_TABLE_NAME)
      .where("$NAME = ? COLLATE NOCASE", tag)
      .run()
      .use { cursor ->
        if (cursor.moveToFirst()) cursor.requireLong(ID) else null
      }
  }

  private fun getOrCreateTagId(tag: String): Long {
    return getTagId(tag) ?: writableDatabase
      .insertInto(TAG_TABLE_NAME)
      .values(NAME to tag)
      .run()
      .let { inserted ->
        if (inserted > 0) inserted else (getTagId(tag) ?: throw IllegalStateException("Failed to create tag '$tag'"))
      }
  }
}
