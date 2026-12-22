# OpenAI cloud provider

`OpenAiResponsesProvider` implements the existing `AgentProvider` contract using the OpenAI Responses API (`POST https://api.openai.com/v1/responses`).

## Runtime configuration

Pass a key supplier to the provider. The key is not stored or logged by this class:

```kotlin
val cloud = OpenAiResponsesProvider(
    apiKey = { secureCredentialStore.readOpenAiKey() },
    model = "gpt-6.3-astra"
)
val engine = HybridAgentEngine(listOf(cloud, localProvider))
```

The secure credential store is an application integration point and must be backed by Android Keystore-protected storage or a trusted backend. Do not hardcode an API key in Kotlin, resources, BuildConfig, or the APK. For a public consumer app, a backend proxy is generally preferable because an API key embedded in a distributed APK can be extracted.

## Response and safety

The provider asks for a JSON action proposal, parses the Responses API output message items, and returns an `AgentPlan`. It never calls the device bridge. Every command must pass through `DeviceActionPolicy`; sensitive actions require explicit user confirmation and unknown actions are blocked.

## Limits

This is the cloud provider implementation only. It needs a valid API key, network connectivity, and a model available to that API project. A local model provider/runtime has not yet been selected or implemented; the hybrid engine can already fall through to one when supplied.
