# 胖小胖 (Pangxiaopang) — Eta Background Edition

[简体中文](README.md) · [English](README_EN.md) · [Version history and source map](etax/README.md) · [Build instructions](.github/RELEASING.md)

胖小胖 (formerly "Eta 后台版") is a derivative branch of **[Eta](https://github.com/Mangi-11/Eta), created by [蛮吉 / Mangi-11](https://github.com/Mangi-11)**, based on upstream v3.3.5. From 2026-11-06 the app is shown as 胖小胖 with a coral paw-print icon. This repository maintains background virtual-display automation and related task, notification and lifecycle extensions. It is an independent distribution. The internal project name remains `Etax`; its Android package is `io.github.mangi.etax`.

A development candidate adds built-in Root configuration for the system assistant, with a durable backup, read-back checks, user-confirmed power-key wake and restoration. It does not depend on Vector or inject into system_server. Physical power-key routing on ColorOS remains unverified; this is not a fix claim for the earlier soft reboot. [Implementation and acceptance](etax/NATIVE_ASSISTANT.md).

## Latest test build

**2026-12-08 · `3.3.5` 胖小胖 · versionCode `2026120802`**, engine `20261130-e53-recents-takeover`.

The local small model (experimental) replay now measures fairly. Recording keeps element positions, and replay folds the text inside a list row into that row; before, the small model saw only an unnamed clickable. The report adds three lines: how often matching words from the step intent to element names agrees with the AI without any model, whether the AI's pick is in the small model's top three, and how many steps had intent text and positions.

Leaving 胖小胖 with Back from a conversation no longer stops the running task. It keeps going in the background, notifies you when done, and the conversation picks up its progress and result next time you open it. Record steps now captures background-screen steps that carry a screenshot; before, a whole task often left just one step. In Chinese, the settings page 快手层（实验） is renamed 本地小模型（实验）.

The fast layer (experimental) can now download a local model and replay offline. Under Settings → Fast layer → Local models, download Qwen3.5 0.8B (about 500 MB) or 2B (about 1.2 GB) from ModelScope on Wi-Fi only, with resume and a file check, or import a .gguf you downloaded on a computer. Offline replay lets the small model re-pick your recorded steps and reports the time per step, how often it matches the AI, and how many steps it could take at each confidence level; the results copy as text. It does not take over real tasks yet.

Fast layer (experimental) begins ([plan 22](etax/design/22-local-fast-layer.md)). A new settings page shows how much model time recent runs spent on rounds that only looked, tapped, scrolled or pressed keys: the part a small on-phone model could take over later. Record steps, off by default, saves the on-screen element list and the AI's choice at every step for the next version's replay test. It stays on the phone and skips typed text and password fields.

When system speech recognition does not work, you can now find out why: Test recognition services, under Recognition service in the speech settings, tries each recognizer on the phone, says which ones work and which refuse 胖小胖, pins the one you tap, and copies the results as text.

Manage the desktop's scheduled tasks from the phone (bridge 1.0.0): a Scheduled tasks row on the Desktop page lists every task, and you can create, edit, pause, run now, browse the run history and delete. Desktop session settings gain a Team board (turn Agent Team on or off and see who works on what), Context usage (how much the system prompt, tools and messages take), Timing (time and tokens per round) and Files (browse, search and preview text, images and PDFs in the workspace). With the System speech recognizer, vendor services such as Breeno or XiaoAi are now found, one can be picked by hand, the next one is tried when a service fails, and the system voice input box is offered when none works.

Desktop sessions (bridge 0.9.0): tool cards say what happened (command, exit code, line changes, to-dos, sources), long results open in full, and images returned by tools show up. A finished turn gets a "N files changed" card, and recommendation cards at the end of an answer look like the desktop's. From the phone you can switch the permission preset (full access asks again), toggle plan mode, set and pause a goal, watch and stop background jobs, and pick an agent preset for a new session. Unread marks are shared with the desktop sidebar, and long-press can mark a session unread. Keys and tokens in your messages are masked. Me lists each entry once, the task completion card no longer repeats the answer, voice settings apply as you change them, and the 200% font layout is fixed. See [plan 21](etax/design/21-audit.md).

The chat "+" menu now has Take photo: shoot with the system camera and attach the photo directly, in desktop sessions and phone chats alike. Portrait photos, including ones picked from the gallery, are no longer sent sideways.

Desktop sessions: a desktop "Run workflow" now shows the same workflow node as the desktop, with members grouped by phase and each status, and you can tap a member to open its session. The node stays visible when a finished turn folds. Requires bridge 0.7.1. The running strip no longer lingers after a desktop task has finished. Every completed reply now has a Branch button, as on the desktop, and you can branch from an earlier turn while the desktop is still working. Turns started by a subagent or a schedule count as their own turn, so the answer before them is no longer folded away. Bridge 0.7.0 supports DSH 0.2.3 (older bridges cannot read its model list there) and still works with 0.2.1 and 0.2.2.
Every full-page list now bounces and gives a haptic tick at the end, rows slide smoothly when one is added or removed, the Haptics switch silences every vibration, and animation speeds are consistent across the app. Home and a conversation, and home and All chats, now slide like secondary pages, and the back gesture previews home before you let go. Home is no longer rebuilt when you return. Switching bottom tabs fades in only the new page in all four themes. Secondary page titles are now as bold as top-level titles. Tasks moved out of the bottom bar into Me. Saved task cards and long-press menus use smaller text and narrower popups. "Select text" from a long-pressed answer opens again. A motion and flow review with a staged plan is in [plan 20](etax/design/20-motion-and-flow.md).
Saved tasks can run when you join a chosen Wi-Fi network or a chosen app posts a new notification, and tasks can chain up to five steps, each starting only after the previous one succeeds. Font sizes are now consistent across pages and themes for list rows, section labels, your messages and the conversation title. The four interface themes now share one skeleton: navigation at the bottom, the same home header, search straight to all chats, and continuous conversations; savings mode is retired. Fill in saved task parameters before running, restrict scheduled runs to charging, and preview skills shared as ZIPs, links or QR images. Find a message or delete selected messages in local chats. Wide screens keep the chat beside the list. Paired desktop sessions support inline approvals and workspace path references with bridge 0.6.2.

APK: **`Pangxiaopang-3.3.5-2026120802.apk`**.

**[Download the signed test APK from CI](https://github.com/Lmin2419/eta-background/actions/workflows/etax-build.yml?query=branch%3Aetax-batch-integration)** · [Changelog](etax/README.md#release-2026120802)

> Development baseline: `main` is the latest version. New work starts from `main`.

## What this branch adds

- Built-in Bing search with a bounded DuckDuckGo fallback, safe network diagnostics, and overlay settings navigation that remains available after permission is granted.
- Foreground tools for the current page; virtual displays for explicitly requested background work or continuation.
- Root-backed virtual displays with per-task screen ownership, observations and input state.
- Shared capability registration, window readiness checks, explicit scroll targets, and separate input acceptance/change evidence with bounded no-progress retries.
- Two executing tasks and at most two active or retained displays; bounded queuing and serialized access to the same app.
- Live conversation recovery after leaving the power-button assistant sheet.
- Separate native task notifications, streaming progress, pause/stop controls and in-place result updates. Compatible systems can show them as Live Updates / Fluid Cloud.
- Optional native completion banners on the same task card, with separate conversation, app handoff and inline continuation actions. The Appearance switch disables pop-ups while retaining task notifications.
- Inline notification replies to continue the original conversation, plus a separate action to open the ETA conversation.
- Capture suspension after completion, retained app pages and verified foreground handoff before releasing an empty display.
- Pause only the affected run when its app leaves the hidden display; do not pull it back or replay input without manual resume.
- Capture-allocation rollback and command admission control while timed-out work drains, with fresh observation required before subsequent input.
- Shared display geometry validation, landscape capture, screenshot-coordinate mapping and structured rejection diagnostics.
- Assistant sheet transitions, optional edge lighting in Appearance settings and conversation reading-position restoration.

Upstream v3.3.5 Subagents, Secondary Model selection, progress details, tool summaries and Debian recovery are included. Subagents cannot borrow their parent's background display tools. Screen-off pauses execution; resume manually after unlocking. Earlier three-display and screen-off execution experiments have been superseded.

## Requirements and limitations

Android 13+, ARM64. Background virtual displays require Root and the accessibility service. Configure your own model provider. Device feedback primarily comes from OPPO Find X9 Ultra / ColorOS 17; notification presentation and cross-display behavior depend on the ROM.

Retained and active displays share the two-display capacity. Retained pages can be reclaimed for new work. Android memory pressure, cross-display configuration changes or the target app itself may still recreate an activity; seamless game handoff is not guaranteed. ETA does not force an app restart merely to remove letterboxing.

## Source, builds and history

The complete current source is on [`main`](https://github.com/Lmin2419/eta-background/tree/main). Earlier sources remain on [`etax-3.3.3`](https://github.com/Lmin2419/eta-background/tree/etax-3.3.3), [`etax-3.3.4`](https://github.com/Lmin2419/eta-background/tree/etax-3.3.4), and in the [background development history](https://github.com/Lmin2419/eta-background/commits/etax-3.3.4-background-multitask), which now also includes the v3.3.5 integration.

See the [version history and source map](etax/README.md) and [build/signing instructions](.github/RELEASING.md) (Chinese). Download APKs from this repository's [Releases](https://github.com/Lmin2419/eta-background/releases), published automatically after each signed build on `main`. Branch test builds are available from [Etax Build runs](https://github.com/Lmin2419/eta-background/actions/workflows/etax-build.yml); those artifacts require a GitHub login and expire after 30 days. Upstream Eta APKs do not contain this branch's additions.

Application source lives in `app/`, background bridges in `app/src/main/java/com/eta/shadow/`, the Root engine in `etax/engine/`, and shared geometry and action evidence in `etax/shared/`. Regression tests in `app/src/test/` and deployment script tests in `etax/engine/tests/` remain part of the build.

## Attribution and license

Credit to **蛮吉 (Mangi-11)** and the [Eta contributors](https://github.com/Mangi-11/Eta/graphs/contributors). Upstream: [Mangi-11/Eta](https://github.com/Mangi-11/Eta). Background branch: [Lmin2419/eta-background](https://github.com/Lmin2419/eta-background).

Upstream Eta moved to **[GPL-3.0](LICENSE)** in 3.4.1. This project now includes upstream 3.4.x code and follows GPL-3.0 as well, keeping the upstream copyright and attribution. You may use, modify and distribute it; distributed modified versions must publish their source under GPL-3.0. Third-party components retain their own licenses.

Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
