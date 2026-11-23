# AGENTS.md

## Project
Termux-Toolbox is an Android companion for the real Termux environment. Preserve the real Termux shell, paths, commands, and compatibility with existing Termux workflows. The app UI is an assisting layer, not a replacement shell.

## Working rules
- Inspect the repository and its current instructions before changing code.
- Preserve existing user work. Never use destructive Git operations or overwrite uncertain state.
- Make focused changes, inspect the resulting diff, and run relevant validation before reporting completion.
- Use Termux only when a device-side action is required; provide one copy-ready command and wait for its result.
- Keep terminal command history immutable; retain failures and corrections rather than erasing history.
- Do not claim a build, installation, or runtime test passed without evidence.
- Keep generated build/cache artifacts out of source restoration unless intentionally required.

## Project-specific priorities
- Recover and reconcile the complete working source before implementing terminal-copy changes.
- Verify the complete terminal WebView asset entrypoint and its local xterm/FitAddon dependencies before changing terminal behavior; TerminalActivity must not load an asset path that is absent from the repository.
- Verify Android manifest/navigation wiring before treating a screen implementation as reachable in the app.
- Build the request-follow-up and live-preview features on an explicit, persistent operation model; corrections must supersede prior active steps without deleting immutable history.
- Terminal copy is the immediate top priority: copy the complete output of the latest multiline paste batch when commands are pasted together; for ordinary single-line input, copy the latest command. Never require users or external models to repackage commands into one shell expression. Preserve full terminal scrollback and keep separately typed commands distinct.
- The yellow output marker is configured by PS0 in ~/.bashrc; preserve it. Do not treat every marker occurrence as a new command boundary without testing multiline and interactive behavior.
- Preserve the real interactive PTY session and support multiple output chunks per command.
- Command-output capture uses private OSC boundaries; keep the existing yellow PS0 text intact and do not retrofit old tmux shells by sending commands into a potentially busy pane.
- Keep command capture independent of xterm scrollback limits; old sessions without the capture session option must report that a fresh session is required.

## Project Memory Continuity
- Read PROJECT_MEMORY.md and SESSION_HANDOFF.md before resuming work.
- Append completed work to WORK_LOG.md; never rewrite historical entries.
- Run scripts/project-memory.sh checkpoint after each verified milestone.
- A checkpoint is a handoff aid, not proof: verify Git state, files, and tests.
- Never claim an unverified task or build is complete.


## Terminal session lifecycle
- A new app launch starts one clean, temporary terminal session; saved sessions are never auto-restored.
- Sessions become persistent user-visible saved sessions only after an explicit save action with an optional display name.
- The saved-sessions screen opens only the session selected by the user; removing an entry from that list must not silently kill its tmux session.
- Backgrounding the app must not create another terminal. Keep PTY attachment lifecycle separate from persistent tmux session lifetime.

## Terminal capture transport (protocol v3)
- Keep command capture separate from the PTY bytes used to render xterm.js.
- For new compatible tmux sessions, capture pane output through an app-owned tmux pipe-pane process writing to a private FIFO; forward it as independent bridge capture frames.
- Keep START/END as private OSC 777 markers in the pane stream. Do not wrap them in tmux DCS passthrough.
- Persist the original pane ID in the owned tmux session. Reattach capture only to that pane; never silently switch to the active pane or replace a pipe-pane not marked as Toolbox-owned.
- Mark protocol-v3 sessions explicitly. Older sessions must remain usable for terminal interaction but report that a fresh session is required for command-output capture.
- On reattach, stop only a stale Toolbox-owned pipe, clean its recorded FIFO, and create a new private FIFO. On detach/close, stop the owned pipe and remove its FIFO.
- Keep onOutput for terminal rendering and onCapture for TerminalCommandCapture.accept; do not feed both streams into the same capture parser.
- Verify Python syntax, bridge protocol, restore behavior, high-volume output, UTF-8, and interactive TUI behavior before calling this transport complete.
- The focused device integration test is scripts/test-termux-local-bridge-capture.py; run it on Termux with tmux installed after py_compile. It verifies the private FIFO capture path, multiline UTF-8 output, large output, and reattachment.


## Terminal scrollback restoration
- The background service owns a bounded, byte-exact PTY output history for each live session (currently the most recent 256 KiB per session).
- On Activity/WebView recreation, create the xterm instance, replay the service snapshot, then accept only live output frames with sequence numbers newer than the snapshot. This prevents duplicate output during reconnect races.
- Keep screen-output history separate from command-output capture files. Never re-run shell commands to reconstruct the screen.
- If the history limit or terminal escape-state truncation affects restoration, report the limitation accurately; do not claim an unlimited or pixel-identical screen restore.


## Temporary terminal crash recovery
- Keep temporary-session recovery separate from the explicitly saved-session registry. Saved sessions must never be auto-restored.
- Persist only the temporary session identity, working directory, display label, creation timestamp, and metadata version; never persist commands, terminal output, tokens, or shell environment.
- Limit the transient registry to the four UI-supported concurrent sessions and write it synchronously/atomically enough to survive abrupt process death. Never evict an existing record to make room; reject a fifth distinct session and preserve the older records. Fail closed on corrupt or unknown registry data rather than overwriting it.
- Discover candidates through the authenticated local bridge. The bridge must independently verify the tmux `@termux_toolbox=1` ownership marker; a `tbx_` name alone is never proof of ownership.
- Match discovered names against the app's transient registry. Do not enumerate, attach to, alter, or delete unregistered tmux sessions.
- Recovery is user-confirmed. Use `restore_only=true`; never create a replacement shell when a candidate is missing.
- The tmux integration test must exercise `restore_only=true` for a valid reattach and assert that missing/unowned targets are rejected without creating or altering sessions.
- A failed or uncertain discovery/restore must preserve metadata and existing tmux sessions. Never clean up candidates automatically.
- Keep `START_NOT_STICKY` unchanged unless separate evidence proves a lifecycle change is needed.
- Device validation must distinguish source checks from real-world recovery. Do not claim process-death recovery is proven until naturally observed or explicitly tested on-device.

- On reattach, the recovery snapshot must target the exact pane ID stored in `@termux_toolbox_capture_pane`; never use the session's currently active pane as a substitute.
- On a verified reattach, replay a bounded tmux `capture-pane -p -e -S -` snapshot before live PTY frames so useful scrollback can return after process loss. Treat it as best-effort text/ANSI history, not an exact restoration of cursor, terminal modes, or unlimited scrollback.


## Quick Tools feature
- Keep Quick Tools isolated from TerminalActivity, TerminalKeepAliveService, TermuxLocalBridgeClient, and termux-local-bridge.py. Do not modify those components for Quick Tools.
- Quick Tools runs Python in Termux through RUN_COMMAND. Transfer input/output through a one-shot TCP socket bound only to 127.0.0.1 and authenticated with a cryptographically random, short-lived token. Never place user input or IPTV credentials in RUN_COMMAND arguments, shell text, shared-storage files, history, or logs.
- The socket protocol is length-prefixed, size-limited, single-use, and must close on success, failure, timeout, or Activity destruction. The Python client passes payload bytes to the child process through stdin and returns stdout/stderr in the authenticated socket response.
- Bundle updates replace only tools/builtin after manifest/hash validation; never overwrite tools/user. Each built-in tool is a separate Python module; the runner discovers modules rather than hardcoding tool behavior. User additions are stored byte-for-byte as ordinary Python files under tools/user with sidecar metadata JSON. No TOOL_ID/TOOL_NAME/TOOL_DESCRIPTION/run template is required; validate syntax only. The adapter invokes any top-level run() using a compatible argument count, otherwise runs the script as a child process with stdin/stdout/stderr capture. For uploaded text files, send content only through the authenticated one-shot loopback socket; never place file contents in RUN_COMMAND arguments or shell text. The Python runner writes only temporary copies for scripts that reference sys.argv/argparse, then deletes them when the run ends. Text-oriented and legacy built-in tools receive decoded content; selected files remain unmodified.
- IPTV inputs must not be written to history, logs, status files, or persistent job files. Mask credential-bearing URL components before displaying or exporting results.
- Keep the UI direct and simple. Use short-lived worker threads for file reads and the existing socket callback for execution, with one progress indicator; do not add task dashboards, background monitoring services, or persistent job infrastructure unless the user explicitly asks for them.
- Quick Tools is not considered device-verified until loopback socket transfer, install, execution, result export, and Gradle build have been tested on the user's Termux/Android device.

## Quick Tools
- Quick Tools is an isolated Python plugin host under `app/src/main/assets/quicktools`; do not modify terminal/PTy/background bridge files while working on it.
- Offline bundle integrity is defined by `manifest.json`; every packaged Python asset must be listed with its exact SHA-256. Keep the manifest version synchronized with `QuickToolsInstaller` and `QuickToolsActivity`.
- `QuickToolsBundleArchive` explicitly enumerates bundle assets. When adding a packaged file, update both the manifest and archive asset list.
- Built-in plugins live in Termux `tools/builtin`; user plugins live in `tools/user`. Bundle updates replace only `builtin` and must preserve `user`.
- Never permit user-plugin management to overwrite/delete/disable built-in plugin files. Back up user code before replacement or deletion; validate syntax/metadata before activation.
- Plugin validation is not a sandbox. User plugin code executes with Termux user permissions; UI must warn users to run trusted code only.
- Keep M3U as the default IPTV export and preserve EXTINF attributes/directives and Arabic titles through round-trip conversion.
- Before reporting completion, run `python -m py_compile app/src/main/assets/quicktools/*.py scripts/test-quicktools.py`, `python scripts/test-quicktools.py`, then Gradle compile/build on Termux. Do not claim these passed until results are observed.

## Quick Tools plugin-defined settings
- Each plugin may declare an optional literal `TOOL_SETTINGS` list or store a settings schema in its user sidecar metadata. Supported field types: text, number, boolean, choice.
- QuickToolsActivity renders only declared fields, persists values per plugin, and sends settings inside the authenticated stdin envelope. Never pass plugin settings or input through RUN_COMMAND arguments.
- Legacy run(raw, options) plugins receive only their own settings under options["settings"]; ordinary scripts may read JSON from TERMUX_TOOLBOX_SETTINGS. No shared mode/thread/timeout/target defaults are imposed.
- Keep bundle manifest, installer and Activity version synchronized; current bundle version 7.
- Python adaptation engine: preserve the exact user-saved source and adapt only a temporary execution copy under the runner's TemporaryDirectory; remove it automatically at the end. Never pass the adapted source or user URL in RUN_COMMAND arguments, shell text, shared storage, history, or logs. Detect URL input for common URL-named constants, a single direct URL argument to common navigation/network calls, argparse URL options/positionals, sys.argv[1], and stdin/input(). Never blindly replace API/base/host/endpoint/referer constants; ambiguous scripts must receive the URL through stdin/environment and report when automatic adaptation was not possible.
- Missing Python imports may be installed only after explicit user confirmation. Install with pip --target into quick-tools/deps/<plugin_id>; do not modify Termux's global Python packages. Retry the same run automatically after successful installation while retaining its input. Preserve package-name override because import names and PyPI names can differ.
- Keep adaptation heuristic and conservative: do not claim universal compatibility. Scripts requiring unsupported native libraries, browser drivers, external binaries, credentials, or complex custom input protocols must report the blocker rather than rewrite arbitrary code.
