# Local Message Tags & Scroll-to-Top

Documentation for the changes made to this fork of [Signal-Android](https://github.com/signalapp/Signal-Android).

Baseline: `v8.31.0` · Database version: `329 → 331`

---

## Table of contents

1. [Overview](#1-overview)
2. [Feature: local message tags](#2-feature-local-message-tags)
3. [Feature: tag colors & tag settings](#3-feature-tag-colors--tag-settings)
4. [Feature: filter by tag](#4-feature-filter-by-tag)
5. [Feature: scroll to top](#5-feature-scroll-to-top)
6. [Data model](#6-data-model)
7. [Architecture & data flow](#7-architecture--data-flow)
8. [File-by-file change list](#8-file-by-file-change-list)
9. [Design decisions](#9-design-decisions)
10. [Building & running](#10-building--running)
11. [Limitations & future work](#11-limitations--future-work)
12. [Manual QA checklist](#12-manual-qa-checklist)

---

## 1. Overview

All additions are confined to the conversation screen and Settings → Chats, and all of them are
local-only.

| # | Feature | Where the user sees it |
|---|---|---|
| 1 | Tag a message with one or more tags, creating tags on the fly | Long-press a message → tag rows at the top of the menu |
| 2 | Every tag has a color, chosen at random on creation and editable afterwards | Colored chips in the message bubble, swatches in the long-press menu and the filter picker |
| 3 | Recolor or delete a tag everywhere | Settings → Chats → **Tags** |
| 4 | Filter the thread by a tag | Top-right ⋮ menu → **Filter by tag** |
| 5 | Jump to the top of the thread | Top-right ⋮ menu → **Scroll to top** |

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

### Applying tags to one message

1. Long-press a message. The emoji strip and the message menu float over the thread.
2. The **tag rows come first** in that menu: one per tag the user has created, each drawn as a chip in the tag's own color, with a checkbox to its left. The checkbox is checked when the message already carries the tag.
3. Tapping a tag row applies it. Tapping the same row again removes it — the row is a toggle.
4. The row after them is **New tag**. It asks for a name, creates the tag with a random color, and applies it straight away.

### Applying tags to several messages

1. Long-press a message and pick **Multi-select** from the menu (or tick further messages once in multi-select mode).
2. The **Tag message** action appears in the bottom action bar alongside Reply / Forward / Delete.
3. The tag dialog opens showing every existing tag as a checkable chip — each in its own color — plus a text field and **Add** button for creating a new tag on the fly.
4. Typing a new tag and pressing **Add** (or the keyboard's Done/Enter key) creates it and selects it immediately. It is created at that moment so the chip can show the color the database actually gave it.
5. **Save** commits the change.

### Behaviour rules

| Scenario | Behaviour |
|---|---|
| Single message, tap a tag row | Applies the tag, or removes it when the message already carries it (toggle). |
| Single message, **Save** in the dialog | The message's tag set is **replaced** with the selection. Unchecking a tag removes it. |
| Multiple messages, **Save** | Selected tags are **added** to every selected message. Existing tags on those messages are untouched. |
| Duplicate tag names differing only by case | Treated as the same tag (`foo` == `Foo`), enforced by a `COLLATE NOCASE` unique index. |
| Blank / whitespace-only tag | Ignored. |
| Very long tag | Truncated to 40 characters. |
| Re-internal whitespace | Collapsed (`"a   b"` → `"a b"`). |
| Adding a tag twice | Idempotent — no duplicate row. |
| Color of a new tag | Chosen at random from a fixed palette the first time the tag is created. |

### Display

Tags appear in their own dedicated line inside the message bubble, separate from the date, delivery status, pin, and star footer line. Each tag is a colored chip — a rounded fill in the tag's color with the tag name on top, drawn in white or black depending on how bright the color is. There are no comma separators between them.

The tag row always gets its own line below the message text and above the existing footer. The ordinary footer keeps its existing tuck/under-body placement. The bubble is widened when the message text alone would leave the tag row wrapping, so the tags fit on one line; when the tags are wider than the screen allows they wrap rather than overflowing.

The tag row is anchored to the bubble itself (`conversation_item_body_wrapper`) rather than to the date or pin/star views. Those are `GONE` in the very case this feature matters most — a bubble whose only footer content is its tags — and a `GONE` view collapses to a point rather than sitting where it would have. Anchoring to a `GONE` sibling also silently stole the `footer_end_pad` width from the available space, which was exactly enough to clip a lone chip.

The row is also exposed as a content description for accessibility.

### Normalisation

`MessageTagsTable.normalizeTag(raw)` is the single canonicalisation point used by every read and write path:

```
"  Groceries  "        -> "Groceries"
"buy   milk"           -> "buy milk"
""                     -> null   (rejected)
<41+ chars>            -> truncated to 40
```

---

## 3. Feature: tag colors & tag settings

### Colors

Every tag carries an ARGB color, picked at random from a fixed palette (`MessageTag.PALETTE`, ten mid-to-dark hues) the first time the tag is created. The palette is curated rather than free-form so that `MessageTag.contentColorOn` always resolves to white and a tag name stays readable whatever color it was handed.

The color is shown in three places:

| Where | How |
|---|---|
| Message bubble | A filled rounded chip behind the tag name |
| Long-press menu | The tag row's icon is drawn as a rounded chip in the tag color, with the glyph inside in white; a checkbox to the left shows whether the tag is applied |
| Filter-by-tag picker | A colored `●` prefix on each row, via a `ForegroundColorSpan` |

### Settings → Chats → Tags

A list of every tag the user has created, each row showing:

- a color swatch,
- the tag name,
- how many messages currently carry it.

Tapping a row opens a color picker — the ten palette colors as circles, with the current one ringed. Choosing a color recolors the tag everywhere, immediately.

Each row has a delete button. Deleting asks for confirmation and then removes the tag **and all of its links**, so it disappears from every message it was applied to. The tag is gone from the pickers too.

An empty state is shown when no tags exist yet.

---

## 4. Feature: filter by tag

**Top-right ⋮ menu → Filter by tag**

A dialog lists:

- **Show all messages** (clears any active filter), and
- every tag the user has created, preceded by a swatch in the tag's own color and followed by the number of messages currently carrying it — e.g. `●  Groceries (12)`.

Selecting a tag immediately restricts the conversation to only the messages carrying it, and scrolls to the top of that filtered list. A toast confirms: *"Showing messages tagged Groceries"*.

### How filtering works

When a filter is active the conversation data source reports a size equal to the **number of matching messages only**. Consequently:

- the thread header and message-request placeholders are **not** injected,
- no padding entries are produced,
- the list contains only real, matching messages.

Clearing the filter restores the normal view (all messages, header, placeholders) and scrolls to the top.

---

## 5. Feature: scroll to top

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

## 6. Data model

Two tables were added.

### DDL

```sql
CREATE TABLE message_tag (
  _id   INTEGER PRIMARY KEY AUTOINCREMENT,
  name  TEXT NOT NULL COLLATE NOCASE,
  color INTEGER NOT NULL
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
        integer color "ARGB, picked from MessageTag.PALETTE"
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

## 7. Architecture & data flow

### Migration

| Item | Value |
|---|---|
| Migration object | `V330_AddMessageTagsTables`, then `V331_AddMessageTagColors` |
| Registered in | `SignalDatabaseMigrations.migrations` as `330 to V330_AddMessageTagsTables` and `331 to V331_AddMessageTagColors` |
| `DATABASE_VERSION` | `329` → `330` → `331` |

The first migration reuses the same DDL constants as fresh-install creation (`MessageTagsTable.CREATE_TABLES` / `CREATE_INDEXES`), so the two paths cannot drift apart.

The second adds the `color` column with the palette's default, then hands every existing tag a random color — without that, tags created before the migration would all come out the same color. Fresh installs get the column straight from `CREATE_TAG_TABLE` and never run the backfill.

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
    DB-->>F: Map<messageId, List<MessageTag>>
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

## 8. File-by-file change list

### New files

| File | Purpose |
|---|---|
| `.../database/MessageTagsTable.kt` | Table DDL, indexes, `normalizeTag()`, and the full storage API |
| `.../database/model/MessageTag.kt` | A tag (name + color), `MessageTag.Usage`, the color palette, `randomColor()`, `contentColorOn()` |
| `.../database/helpers/migration/V330_AddMessageTagsTables.kt` | Creates the two tables on upgrade |
| `.../database/helpers/migration/V331_AddMessageTagColors.kt` | Adds the `color` column, backfills a random color per existing tag |
| `.../conversation/v2/items/MessageTagChipSpan.kt` | `ReplacementSpan` drawing one tag as a rounded chip |
| `.../components/settings/app/tags/MessageTagsSettingsFragment.kt` | Settings screen: tag list, color picker, delete |
| `.../components/settings/app/tags/MessageTagsSettingsViewModel.kt` | Backs that screen |
| `res/layout/message_tags_dialog.xml` | Multi-select tag picker/creator dialog (input + Add + empty state + `ChipGroup`) |
| `res/layout/message_tag_new_dialog.xml` | Name prompt for the long-press menu's **New tag** |

### Modified files

#### Database

| File | Change |
|---|---|
| `database/helpers/SignalDatabaseMigrations.kt` | Register `330 to V330_AddMessageTagsTables` and `331 to V331_AddMessageTagColors`; `DATABASE_VERSION` → `331` |
| `database/SignalDatabase.kt` | `messageTagsTable` instance; create tables in `onCreateTablesIndexesAndTriggers`; create indexes; companion `messageTags` accessor |
| `database/MessageTable.kt` | `TAG_FILTER_SUBQUERY` constant; `tagFilter` parameter on `getConversation(...)` and `getMessageCountForThread(...)` (`@JvmOverloads` preserves existing callers) |

#### Model & data loading

| File | Change |
|---|---|
| `database/model/MessageTag.kt` | Tag model; `Usage` pairs a tag with its message count |
| `conversation/ConversationMessage.java` | `List<MessageTag> tags` field, `getTags()`, new 9-arg `createWithUnresolvedData(...)` overload; the previous 8-arg overload delegates with `null` |
| `conversation/v2/data/MessageDataFetcher.kt` | Parallel `tagsFuture`; `ExtraMessageData.tagsById: Map<Long, List<MessageTag>>` (defaults to `emptyMap()` so other call sites stay source-compatible) |
| `conversation/v2/data/ConversationDataSource.kt` | `tagFilterProvider` constructor parameter; filter-aware `size()` and `load()` |
| `conversation/v2/ConversationRepository.kt` | `getConversationThreadState(threadId, startPos, tagFilterProvider)` |

#### View model & menu

| File | Change |
|---|---|
| `conversation/v2/ConversationViewModel.kt` | `tagFilter` + `allTagsSnapshot`; `setTagFilter`, `getAllTags`, `refreshAllTags`, `getTagUsage`, `getTagsForMessage`, `setTagsForMessage`, `setTagColor`, `ensureTag`, `removeTagFromMessage`, `addTagToMessages`, `deleteTag` |
| `conversation/ConversationOptionsMenu.kt` | `menu_scroll_to_top` / `menu_filter_by_tag` dispatch; two new `Callback` methods |
| `res/menu/conversation.xml` | Two new menu items |
| `conversation/ReactionAction.kt` | New `ReactionMenuAction` sealed type: `Standard` / `ToggleTag` / `NewTag` |
| `conversation/ReactionMenu.kt` | Tag rows (in color, checked when applied) + a **New tag** row, ahead of the standard actions |
| `conversation/v2/ChatReactionOverlayController.kt` | Takes a `knownTags: () -> List<MessageTag>` provider; pending action is now a `ReactionMenuAction` |
| `conversation/ConversationContextMenu.kt` | Caps its own height at 70% of the screen so a long tag list scrolls instead of overrunning |
| `components/menu/ActionItem.kt` | New optional `color` — a tag row draws its icon as a chip in that color |
| `components/menu/ContextMenuList.kt` | Renders that chip, and clears the background/padding on recycled non-tag rows |

#### Conversation UI

| File | Change |
|---|---|
| `conversation/v2/ConversationFragment.kt` | `//region Local-only message tags`: tag handlers, `handleToggleTag`, `handleNewTag`, colored filter dialog; **Tag message** action in the multi-select bar |
| `conversation/v2/items/V2ConversationItemTextOnlyBindingBridge.kt` | `footerTags` binding field |
| `conversation/v2/items/V2ConversationItemMediaBindingBridge.kt` | `footerTags` binding field |
| `conversation/v2/items/V2ConversationItemTextOnlyViewHolder.kt` | `presentFooterTags()` builds the chip row (inherited by the media view holder); `bubbleViews` includes the tags view |
| `conversation/v2/items/V2FooterPositionDelegate.kt` | Knows about the tags view: reserves the row's height, forces the tags onto their own line, and raises the bubble's minimum width so the chips fit on one line |

#### Settings

| File | Change |
|---|---|
| `res/navigation/app_settings_with_change_number.xml` | New `messageTagsSettingsFragment` destination + action from `chatsSettingsFragment` |
| `.../settings/app/chats/ChatsSettingsFragment.kt` | Handles `MessageTagsClicked` → navigates |
| `.../settings/app/chats/ChatsSettingsViewModel.kt` | `MessageTagsClicked` branch (handled in the fragment) |
| `feature/app-settings/.../ChatsSettingsScreen.kt` | **Tags** row + `ChatsSettingsTestTags.ROW_MESSAGE_TAGS` |
| `feature/app-settings/.../ChatsSettingsEvents.kt` | `MessageTagsClicked` event |

#### Resources

| File | Change |
|---|---|
| `res/layout/v2_conversation_item_text_only_{outgoing,incoming}.xml` | `conversation_item_footer_tags` `TextView`: full-width, wrapping, `lineSpacingExtra`, `paddingTop` |
| `res/layout/v2_conversation_item_media_{outgoing,incoming}.xml` | Same |
| `res/values/strings.xml` | `message_tags__*` strings, plus the settings title/empty/color-title and the message-count plural |
| `feature/app-settings/res/values/strings.xml` | `ChatsSettingsFragment__message_tags` + `__message_tags_summary` |

### Storage API reference

| Method | Description |
|---|---|
| `normalizeTag(raw): String?` | Canonicalises user input; `null` when blank |
| `getAllTags(): List<MessageTag>` | All tags, alphabetical, case-insensitive |
| `getTagUsage(): List<MessageTag.Usage>` | Every tag with the number of messages carrying it |
| `getTagsForMessage(messageId): List<MessageTag>` | Tags on one message |
| `getTagsForMessages(ids): Map<Long, List<MessageTag>>` | Batch lookup |
| `getMessageIdsForTag(rawTag): List<Long>` | Reverse lookup |
| `addTagToMessage(messageId, rawTag): Boolean` | Creates the tag if needed; idempotent |
| `addTagToMessages(ids, rawTag): Boolean` | Bulk version, for multi-select |
| `ensureTag(rawTag): MessageTag?` | Creates the tag if needed and returns it, so a caller can show the color it was given |
| `removeTagFromMessage(messageId, rawTag)` | Detaches one tag from one message |
| `setTagsForMessage(messageId, rawTags)` | Replaces the whole set (transactional) |
| `setTagColor(rawTag, color): Boolean` | Recolors one tag |
| `deleteTag(rawTag)` | Removes the tag and all of its links (transactional) |

### New string resources

`message_tags__menu_filter_by_tag`, `message_tags__menu_scroll_to_top`, `message_tags__menu_tag_message`, `message_tags__menu_new_tag`, `message_tags__filter_dialog_title`, `message_tags__filter_all`, `message_tags__filter_empty`, `message_tags__filtered_toast`, `message_tags__filter_cleared_toast`, `message_tags__sheet_title`, `message_tags__sheet_hint`, `message_tags__sheet_add`, `message_tags__sheet_save`, `message_tags__sheet_empty`, `message_tags__new_tag_title`, `message_tags__new_tag_hint`, `message_tags__new_tag_invalid`, `message_tags__delete_tag`, `message_tags__delete_tag_confirm`, `message_tags__delete`, `message_tags__cancel`, `message_tags__tag_indicator`, `message_tags__settings_title`, `message_tags__settings_empty`, `message_tags__settings_color_title`, `message_tags__settings_message_count` (plural)

In the `feature/app-settings` module: `ChatsSettingsFragment__message_tags`, `ChatsSettingsFragment__message_tags_summary`.

---

## 9. Design decisions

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

**Chips are drawn by a span, not by views.**
The footer is a carefully tuned `ConstraintLayout`; the tag row shares a single `TextView` for its chips, and that view is measured and positioned separately from the date and pin/star marks. One view per tag would mean re-teaching all of that. A `ReplacementSpan` draws each tag as a rounded chip inside the existing `TextView`, so the layout machinery is untouched. The cost is that the chip bleeds slightly above the ascent and below the descent, hence the `lineSpacingExtra` and `paddingTop` on the four footer tags views.

**Tags occupy a separate row from the ordinary footer.**
`V2FooterPositionDelegate` reserves the measured tag-row height in addition to the ordinary footer height. When ordinary footer items occupy the bubble bottom, the tag row is translated above them. When the footer is tucked beside the last text line, the tags remain at the bubble bottom with their own reserved line beneath the body. With no other footer items, the tag row sits at the bubble bottom.

**Bubble width is raised, not the chips' wrapping.**
A `matchConstraintMinWidth` equal to the wider of the ordinary footer and tag row on the body wrapper keeps the tags on one line when the message itself is narrow. `layout_constrainedWidth="true"` was already on the item, so the minimum is still capped by the space actually available — tags wider than the screen wrap rather than overflowing. The tag width is measured from the spans and not from the tags view, because a measured width is capped by the very bubble this is trying to widen.

**The tag row is anchored to the bubble, not to the footer.**
The natural-looking choice — anchoring it to `footer_date` and `footer_pinned`, as the other footer items are — breaks in the one case this feature is most used in: a bubble with tags and no other footer, where every one of those views is `GONE`. A `GONE` sibling collapses to a point, and the residual `footer_end_pad` width came straight out of the chip's room: a `ReplacementSpan` cannot be broken, so a single tag had nowhere to wrap and was clipped, while two or more wrapped and survived. Anchoring both edges to `conversation_item_body_wrapper` gives the row exactly the width `tagsWidth()` budgets for it, and removes the dependency on `GONE` state altogether.

**Colors are a curated palette, not arbitrary.**
Ten mid-to-dark hues, so `contentColorOn` always resolves to white and a tag name stays readable whatever color it was handed. Tag colors are stored per *tag*, not per message or per chat.

**The chip row is measured, not assumed.**
`MessageTagChipSpan.getSize()` includes the chip's own padding, and `V2FooterPositionDelegate` sums the spans' sizes plus one space per gap. The chip metrics therefore live in exactly one place; the tag-row height is added to the body's bottom padding rather than merged with the ordinary footer height.

**Tag editing lives under Settings → Chats.**
Next to Chat folders, which is the other per-user organization feature. That screen — not the long-press menu — is where destructive actions live, keeping the menu a fast path for applying tags.

**Filter passed as a provider, not a value.**
`tagFilterProvider: () -> String?` lets the filter change at query time without rebuilding the `ConversationDataSource` or its paging controller.

**Single-message tagging replaces; multi-select adds.**
Replace gives unambiguous "this is what the message is tagged with" semantics on a single message, while add-only on multi-select avoids silently wiping the differing tag sets of several messages.

---

## 10. Building & running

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

## 11. Limitations & future work

- **Multi-select cannot remove tags.** Adding is supported; removing requires tagging a single message. A future pass could compute the intersection of the selection's tags and pre-check those, then diff on save.
- **Tags cannot be renamed.** Colors can be changed and tags deleted from Settings → Chats → Tags, but the name is fixed once created.
- **Colors come from a fixed palette.** No arbitrary color picker, and no per-chat or per-theme color variants.
- **Filter does not compose with in-chat search.** The two are independent.
- **Filter state is not persisted.** Held in the view model, so it resets when the conversation is closed. Persisting it (e.g. per-thread in `KeyValue`) would be a small follow-up.
- **Tag order in the footer is not user-controlled.** Alphabetical as returned by the query.
- **No automated tests.** See the QA checklist below for manual coverage.
- **No tag limit per message.** Bounded in practice only by the 40-characters-per-tag rule; a long tag list wraps onto extra footer lines.

---

## 12. Manual QA checklist

### Tagging (long-press menu)

- [ ] Long-press a **text** message → the menu opens with the tag rows at the top, above Reply
- [ ] Long-press an **audio/voice** message → the tag rows work
- [ ] Long-press a **video** message → the tag rows work
- [ ] With no tags yet, only **New tag** is shown above the standard actions
- [ ] **New tag** → enter a name → the tag is created and applied immediately
- [ ] **New tag** → confirm with a blank name → warned, and the dialog stays open
- [ ] Tap a tag row → it is applied and its icon becomes a checkmark
- [ ] Tap the same row again → the tag is removed
- [ ] Apply several tags → all appear as chips in the bubble
- [ ] Create a tag, reopen the menu → the new tag is listed (no app restart needed)
- [ ] Create a tag differing only in case from an existing one → reuses the existing tag
- [ ] Create a 100-character tag → truncated to 40 characters
- [ ] A very long tag list scrolls inside the menu rather than running off-screen

### Tagging (multi-select)

- [ ] **Multi-select** from the long-press menu → **Tag message** appears in the action bar
- [ ] The dialog shows existing tags as colored chips, pre-checked for the message's own tags
- [ ] Create a tag from the dialog → the chip immediately shows the color the database gave it
- [ ] Creating a tag via the keyboard Done/Enter key behaves the same as **Add**
- [ ] Uncheck a tag and save → it disappears from the bubble footer
- [ ] Select 3 messages → tag them → all 3 show the tag, pre-existing tags preserved
- [ ] Tag a message, then delete that message → no stale tag counts

### Tag colors in the bubble

- [ ] Each tag is a filled rounded chip in its color, with no comma separators
- [ ] Tag names remain legible on every palette color, on both light and dark themes, and over a wallpaper
- [ ] A short message with long tags → the bubble widens so the tags fit on one line
- [ ] A message with more tags than fit the screen width → the chips wrap onto further lines inside the bubble, and none are clipped or overlap the message text
- [ ] A message with **no other footer content** (no date, no pin/star) but with tags → the tags get their own row and do not overlap the message text
- [ ] A message with no other footer content and exactly **one** tag → that tag is visible, as are two, three, etc.
- [ ] A message with a visible timestamp and exactly **one** tag → the timestamp and tag occupy separate lines
- [ ] A message with two tags plus timestamp, pin/star, and delivery status → tags occupy their own line without covering any footer item
- [ ] The same on an incoming (left) bubble and on a media bubble with no caption
- [ ] Long-press the same message → the tag rows are drawn as chips in the menu
- [ ] Multi-line message + tags → the tags never draw over the last line of text

### Filtering

- [ ] **Filter by tag** opens with tags, colored swatches and correct counts
- [ ] Selecting a tag shows only tagged messages, and scrolls to the top
- [ ] **Show all messages** restores the full thread, including the thread header
- [ ] Applying a filter in a thread where nothing matches shows an empty list without crashing
- [ ] Adding a tag while a filter is active updates the filtered view
- [ ] With no tags created, **Filter by tag** shows the "no tags yet" message instead of an empty list
- [ ] All created tags are listed — not just one (regression: the counts query used to fold every tag into a single row)
- [ ] A freshly created tag appears in the list
- [ ] The active filter resets when leaving and reopening the conversation (known limitation)

### Tag settings

- [ ] Settings → Chats → **Tags** lists every tag with its swatch and message count
- [ ] Tapping a row opens the color picker with the current color ringed
- [ ] Picking a color recolors the tag in the picker grid immediately
- [ ] Returning to a conversation, the bubble chips and the long-press menu use the new color
- [ ] Deleting a tag asks for confirmation, then removes it from the list
- [ ] After deleting, the tag is gone from every message's bubbles and from the filter picker
- [ ] With no tags, the screen shows its empty state
- [ ] Deleting a tag that a filter is using does not crash the conversation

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
