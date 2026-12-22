# Gyan Droid Device Bridge

The first transport layer lives in `app/src/main/java/com/mobilerun/portal/gyan/bridge/PortalDeviceBridge.kt`.

## Current contract

- Connects to the Portal local WebSocket JSON-RPC endpoint (default `ws://127.0.0.1:8081/`).
- Adds the Portal token as the documented `token` query parameter.
- Correlates replies by request ID and ignores unsolicited event frames.
- Applies a bounded timeout to each request and fails pending requests on disconnect.
- Uses the existing OkHttp dependency; no Gradle dependency change is needed.

## Example

```kotlin
val bridge = PortalDeviceBridge(authToken = token)
bridge.connect().thenCompose {
    bridge.call("state", JSONObject().put("filter", true))
}.whenComplete { response, error ->
    // Update UI on the appropriate dispatcher. Redact response data in diagnostics.
}
```

## Safety boundary

This class is transport only. It intentionally does not expose a natural-language-to-action function and does not make safety decisions. The future action router must validate every method and parameter, and require explicit confirmation before high-impact operations (for example SMS, app installation, file deletion, or sharing private data).

## Integration notes

- Obtain the token only from the user's trusted Portal setup flow; do not hardcode it.
- Do not log the token, URL, screenshots, accessibility tree, SMS, contacts, or other private payloads.
- Localhost is suitable only when this code runs on the same Android device as Portal. For a separate companion app, use a supported authenticated transport and validate Android network/security constraints.
- The caller owns the bridge lifecycle and must call `close()` when the feature is shut down.
