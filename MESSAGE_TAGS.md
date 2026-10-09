# Local Message Tags & Scroll-to-Top

Documentation for the changes made to this fork of [Signal-Android](https://github.com/signalapp/Signal-Android).

Baseline: `v8.31.0` · Database version: `329 → 330`

---

## Table of contents

1. [Overview](#1-overview)
2. [Feature: local message tags](#2-feature-local-message-tags)
3. [Feature: filter by tag](#3-feature-filter-by-tag)
4. [Feature: scroll to top](#4-feature-scroll-to-top)
5. [Data model](#5-data-model)
6. [Architecture & data flow](#6-architecture--data-flow)
7. [File-by-file change list](#7-file-by-file-change-list)
8. [Design decisions](#8-design-decisions)
9. [Building & running](#9-building--running)
10. [Limitations & future work](#10-limitations--future-work)
11. [Manual QA checklist](#11-manual-qa-checklist)

---

## 1. Overview

Three additions, all confined to the conversation screen:

| # | Feature | Where the user sees it |
|---|---|---|
| 1 | Tag a message with one or more tags, creating tags on the fly | Long-press a message → **Tag message** |
| 2 | Filter the thread by a tag | Top-right ⋮ menu → **Filter by tag** |
| 3 | Jump to the top of the thread | Top-right ⋮ menu → **Scroll to top** |

Tags work on any message type — text, audio (voice notes), video, images, documents.

### Privacy

Tag data is **strictly local**. It is created on-device and never:

- sent over the network or to Signal's servers,
- included in Signal message backups (local or remote),
- included in plaintext chat exports,
- synced to linked devices.

This is deliberate — it is a personal organisation aid, not a social feature. Nothing about the tag feature touches any network or backup code path.

---

## 2. Feature: local message tags

### Applying tags

1. Long-press a message (or long-press multiple messages) to enter multi-select mode.
2. A **Tag message** action appears in the bottom action bar alongside Reply / Forward / Delete.
3. The tag dialog opens showing:
   - every tag already in the database as a **checkable chip** (pre-checked for the tags the message currently has, when tagging a single message),
   - a text field plus **Add** button for creating a new tag on the fly.
4. Typing a new tag and pressing **Add** (or the keyboard's Done/Enter key) adds it to the chip list *and* selects it immediately — no separate step.
5. **Save** commits the change.

### Behaviour rules

| Scenario | Behaviour |
|---|---|
| Single message, **Save** | The message's tag set is **replaced** with the selection. Unchecking a tag removes it. |
| Multiple messages, **Save** | Selected tags are **added** to every selected message. Existing tags on those messages are untouched. |
| Duplicate tag names differing only by case | Treated as the same tag (`foo` == `Foo`), enforced by a `COLLATE NOCASE` unique index. |
| Blank / whitespace-only tag | Ignored. |
| Very long tag | Truncated to 40 characters. |
| Re-internal whitespace | Collapsed (`"a   b"` → `"a b"`). |
| Adding a tag twice | Idempotent — no duplicate row. |

### Display

Tags appear in the message bubble footer, comma-separated, between the timestamp and the pin/star icons. They use the bubble's footer foreground colour so they remain legible on every chat colour and wallpaper. The footer text is also exposed as a content description for accessibility.

### Normalisation

`MessageTagsTable.normalizeTag(raw)` is the single canonicalisation point used by every read and write path:

```
"  Groceries  "        -> "Groceries"
"buy   milk"           -> "buy milk"
""                     -> null   (rejected)
<41+ chars>            -> truncated to 40
```

---

## 3. Feature: filter by tag

**Top-right ⋮ menu → Filter by tag**

A dialog lists:

- **Show all messages** (clears any active filter), and
- every tag the user has created, each with the number of messages currently carrying it — e.g. `Groceries (12)`.

Selecting a tag immediately restricts the conversation to only the messages carrying it, and scrolls to the top of that filtered list. A toast confirms: *"Showing messages tagged Groceries"*.

### How filtering works

When a filter is active the conversation data source reports a size equal to the **number of matching messages only**. Consequently:

- the thread header and message-request placeholders are **not** injected,
- no padding entries are produced,
- the list contains only real, matching messages.

Clearing the filter restores the normal view (all messages, header, placeholders) and scrolls to the top.

---

## 4. Feature: scroll to top

**Top-right ⋮ menu → Scroll to top**

Jumps the conversation to its oldest content (the very top of the thread).

### Why it needs special handling

The conversation `RecyclerView` uses a **reversed** `LinearLayoutManager` (`ConversationLayoutManager(context, RecyclerView.VERTICAL, true)`), so position `0` is the *newest* message at the **bottom**. The top of the thread is therefore the **last** item.

The implementation calls:

```kotlin
layoutManager.scrollToPositionTopAligned(itemCount - 1, toolbarOffset)
```

which aligns the item's decorated top just below the toolbar, accounting for the toolbar height and status-bar inset.

---

## 5. Data model

Two tables were added.

### DDL

```sql
CREATE TABLE message_tag (
  _id  INTEGER PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL COLLATE NOCASE
);

CREATE TABLE message_tag_link (
  _id        INTEGER PRIMARY KEY AUTOINCREMENT,
  message_id INTEGER NOT NULL REFERENCES message (_id)      ON DELETE CASCADE,
  tag_id     INTEGER NOT NULL REFERENCES message_tag (_id)  ON DELETE CASCADE,
  UNIQUE(message_id, tag_id) ON CONFLICT IGNORE
);

CREATE UNIQUE INDEX IF NOT EXISTS message_tag_name_index
  ON message_tag (name);

CREATE INDEX IF NOT EXISTS message_tag_link_message_id_index
  ON message_tag_link (message_id);

CREATE INDEX IF NOT EXISTS message_tag_link_tag_id_index
  ON message_tag_link (tag_id);
```

### Entity relationship

```mermaid
erDiagram
    message ||--o{ message_tag_link : "has tags"
    message_tag ||--o{ message_tag_link : "applied to"

    message {
        integer _id PK
        integer thread_id
        integer date_received
    }
    message_tag {
        integer _id PK
        text name "UNIQUE COLLATE NOCASE"
    }
    message_tag_link {
        integer _id PK
        integer message_id FK
        integer tag_id FK
    }
```

### Why the foreign key to `message` matters

`message_tag_link.message_id` carries `ON DELETE CASCADE` referencing `message(_id)`, mirroring the existing `ReactionTable` pattern. This means when a message is deleted, its tag links are removed automatically by SQLite — no orphaned rows, and tag counts stay accurate.

This requires `PRAGMA foreign_keys = ON`, which Signal already enables (`SignalDatabase.onOpen`).

> **Note:** the `message` table must exist before `message_tag_link` is created. This is satisfied on both code paths — fresh installs create tables in `SignalDatabase.onCreateTablesIndexesAndTriggers`, and upgrades run the migration after the `message` table already exists.

---

## 6. Architecture & data flow

### Migration

| Item | Value |
|---|---|
| Migration object | `V330_AddMessageTagsTables` |
| Registered in | `SignalDatabaseMigrations.migrations` as `330 to V330_AddMessageTagsTables` |
| `DATABASE_VERSION` | `329` → `330` |

The migration reuses the same DDL constants as fresh-install creation (`MessageTagsTable.CREATE_TABLES` / `CREATE_INDEXES`), so the two paths cannot drift apart.

Fresh installs pick the tables up via `SignalDatabase.onCreateTablesIndexesAndTriggers`.

### Read path

Tags are loaded alongside all other per-message extra data so that adding them costs no extra round-trip:

```mermaid
sequenceDiagram
    participant UI as ConversationDataSource
    participant F as MessageDataFetcher
    participant DB as MessageTagsTable

    UI->>F: fetch(records)
    Note over F: parallel with mentions,<br/>reactions, attachments, ...
    F->>DB: getTagsForMessages(ids)
    DB-->>F: Map<messageId, List<String>>
    F-->>UI: ExtraMessageData.tagsById
    UI->>UI: ConversationMessageFactory(... tags)
    UI-->>UI: ConversationMessage.getTags()
```

`MessageDataFetcher` already fans out to a bounded executor; the tag lookup is submitted as one more parallel future (`tagsFuture`), so it overlaps with the existing queries rather than serialising behind them.

### Write path

`ConversationFragment` → `ConversationViewModel` → `MessageTagsTable`, all on `Schedulers.io()`, with the UI resuming on the main thread. After a write the paging controller is notified so only the affected rows re-bind:

- single message → `pagingController.onDataItemChanged(key)` (targeted re-bind),
- multi-select → `onDataItemChanged` for each affected id,
- filter change or tag deletion → `pagingController.onDataInvalidated()` (full re-query).

### Filter path

`ConversationDataSource` accepts a provider rather than a value, so a filter change is observed at query time without rebuilding the data source:

```kotlin
class ConversationDataSource(
  ...,
  private val tagFilterProvider: () -> String? = { null },
  ...
)
```

- `size()` returns the tag-filtered count when a filter is active, otherwise the normal count including header/placeholder padding.
- `load()` passes the tag into `MessageTable.getConversation(..., tagFilter = ...)` and skips header/placeholder injection while filtering.

### Tag-filter SQL

The filter is a correlated subquery, parameterised so tag names are never string-interpolated:

```sql
_id IN (
  SELECT message_tag_link.message_id
  FROM message_tag_link
  INNER JOIN message_tag ON message_tag._id = message_tag_link.tag_id
  WHERE message_tag.name = ? COLLATE NOCASE
)
```

Bound as a single `?` argument added to the existing selection arguments in `getConversation` and `getMessageCountForThread`.

---

## 7. File-by-file change list

### New files

| File | Purpose |
|---|---|
| `app/src/main/java/org/thoughtcrime/securesms/database/MessageTagsTable.kt` | Table DDL, indexes, `normalizeTag()`, and the full storage API |
| `app/src/main/java/org/thoughtcrime/securesms/database/helpers/migration/V330_AddMessageTagsTables.kt` | Creates the two tables on upgrade |
| `app/src/main/res/layout/message_tags_dialog.xml` | Tag picker/creator dialog layout (input + Add + empty state + `ChipGroup`) |

### Modified files

#### Database

| File | Change |
|---|---|
| `database/helpers/SignalDatabaseMigrations.kt` | Import `V330...`; register `330 to V330_AddMessageTagsTables`; `DATABASE_VERSION` → `330` |
| `database/SignalDatabase.kt` | `messageTagsTable` instance; create tables in `onCreateTablesIndexesAndTriggers`; create indexes; companion `messageTags` accessor |
| `database/MessageTable.kt` | `TAG_FILTER_SUBQUERY` constant; `tagFilter` parameter on `getConversation(...)` and `getMessageCountForThread(...)` (`@JvmOverloads` preserves existing callers) |

#### Model & data loading

| File | Change |
|---|---|
| `conversation/ConversationMessage.java` | `tags` field, `getTags()`, new 9-arg `createWithUnresolvedData(...)` overload; the previous 8-arg overload delegates with `null` |
| `conversation/v2/data/MessageDataFetcher.kt` | Parallel `tagsFuture`; `ExtraMessageData.tagsById` (defaults to `emptyMap()` so other call sites stay source-compatible) |
| `conversation/v2/data/ConversationDataSource.kt` | `tagFilterProvider` constructor parameter; filter-aware `size()` and `load()` |
| `conversation/v2/ConversationRepository.kt` | `getConversationThreadState(threadId, startPos, tagFilterProvider)` |

#### View model & menu

| File | Change |
|---|---|
| `conversation/v2/ConversationViewModel.kt` | `tagFilter` state; `setTagFilter`, `getAllTags`, `getTagCounts`, `getTagsForMessage`, `setTagsForMessage`, `addTagToMessages`, `deleteTag` |
| `conversation/ConversationOptionsMenu.kt` | `menu_scroll_to_top` / `menu_filter_by_tag` dispatch; two new `Callback` methods |
| `res/menu/conversation.xml` | Two new menu items |

#### Conversation UI

| File | Change |
|---|---|
| `conversation/v2/ConversationFragment.kt` | New `//region Local-only message tags` with all handlers; **Tag message** action in the multi-select bar |
| `conversation/v2/items/V2ConversationItemTextOnlyBindingBridge.kt` | `footerTags` binding field |
| `conversation/v2/items/V2ConversationItemMediaBindingBridge.kt` | `footerTags` binding field |
| `conversation/v2/items/V2ConversationItemTextOnlyViewHolder.kt` | `presentFooterTags()` (inherited by the media view holder) |

#### Resources

| File | Change |
|---|---|
| `res/layout/v2_conversation_item_text_only_outgoing.xml` | `conversation_item_footer_tags` `TextView` |
| `res/layout/v2_conversation_item_text_only_incoming.xml` | `conversation_item_footer_tags` `TextView` |
| `res/layout/v2_conversation_item_media_outgoing.xml` | `conversation_item_footer_tags` `TextView` |
| `res/layout/v2_conversation_item_media_incoming.xml` | `conversation_item_footer_tags` `TextView` |
| `res/values/strings.xml` | `message_tags__*` strings |

### Storage API reference

| Method | Description |
|---|---|
| `normalizeTag(raw): String?` | Canonicalises user input; `null` when blank |
| `getAllTags(): List<String>` | All tags, alphabetical, case-insensitive |
| `getTagCounts(): Map<String, Int>` | Tag → number of messages carrying it |
| `getTagsForMessage(messageId): List<String>` | Tags on one message |
| `getTagsForMessages(ids): Map<Long, List<String>>` | Batch lookup |
| `getMessageIdsForTag(rawTag): List<Long>` | Reverse lookup |
| `addTagToMessage(messageId, rawTag): Boolean` | Creates the tag if needed; idempotent |
| `addTagToMessages(ids, rawTag): Boolean` | Bulk version, for multi-select |
| `removeTagFromMessage(messageId, rawTag)` | Detaches one tag from one message |
| `setTagsForMessage(messageId, rawTags)` | Replaces the whole set (transactional) |
| `deleteTag(rawTag)` | Removes the tag and all of its links (transactional) |

### New string resources

`message_tags__menu_filter_by_tag`, `message_tags__menu_scroll_to_top`, `message_tags__menu_tag_message`, `message_tags__filter_dialog_title`, `message_tags__filter_all`, `message_tags__filter_empty`, `message_tags__filtered_toast`, `message_tags__filter_cleared_toast`, `message_tags__sheet_title`, `message_tags__sheet_hint`, `message_tags__sheet_add`, `message_tags__sheet_save`, `message_tags__sheet_empty`, `message_tags__delete_tag`, `message_tags__delete_tag_confirm`, `message_tags__delete`, `message_tags__cancel`, `message_tags__tag_indicator`

---

## 8. Design decisions

**Data is local-only and deliberately excluded from backups.**
No backup exporter, storage-service, or linked-device code path was touched. Tag names are user-authored free text, so keeping them off the wire avoids both privacy questions and any need for a wire format.

**`ON DELETE CASCADE` on the message foreign key.**
Mirrors `ReactionTable`. Without it, deleted messages would leave orphans that silently inflate `getTagCounts()` and could resurface as phantom filter matches.

**Tag names are case-insensitively unique.**
Users would find `Groceries` and `groceries` as separate tags confusing. Enforced at the schema level with `COLLATE NOCASE` plus a unique index, so it holds even against direct SQL.

**Normalisation happens in one place.**
`normalizeTag()` is applied on every read and write, so the DB never contains a value that a lookup couldn't match.

**Filter resolves the *filtered* count, not a padded size.**
The alternative — padding the filtered list to the unfiltered size — would produce blank rows or index-mapping bugs. Returning the true filtered count is simpler and correct; the paging controller re-reads `dataSource.size()` on invalidation, and out-of-range scroll requests are clamped.

**Tags shown as footer text, not chips.**
The bubble footer is a carefully tuned `ConstraintLayout` bounded by `barrier_footer_top`/`barrier_footer_bottom`. A plain `TextView` slotted between the timestamp and the pin/star icons integrates without disturbing those barriers, and inherits theme colouring for free.

**Filter passed as a provider, not a value.**
`tagFilterProvider: () -> String?` lets the filter change at query time without rebuilding the `ConversationDataSource` or its paging controller.

**Single-message tagging replaces; multi-select adds.**
Replace gives unambiguous "this is what the message is tagged with" semantics on a single message, while add-only on multi-select avoids silently wiping the differing tag sets of several messages.

---

## 9. Building & running

### Requirements

| Component | Version |
|---|---|
| JDK | 21 |
| Android SDK platform | `android-37.0` |
| Android NDK | `28.0.13004108` |
| Android build-tools | `36.0.0` |

`local.properties` must point at the SDK:

```properties
sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
```

### Command

The app module's Gradle project name is **`:Signal-Android`**, not `:app`:

```powershell
$env:JAVA_HOME='<path to JDK 21>'
.\gradlew.bat :Signal-Android:assemblePlayProdDebug
```

Output: `app/build/outputs/apk/playProd/debug/`

### Known environment issues

**Gradle daemon out-of-memory during dexing.** The repo hardcodes `org.gradle.jvmargs=-Xmx12g`. On machines with ample physical RAM but limited *committable* memory the daemon dies with:

```
Native memory allocation (mmap) failed to map ... bytes. Error detail: G1 virtual space
Gradle build daemon disappeared unexpectedly
```

Workaround — override the heap and disable parallelism:

```powershell
.\gradlew.bat :Signal-Android:assemblePlayProdDebug --no-parallel `
  "-Dorg.gradle.jvmargs=-Xmx6g -XX:MaxMetaspaceSize=1g -Dcom.android.tools.r8.deterministicdebugging=true -XX:+UnlockExperimentalVMOptions -XX:hashCode=3"
```

Check available commit memory with `(Get-CimInstance Win32_OperatingSystem).FreeVirtualMemory / 1KB` (MB).

**Windows long paths.** Cloning can fail with `Filename too long`. Fix with `git config --global core.longpaths true`, then `git checkout -f HEAD`.

### Build variants

Flavors are `distribution` × `environment`:

`play` | `website` | `github` | `nightly`  ·  `prod` | `staging`

e.g. `:Signal-Android:assembleWebsiteProdDebug`.

---

## 10. Limitations & future work

- **Multi-select cannot remove tags.** Adding is supported; removing requires tagging a single message. A future pass could compute the intersection of the selection's tags and pre-check those, then diff on save.
- **No tag rename or bulk management UI.** `MessageTagsTable` exposes enough to build a settings screen (`getAllTags`, `getTagCounts`, `deleteTag`), but no screen exists.
- **`deleteTag` has no UI entry point.** The API and strings (`message_tags__delete_tag*`) are in place but unwired.
- **Filter does not compose with in-chat search.** The two are independent.
- **Filter state is not persisted.** Held in the view model, so it resets when the conversation is closed. Persisting it (e.g. per-thread in `KeyValue`) would be a small follow-up.
- **Tag order in the footer is not user-controlled.** Alphabetical as returned by the query.
- **No automated tests.** See the QA checklist below for manual coverage.
- **No tag limit per message.** Bounded in practice by the 40-character-per-tag rule and the footer's `maxEms="14"` single-line ellipsis.

---

## 11. Manual QA checklist

### Tagging

- [ ] Long-press a **text** message → **Tag message** appears in the action bar
- [ ] Long-press an **audio/voice** message → tag dialog works
- [ ] Long-press a **video** message → tag dialog works
- [ ] Create a brand-new tag from the dialog; it is added to the list *and* selected
- [ ] Creating a tag via the keyboard Done/Enter key behaves the same as the **Add** button
- [ ] Save, reopen the dialog → the tag is still checked
- [ ] Uncheck the tag and save → tag disappears from the bubble footer
- [ ] Add two tags to one message → both appear in the footer
- [ ] Enter a tag differing only in case from an existing one → reuses the existing tag instead of creating a duplicate
- [ ] Enter only whitespace → nothing is created
- [ ] Enter a 100-character tag → truncated to 40 characters
- [ ] Select 3 messages → tag them → all 3 show the tag, pre-existing tags preserved
- [ ] Tag a message, then delete that message → no stale count in the filter dialog

### Filtering

- [ ] **Filter by tag** opens with tags and correct counts
- [ ] Selecting a tag shows only tagged messages, and scrolls to the top
- [ ] **Show all messages** restores the full thread, including the thread header
- [ ] Applying a filter in a thread where nothing matches shows an empty list without crashing
- [ ] Adding a tag while a filter is active updates the filtered view
- [ ] With no tags created, **Filter by tag** shows the "no tags yet" message instead of an empty list
- [ ] The active filter resets when leaving and reopening the conversation (known limitation)

### Scroll to top

- [ ] In a long thread, **Scroll to top** lands on the oldest message with it just below the toolbar
- [ ] Tapping it again when already at the top is a no-op (no crash, no jump)
- [ ] Works on a thread short enough not to scroll
- [ ] Works with a wallpaper set (footer/menu tint still legible)

### Regression

- [ ] In-chat search still works and hides the other menu items while expanded
- [ ] Reply / Forward / Delete / Star / Copy / Save still work in multi-select
- [ ] Message bubbles render correctly for all four variants (text/media × in/out) with wallpaper on and off
- [ ] Pin and star footer icons still appear and are positioned correctly when a tag is present
- [ ] Fresh install (new database) creates the tag tables — verify with `SELECT name FROM sqlite_master WHERE name LIKE 'message_tag%'`
- [ ] Upgrading an existing database from version 329 runs `V330` without error

---

*Baseline commit: Signal-Android `v8.31.0`. See `AI_MEMORY.md` for build-environment notes.*
