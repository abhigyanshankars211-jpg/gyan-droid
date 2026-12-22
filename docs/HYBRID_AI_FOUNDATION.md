# Hybrid AI and action-policy foundation

## Components

- `LocalCommandInterpreter`: tiny offline allow-listed parser for explicit read-only requests.
- `HybridAgentEngine`: provider chain; a failed or unavailable cloud provider falls through to the next provider (normally on-device).
- `DeviceActionPolicy`: allow-list and risk classification before a planned command can reach `PortalDeviceBridge`.

## Provider integration

Implement `AgentProvider` for a cloud model and a local model, then construct:

```kotlin
val engine = HybridAgentEngine(listOf(cloudProvider, localProvider))
```

No API key, model endpoint, or credentials are embedded in this repository. Cloud credentials must be provisioned securely by the app and never placed in source control. The local provider can be backed by an on-device model when its runtime and model assets are selected.

## Required execution flow

1. Parse a user request locally when it matches an exact supported phrase.
2. Otherwise ask the hybrid provider chain for an `AgentPlan`.
3. Pass any proposed command through `DeviceActionPolicy.evaluate`.
4. Execute only `Allowed` commands automatically.
5. For `NeedsConfirmation`, show the exact action and parameters to the user and wait for explicit approval.
6. Reject `Blocked` commands. Never let model output call the bridge directly.

## Current limitations

This commit adds interfaces and a conservative policy foundation, not live cloud/local model clients, voice capture, or a UI. Those require model/runtime selection, secure credential provisioning, microphone UX/permissions, and device testing. The transport bridge and upstream Portal behavior remain separate.
