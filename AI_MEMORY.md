# AI Session Memory — Signal-Android: message tags + scroll-to-top

Saved: 2026-10-08
Repo: `C:\work\signal-android` (shallow clone of `signalapp/Signal-Android`, tag `v8.31.0`)

> **Feature documentation:** see [`MESSAGE_TAGS.md`](./MESSAGE_TAGS.md) for the full write-up of the
> changes (features, data model, architecture, file-by-file list, design decisions, build steps,
> limitations and a manual QA checklist). This file is the shorter build-environment/cheat-sheet.

---

## Build environment facts (VERIFIED)

| Item | Value |
|---|---|
| **Gradle project path for the app module** | `:Signal-Android` — **NOT `:app`** |
| Root project name | `Signal` (`settings.gradle.kts`: `project(":app").name = "Signal-Android"`) |
| Compile task | `:Signal-Android:compilePlayProdDebugKotlin` |
| Assemble task | `:Signal-Android:assemblePlayProdDebug` |
| JDK | 21 — `C:\Program Files\Eclipse Adoptium\jdk-21.0.7.6-hotspot` |
| compileSdk | 37 → SDK package `platforms;android-37.0` (note the `.0`, `android-37` does not exist) |
| NDK | `28.0.13004108` |
| build-tools | `36.0.0` |
| Flavors | `distribution`: `play|website|github|nightly` × `environment`: `prod|staging` |
| Build types | `debug`, `release`, `mocked`, `benchmark` |
| Android SDK | `C:\Users\AlexP\AppData\Local\Android\Sdk` (set in `local.properties`) |
| cmdline-tools | `C:\Users\AlexP\AppData\Local\Android\Sdk\cmdline-tools\latest\bin\sdkmanager.bat` |
| ripgrep | `C:\Users\AlexP\.dotnet\tools\rg.exe` |

### Working build command (USE THIS)

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-21.0.7.6-hotspot'
cd c:\work\signal-android
.\gradlew.bat :Signal-Android:assemblePlayProdDebug --console=plain --no-parallel `
  "-Dorg.gradle.jvmargs=-Xmx6g -XX:MaxMetaspaceSize=1g -Dcom.android.tools.r8.deterministicdebugging=true -XX:+UnlockExperimentalVMOptions -XX:hashCode=3"
```

### Gotcha 1 — Windows long paths

`git clone` fails with `error: unable to create file ...: Filename too long`.
Fix: `git config --global core.longpaths true`, then `git checkout -f HEAD` to complete the checkout.

### Gotcha 2 — Gradle daemon crashes during dexing (IMPORTANT)

`gradle.properties` in the repo hardcodes `org.gradle.jvmargs=-Xmx12g`.
On this machine **physical RAM is 47 GB but committable memory is much lower** (`Win32_OperatingSystem.FreeVirtualMemory` was ~9.8 GB), so the daemon dies with:

```
# There is insufficient memory for the Java Runtime Environment to continue.
# Native memory allocation (mmap) failed to map 1266679808 bytes. Error detail: G1 virtual space
Gradle build daemon disappeared unexpectedly
```

- Check headroom: `(Get-CimInstance Win32_OperatingSystem).FreeVirtualMemory / 1KB` (MB)
- Fix: pass `-Dorg.gradle.jvmargs="-Xmx6g ..."` on the command line (overrides `gradle.properties`) and add `--no-parallel`.
- The crash writes `hs_err_pid*.log` in the repo root — delete it (done).
- `gradlew --stop` before retrying if a daemon is wedged.

### Gotcha 3 — PowerShell + rg quoting

Escaped quotes and `\(` inside `rg` patterns get mangled by PowerShell. Prefer simple patterns, or use `grep_search`/`read_file` tools instead of shelling out.

---

## Feature implementation map

### 1. Local-only message tags

| File | Change |
|---|---|
| `app/src/main/java/org/thoughtcrime/securesms/database/MessageTagsTable.kt` | **NEW.** Tables `message_tag` + `message_tag_link`; `CREATE_TABLES`/`CREATE_INDEXES`; `normalizeTag()` (trim, collapse whitespace, 40-char cap) |
| `.../database/helpers/migration/V330_AddMessageTagsTables.kt` | **NEW.** Runs `MessageTagsTable.CREATE_TABLES` + `CREATE_INDEXES` |
| `.../database/helpers/SignalDatabaseMigrations.kt` | Import + `330 to V330_AddMessageTagsTables`; `DATABASE_VERSION` 329 → **330** |
| `.../database/SignalDatabase.kt` | `messageTagsTable` field; `executeStatements(db, MessageTagsTable.CREATE_TABLES)` in `onCreateTablesIndexesAndTriggers`; `CREATE_INDEXES`; companion `messageTags` accessor (`@get:JvmName("messageTags")`) |
| `.../database/MessageTable.kt` | `getMessageCountForThread(threadId, tagFilter: String? = null)`; `getConversation(..., tagFilter: String? = null)`; private `TAG_FILTER_SUBQUERY` const; `@JvmOverloads` on count |
| `.../conversation/v2/data/MessageDataFetcher.kt` | `tagsFuture` parallel fetch → `ExtraMessageData.tagsById` (defaults to `emptyMap()` so other constructors still compile) |
| `.../conversation/ConversationMessage.java` | `tags` field + `getTags()`; new 9-arg `createWithUnresolvedData(...)` overload; old 8-arg delegates with `null` |
| `.../conversation/v2/data/ConversationDataSource.kt` | `tagFilterProvider: () -> String? = { null }` ctor param; when filtering → size = tag count, **no thread header / placeholders / tombstone padding**; passes `extraData.tagsById[id]` into the factory |
| `.../conversation/v2/ConversationRepository.kt` | `getConversationThreadState(threadId, startPos, tagFilterProvider)` |
| `.../conversation/v2/ConversationViewModel.kt` | `internalTagFilter` + `tagFilter` StateFlow; `setTagFilter()`, `getAllTags()`, `getTagCounts()`, `getTagsForMessage()`, `setTagsForMessage()`, `addTagToMessages()`, `deleteTag()` |
| `.../conversation/v2/ConversationFragment.kt` | `//region Local-only message tags`: `handleTagMessages`, `showMessageTagsDialog`, `saveMessageTags`, `handleScrollToTop`, `scrollToTop`, `handleFilterByTag`, `showTagFilterDialog`, `applyTagFilter`; "Tag message" `ActionItem` added in `setCorrectActionModeMenuVisibility` |
| `app/src/main/res/layout/message_tags_dialog.xml` | **NEW.** EditText + Add button + TextView empty state + `ChipGroup` in a `NestedScrollView` |
| `v2_conversation_item_{text_only,media}_{incoming,outgoing}.xml` | Added `conversation_item_footer_tags` TextView wired between `footer_date` and `footer_pinned` |
| `.../items/V2ConversationItemTextOnlyBindingBridge.kt` | `footerTags` field + both bindings |
| `.../items/V2ConversationItemMediaBindingBridge.kt` | `footerTags` for both bindings |
| `.../items/V2ConversationItemTextOnlyViewHolder.kt` | `presentFooterTags()` (media holder inherits it) |

### 2 & 3. Top-right menu items

| File | Change |
|---|---|
| `app/src/main/res/menu/conversation.xml` | `menu_scroll_to_top`, `menu_filter_by_tag` |
| `.../conversation/ConversationOptionsMenu.kt` | `when` cases → `callback.handleScrollToTop()` / `callback.handleFilterByTag()`; interface methods added |
| `app/src/main/res/values/strings.xml` | `message_tags__*` strings + `Show all messages` etc., appended before `<!-- EOF -->` |

---

## Key design decisions / rationale

- **Tag data is local-only** — never synced, exported, or included in message backups. No backup/export wiring added anywhere.
- **Deleted messages** — `message_tag_link.message_id` has `REFERENCES message(_id) ON DELETE CASCADE`, mirroring `ReactionTable`'s pattern, so message deletion can't leave orphaned tag rows or inflate tag counts. `UNIQUE(message_id, tag_id) ON CONFLICT IGNORE` makes re-adding a tag idempotent.
- **`sourceSets` note** — `message_tag` is NOT added to any backup table allowlist on purpose.
- **Filtering shows only matches** — the list is *not* padded to the unfiltered size; `BufferedPagingController.onDataInvalidated()` re-reads `dataSource.size()`, and `FixedSizePagingController` clamps out-of-range scroll requests.
- **Multi-select tagging only ADDS** tags (tags accumulate); a single message supports full replace/untag.
- **Scroll to top** — the RecyclerView is a *reversed* `LinearLayoutManager` (`ConversationLayoutManager`), so the oldest/top content is item `itemCount - 1`; uses `scrollToPositionTopAligned(itemCount - 1, toolbarOffset)`.
- Tag display is a plain `TextView` in the bubble footer (comma-joined, colour-matched to the footer foreground) rather than chips, to avoid disturbing the carefully tuned ConstraintLayout footer barriers.

---

## Verified results

- `:Signal-Android:compilePlayProdDebugKotlin` → **BUILD SUCCESSFUL**
- `:Signal-Android:compilePlayProdDebugJavaWithJavac` + `:Signal-Android:processPlayProdDebugResources` → **BUILD SUCCESSFUL**
- `:Signal-Android:assemblePlayProdDebug` → **BUILD SUCCESSFUL**

APKs in `app/build/outputs/apk/playProd/debug/`:

```
Signal-Android-play-prod-universal-debug-8.31.0.apk    250.5 MB
Signal-Android-play-prod-arm64-v8a-debug-8.31.0.apk    134.8 MB
Signal-Android-play-prod-x86_64-debug-8.31.0.apk       141.0 MB
Signal-Android-play-prod-x86-debug-8.31.0.apk          139.8 MB
Signal-Android-play-prod-armeabi-v7a-debug-8.31.0.apk  121.7 MB
```

## Not yet done / possible follow-ups

- No unit tests written for `MessageTagsTable` or the tag-filter SQL.
- No way to rename a tag or bulk-manage tags from a settings screen (only per-message tagging + delete via API).
- Tag filter does not compose with message search.
- Filter state is held in the ViewModel only — it resets when the conversation is closed.
