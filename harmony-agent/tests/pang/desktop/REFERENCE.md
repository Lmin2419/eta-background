# Desktop reference fixtures and product bridge

Source fixed Android `bc97071646536047e93e2c1f2ca8a19f68e89816`: `ui/screens/desktop/DesktopSessionsScreen.kt` (`DesktopSessionsContent`, `DesktopGroupHeader`, `DesktopSessionLine`, `groupByWorkspace`, `recentSessions`) and `DesktopComponents.kt` (`DesktopConnectionBanner`). The pinned `DesktopScreensRenderTest.kt` supplies harmless synthetic titles and workspace grouping; no paths, protocol messages, credentials or approval tools are copied.

Official artifact 17910641250 SHA256 `98427fb229435c0af1fd0104e65a5a53011bde766026db5378d9858a7fa9e883`, 530 entries CRC checked. `page-DesktopSessions.png` was opened: unconfigured page with large title, settings, dismissible tip, gray status, orange paws, heading, summary and setup action. `desktop-chat-light.png`/`desktop-chat-font200.png` were opened, before the product controls landed. The artifact has no connected grouped desktop session screenshot; grouping is sourced from Kotlin and its synthetic fixture, not claimed as a same-scene screenshot comparison.

`PangDesktopReferenceScreen` is **Previewer-only**; the product desktop route is implemented separately. The unconfigured comparison preserves the disabled visuals of the setup and settings entries for comparison, not functional buttons. Grouped fixture stays explicitly disconnected and displays fixed synthetic data. Title filtering is local only; the fixture does not exercise search-through-messages, status, refresh or live desktop chat. No remote/system API or data is accessed. Actual light/dark/200%/cover screenshot verification remains pending.

Base can register isolated, test-only preview wrappers (never production main pages): `pages/PangDesktopUnconfiguredReferencePreview.ets` instantiates `PangDesktopReferenceScreen({referenceGrouped:false})`; `pages/PangDesktopGroupedReferencePreview.ets` instantiates it with `referenceGrouped:true`. Both `@Entry @Component` wrappers must call the existing `registerEtaFonts`/fixture dark handling like current dedicated previews. Scenario files in this folder are precise candidate tests; base owns routing and test discovery. No production entry or action registration requested. When native simulator verification is allowed, do not use fixture-only screenshots as real application desktop functionality.

## Product bridge verification

The preview comparison above describes the original isolated reference screen. The current product uses `DesktopPages`, `DesktopClient` and `DesktopLink`. Run the actual plugin and the product core from `harmony-agent/` with Node 22+, OpenSSL, Git and tar.

```sh
npm ci
git fetch origin claude/deepseek-mobile-sync-j54ub0
bash scripts/test-desktop-bridge.sh
node --import tsx --test tests/pang/desktop/*.test.ts
```

The script prints the tested revision and extracts its unchanged plugin into a disposable directory. The plugin's server, WebSocket codec, session translator, follow cursor, queue, approvals, schedule and permission handlers are real. A synthetic DSH host provides session events, canned workspace files, in-memory jobs and actions. TLS uses a temporary trusted certificate plus the client's public key pin. The test changes the client's loopback address from 127.0.0.1 to 127.0.0.2 while a prompt is in flight, then stops and restarts the server. It checks exactly-once receipt and no replay. The plugin exposes a single HTTP 401 for a stale code and a revoked token. Both are exercised. This test uses no real account or device and does not verify HarmonyOS radio switching, Asset Store, or native dialogs.

## Connected screen review

The SDK Previewer starts `PangDesktopLinkedPreview.ets` on the regular home screen with sample threads in memory. The wrapper stays out of `main_pages.json` and provides no network or credential access. The scenario `desktop-linked.json` opens the desktop tab, rejects a sample approval, reads a tool result, sends a local draft, revisits the conversation, and opens the schedule list. This path exercises `DesktopPages` and `DesktopSchedules` in the compiled ArkUI runtime.

Check pairing, transport, approval delivery and reconnection separately with the plugin command above. The preview keeps sample state only while that wrapper is alive.

The connected preview also covers both controls entry points and both outcomes of the forget dialog. `desktop-schedule-offline.json` opens an empty schedule list, cancels a new draft and simulates a connection loss on refresh. It then uses the offline page's setup action, reconnects, returns to the schedule and opens it again. The ordinary Android `page-DesktopSchedules.png` corresponds to the offline state. The connected empty list and the draft are separate states.

`desktopScheduleReload.test.ts` checks initial read failure, retry, retention of the previous list on another failed refresh, and a successful empty result. A schedule read failure must not change connection status.

`desktop-compose.json` starts at Home, creates a conversation, sends a first prompt and checks the running queue. Editing returns the pending text to the composer. Removing it and steering a later message survive a visit to another conversation. `desktopCreate.test.ts` exercises the corresponding creation, follow, prompt and reopened inbox frames of DesktopClient.

`desktop-inspect.json` enters the same controls used by the chat title and opens files, context and timing. The sample workspace includes an empty folder, an empty document, a file removed after listing and two successive pages of text. A failed search precedes a successful search. The reopened conversation must still show the same usage breakdown and turn durations. `desktopInspectReopen.test.ts` verifies per-conversation state, older-page sequence numbers and rejected requests.

For the end-to-end plugin check, run `bash scripts/test-desktop-bridge.sh origin/claude/deepseek-mobile-sync-j54ub0`. The reconnect assertions in `bridge.e2e.mjs` cover a dropped subscription, a lost acknowledgement during the network switch, a server restart, and a fresh client reading its saved pairing. `serviceFixture.mjs` verifies the tool and team controls, schedules, browsed files, usage and timing against the actual plugin handlers.

The linked preview has two more synthetic conversations for reading settings. `desktop-goals.json` selects a read-only preset, enables planning, creates and pauses a goal, cancels an edit and opens the conversation again. It then resumes and completes the goal and checks the clear confirmation. `desktop-board.json` reads a completed report, inspects the team board, opens it again, then disables the board and checks that the report stays available. These scenarios never contact a computer. The separate plugin script exercises the live handlers with its disposable data.

`desktop-schedule-life.json` starts from Home with the same isolated sample controller. It checks draft validation, selection of an existing conversation, pause and resume, and a schedule retained across navigation. A simulated first history read fails, a retry returns no deliveries, and the next run supplies a delivery. Deleting the schedule does not remove the target conversation. The fixture never runs user instructions and does not contact the plugin. The independent plug-in test checks actual handlers, including edit conflicts.

`desktop-schedule-rules.json` creates a weekday schedule from Home, edits it into an hourly interval and checks the hour and day labels in the reopened list and details. `desktopScheduleLabels.test.ts` covers interval arithmetic, weekday grouping and foreign time zones from Android's DesktopScheduleText. Formatting does not replace server timing when only a title has changed.

The plugin command also runs `bridgeHome.mjs`. Each of three fresh FoundationControllers starts at Home and enters DesktopSessions with the product DesktopClient. The first leaves an unsubmitted pairing, checks form errors and then pairs to the loopback plugin. The second restores the connection and reads the saved schedule and conversation. The last verifies a confirmed forget survives restarting the controller. The test checks that no prompt was replayed. The isolated host translates ScheduleTiming to ScheduleCatalogEntry, so actual bridge responses include seconds in HH:mm:ss and everySeconds on interval schedules. Separate SDK scenarios exercise the controls and their labels.

`desktop-search.json` opens the connected desktop from Home, changes group expansion, clears a search with no results, finds content from a previous tool and allows one synthetic approval. Reopening the same conversation keeps the decision. `desktopSessionSearch.test.ts` checks short and offline input, concurrent lookups of the same query, connection state after a search failure, retry, ordering and rows removed during search.

`desktop-session-actions.json` long-presses a conversation from Home, marks it read, pins it, cancels and saves a rename, then archives it. It returns Home and reopens the archive, checks that pin is unavailable and restores the conversation. The real-plugin run uses the same operations with the disposable DSH host in `bridgeHome.mjs`. Its in-memory registry and title survive a new FoundationController. The unmodified bridge decides which operations are available and supplies both pin and archive flags. `desktopSessionChange.test.ts` checks unsupported actions, repeated requests, rejected renames and malformed flag replies. Android's per-thread notification switch needs delivery support and is not shown here.

`desktop-schedule-weekdays.json` starts at Home and checks all seven single-glyph weekday controls and full accessibility labels. It clears all days to trigger validation, saves two days in reverse order, reopens the selection, cancels a change and verifies the saved rule. The controls wrap on cover screens to preserve 48vp hit areas. `desktopWeekday.test.ts` covers the three language bundles and local calendar boundaries for Android's delivery time labels.
