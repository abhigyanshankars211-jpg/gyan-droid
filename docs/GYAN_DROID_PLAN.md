# Gyan Droid — implementation foundation

Gyan Droid is an independent Android device-automation project based on the upstream DroidRun Mobilerun Portal.

## Foundation principles

- Preserve upstream accessibility, local API, WebSocket, ContentProvider, screen-capture, notification, and automation behavior while the fork is stabilized.
- Keep this project independent from Gyan Keyboard and other Android AI Agent repositories.
- Add Gyan Droid-specific AI orchestration in isolated modules; never put model-provider credentials in the Android client.
- Use a hybrid design: cloud models for capable planning, optional on-device models for offline/private fallback, and deterministic local rules for basic commands.
- Require explicit user confirmation for sensitive actions such as sending messages, deleting content, installing apps, payments, or sharing private data.
- Keep device-control transport separate from the AI planner so a model/provider outage does not disable basic local controls.
- Never expose the local Portal token in logs, analytics, screenshots, or exported diagnostics.

## Planned architecture

1. **Device bridge** — authenticated client for Portal local HTTP/WebSocket JSON-RPC APIs, with connection state, bounded timeouts, reconnect handling, and typed command results.
2. **Action policy** — allowlisted actions, parameter validation, risk classification, and confirmation gates.
3. **AI orchestration** — provider interface, cloud/local routing, structured tool calls, cancellation, and fallback.
4. **Voice interface** — speech-to-text and text-to-speech behind platform interfaces; voice is optional and must not block text control.
5. **Memory and preferences** — opt-in local preferences and task history, with clear deletion controls.
6. **Diagnostics** — redacted logs and capability checks; no secrets in crash reports.

## Delivery phases

- **Phase 0 — fork baseline:** app branding and project metadata only; preserve application ID and upstream APIs to avoid breaking existing integrations.
- **Phase 1 — build verification:** run debug build and existing tests; record baseline failures before changing behavior.
- **Phase 2 — device bridge:** typed local HTTP/WebSocket client, token handling, health checks, reconnect and timeout tests.
- **Phase 3 — safe action router:** map natural-language tool calls to validated device actions; ask confirmation for high-impact operations.
- **Phase 4 — hybrid AI:** provider abstraction, cloud/local fallback, structured output and cancellation.
- **Phase 5 — voice and polish:** voice controls, Gyan Droid UI, accessibility review, privacy review and release pipeline.

## Compatibility and release notes

- The Android namespace and application ID are intentionally unchanged in Phase 0. The ContentProvider authority and existing deep links depend on the current package identity; changing it requires a coordinated migration.
- Do not publish a release build until application ID, signing key, update feed, privacy disclosures, permissions, and upstream license obligations have been reviewed.
- This fork retains upstream source and license notices. Review the upstream license before distributing modified binaries or operating a modified network-interactive version.

## Current status

Phase 0 branding is being applied on the feature/gyan-droid-foundation branch. No device-control or AI behavior has been changed yet.
