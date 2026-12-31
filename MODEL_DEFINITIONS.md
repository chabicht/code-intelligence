# Model definitions

Code Intelligence uses the selected connection and model to decide which reasoning controls to show and how to handle settings saved for another model.

Most users can keep the bundled settings. If you added a fixed effort to work around Astra errors, remove it from both the CHAT and INSTRUCT presets to let the plugin choose the effort. Keep any unrelated fields.

Jump to the [deployment examples](#deployment-examples) or the [field reference](#field-reference).

## Which setting do I need?

| Goal | Where to look |
| --- | --- |
| Choose the model for chat or completion | [Model selection](README.md#model-selection) |
| Change the reasoning effort for a chat | The chat settings dialog, when the selected model offers an effort selector |
| Send a provider option such as Ollama's `options.num_ctx` | [Custom request parameters](CUSTOM_PARAMS.md) |
| Describe a deployment's limits or correct the effort choices for a model | [Model definitions editor](#try-a-connection-override) |

## How model selection works

For a selection such as `Work/gpt-6.3-astra`, `Work` is the name you gave the connection. Its API type determines how requests are formatted. The remaining text is the model ID. A model ID can itself contain slashes. For example, `Google/models/gemini-example` refers to the model ID `models/gemini-example` on the `Google` connection.

Two connections can expose the same model ID through different APIs. A setting supported on one connection may be unavailable on the other.

## Built-in reasoning behavior

For models with an effort dropdown, choose **Model default** or any listed effort. If a saved setting or preset uses a known effort outside this list, the plugin omits the effort and lets the provider choose. Unrecognized provider-specific request strings pass through.

### OpenAI Chat Completions and Responses

For `gpt-6.3-astra` and its dated snapshots, the plugin handles saved effort choices as follows. The same compatibility checks apply to effort values in chat and instruct presets, including presets used for conversation titles.

| Selected or saved effort | Chat Completions | Responses |
| --- | --- | --- |
| Model default, no preset effort | Omit effort | Omit effort |
| None or Minimal | Omit effort | Omit effort |
| Low, Medium, High or XHigh | Keep selection | Keep selection |
| Max | Omit effort | Max |

A supported effort in a preset takes precedence over the chat selection. For example, if a Responses preset sets effort to High and the chat setting is Low, the request uses High. To let chat settings control effort again, remove the effort field from the chat preset.

The APIs encode the same choice differently. For Medium, the **request fragments** are `{"reasoning_effort":"medium"}` for Chat Completions and `{"reasoning":{"effort":"medium"}}` for Responses. These are examples of the outgoing request.

For `gpt-6-astra` and `gpt-6.2-astra`, including dated snapshots, the plugin omits None and Minimal on both APIs and removes temperature and top-p. Other effort values pass through. See the [Astra 6](https://developers.openai.com/api/docs/guides/latest-model/gpt-6-astra), [Astra 6.2](https://developers.openai.com/api/docs/guides/latest-model/gpt-6.2-astra) and [reasoning](https://developers.openai.com/api/docs/guides/reasoning) guides. Use Responses when these models need tools. The plugin keeps your chosen connection. Unknown OpenAI-compatible IDs keep all effort choices unless a rule matches.

### Other connections

| Connection | Current plugin behavior |
| --- | --- |
| Anthropic | Claude 3.x and recognized 4.0–4.5 models use a thinking budget. Other IDs use adaptive thinking with Low through Max. Opus 4.7–4.9 omit temperature, top-p and top-k in chat, completion and captions. |
| Ollama | Offers Model default, Off, Low, Medium and High. Minimal, XHigh and Max revert to Model default. For an explicit chat choice, the client checks server and model support before adding `think` when no preset supplies it. |
| Gemini | Uses a thinking budget. The client currently sends a zero budget when reasoning is disabled. |
| xAI | The chat settings dialog has no dedicated reasoning control for this API type. |

## Try a connection override

1. Open **Window → Preferences → Code Intelligence → Model definitions...** beside **Custom params...**.
2. Paste the example below. Replace `Work` with your connection's exact name. This example assumes an OpenAI Responses deployment with a 128,000-token context limit.
3. Click **OK**, then **Apply and Close** on the preference page. Cancel on the preference page discards unapplied edits.
4. Reopen chat settings and select `Work/gpt-6.3-astra`. The effort list now contains Model default, Low, Medium and High. A saved Max resolves to Model default. A second Responses connection called `Team` still offers Max.
5. To reset only these overrides, clear the editor, click **OK** and apply. **Restore Defaults** on the preference page also resets the page's other settings. Changes apply to subsequent lookups without restarting Eclipse.

![Model definitions editor with a connection-specific override](com.chabicht.code-intelligence/help/images/model-definitions.png)

```json
{
  "rules": [
    {
      "provider": "OPENAI_RESPONSES",
      "connection": "Work",
      "model": "gpt-6.3-astra",
      "reasoning": {
        "efforts": ["low", "medium", "high"]
      },
      "tokenLimits": { "contextWindow": 128000 }
    }
  ]
}
```

Definitions describe capabilities locally. Capacity settings guide conversation compaction. Ordinary response limits stay unchanged. Use [custom parameters](CUSTOM_PARAMS.md#increase-the-context-window) to configure Ollama's actual context size.

## How rules combine

Each rule requires a provider. All its selectors must match. Omitted selectors match everything, so a provider-only rule affects every connection of that type. Names and model IDs are case-sensitive. Patterns use Java regular expressions against the **whole** provider ID. Use `(?i)` for case-insensitive matching and double backslashes in JSON. A slash needs no escaping.

The plugin applies provider defaults and bundled exceptions first, then user rules. Within each layer, a connection-specific rule outranks a general one. Next, an exact model outranks a pattern, which outranks an omitted model. A domain breaks further ties. Otherwise the last matching rule wins. Each property is independent. Effort lists replace earlier lists as a unit.

For example, these rules give `Lab/org/coder-7` a 32,768-token context and an 8,192-token output limit. The connection override beats the family output limit of 4,096. On `gateway.example.org`, the client also omits the automatic output parameter and the strict flag on generated tools.

```json
{
  "rules": [
    {
      "provider": "OPENAI",
      "modelPattern": "org/coder-\\d+",
      "tokenLimits": { "contextWindow": 32768, "output": 4096 }
    },
    {
      "provider": "OPENAI",
      "connection": "Lab",
      "model": "org/coder-7",
      "tokenLimits": { "output": 8192 }
    },
    {
      "provider": "OPENAI",
      "endpointDomain": "example.org",
      "compatibility": { "outputTokenParameter": "OMIT", "emitStrictToolFlag": false }
    }
  ]
}
```

## Deployment examples

Choose `provider` from the **API type you selected in Eclipse**. A hosted model and a server on your laptop can both use `OPENAI` if they speak Chat Completions. Even a model served by Ollama uses `OPENAI` when you connect through its Chat Completions endpoint. Use `OLLAMA` for the native Ollama connection.

| Your setup | Example |
| --- | --- |
| GPT-OSS 120B and Qwen3-Coder 30B on a workstation | [Self-hosted Ollama](#self-hosted-ollama) |
| GPT-OSS 120B and DeepSeek V4 Pro with full Fireworks model paths | [Fireworks Chat Completions](#fireworks-chat-completions) |
| A local server rejects reasoning and output parameters | [Local Chat Completions server](#local-chat-completions-server) |
| A hosting service rejects sampling fields or strict tools for one model | [Hosted OpenAI-compatible API](#hosted-openai-compatible-api) |
| A company proxy hides the upstream provider's domain | [Fireworks behind a proxy](#fireworks-behind-a-proxy) |
| Chat Completions and Responses expose the same deployment name | [One alias on two OpenAI APIs](#one-alias-on-two-openai-apis) |
| A gateway hides which Claude version handles each request | [Anthropic gateway aliases](#anthropic-gateway-aliases) |
| You only want to record deployment limits | [Gemini and xAI token limits](#gemini-and-xai-token-limits) |

Each block is a complete document for **Model definitions...**. To keep existing overrides, append the objects inside the example's `rules` array to your existing array, separating objects with commas. Keep a single top-level `rules` key. Replace the example connection names and model IDs with yours. The limits and restrictions below are deployment examples. Check what your server accepts before applying them.

### Self-hosted Ollama

Suppose your native Ollama connection is named `Workstation` and serves [GPT-OSS 120B](https://ollama.com/library/gpt-oss:120b) and [Qwen3-Coder 30B](https://ollama.com/library/qwen3-coder:30b). You want three explicit thinking levels for GPT-OSS and no explicit thinking parameter for Qwen3-Coder. Your workstation runs Qwen3-Coder with a 32,768-token context.

```json
{
  "rules": [
    {
      "provider": "OLLAMA",
      "connection": "Workstation",
      "model": "gpt-oss:120b",
      "reasoning": { "efforts": ["low", "medium", "high"] }
    },
    {
      "provider": "OLLAMA",
      "connection": "Workstation",
      "model": "qwen3-coder:30b",
      "reasoning": { "efforts": [] },
      "tokenLimits": { "contextWindow": 32768 }
    }
  ]
}
```

| Select in chat settings | What to check |
| --- | --- |
| `Workstation/gpt-oss:120b` | Model default, Low, Medium and High appear. Choosing High sends `"think": "high"` when the server and model report thinking support. |
| `Workstation/qwen3-coder:30b` | Only Model default appears. The plugin leaves `think` unset. Remove any fixed `think` from the CHAT preset to see this behavior. |
| `Lab/qwen3-coder:30b` | The same tag on a second native connection retains the bundled Ollama choices. |

An empty effort list leaves the model in control. To offer an explicit Off choice on models that support it, include `"none"` in the list. Off sends `"think": false`. See [Ollama's thinking controls](https://docs.ollama.com/capabilities/thinking) for how to check a model's supported values. To set the actual context size per request, use [Ollama custom parameters](CUSTOM_PARAMS.md#increase-the-context-window).

### Fireworks Chat Completions

This example uses an **OpenAI** connection named `Fireworks` for the Fireworks Chat Completions endpoint. For [GPT-OSS 120B](https://fireworks.ai/models/fireworks/gpt-oss-120b) and [DeepSeek V4 Pro](https://fireworks.ai/models/fireworks/deepseek-v4-pro), copy the complete model path from the model picker. Remove only the leading Eclipse connection name.

| Eclipse selection | Value of `model` |
| --- | --- |
| `Fireworks/accounts/fireworks/models/gpt-oss-120b` | `accounts/fireworks/models/gpt-oss-120b` |
| `Fireworks/accounts/fireworks/models/deepseek-v4-pro` | `accounts/fireworks/models/deepseek-v4-pro` |

This example limits GPT-OSS to two explicit choices for quick and thorough runs. For DeepSeek, it records capacity alone. The token counts are example deployment settings. Check the limits for your endpoint before copying them.

```json
{
  "rules": [
    {
      "provider": "OPENAI",
      "connection": "Fireworks",
      "model": "accounts/fireworks/models/gpt-oss-120b",
      "reasoning": { "efforts": ["low", "high"] },
      "tokenLimits": { "contextWindow": 131072, "output": 16000 }
    },
    {
      "provider": "OPENAI",
      "connection": "Fireworks",
      "model": "accounts/fireworks/models/deepseek-v4-pro",
      "tokenLimits": { "contextWindow": 1000000, "output": 32000 }
    }
  ]
}
```

Select GPT-OSS and choose High. Chat Completions sends `"reasoning_effort": "high"`. Switching to DeepSeek restores the inherited OpenAI effort list. The plugin automatically omits `function.strict` from generated tools on `api.fireworks.ai` for both models. If you reach Fireworks through a corporate gateway, see [Fireworks behind a proxy](#fireworks-behind-a-proxy).

### Local Chat Completions server

Suppose you configured a local inference server at `http://127.0.0.1:8000/v1` as **OpenAI** and named the connection `Local GPU`. Its `local-coder` model rejects `reasoning_effort` and expects `max_tokens` instead of `max_completion_tokens`.

```json
{
  "rules": [
    {
      "provider": "OPENAI",
      "connection": "Local GPU",
      "model": "local-coder",
      "reasoning": { "efforts": [] },
      "compatibility": { "outputTokenParameter": "OMIT" }
    }
  ]
}
```

The effort dropdown now contains only Model default. Chat and completion skip the automatic `max_completion_tokens` field. If the server requires a cap, put `{"max_tokens": 2048}` in the appropriate **Custom params...** preset. Remove any explicit `max_completion_tokens` there too. The plugin preserves explicitly supplied caps. Presets apply to the whole connection, so use a dedicated connection if other models require different fields.

### Hosted OpenAI-compatible API

Your host routes Chat Completions through `https://eu.inference.example.com/v1`. The model picker shows `Cloud/acme/code-pro`. Only this model rejects temperature, top-p and the `strict` field on generated tools. It accepts Low and High reasoning efforts.

```json
{
  "rules": [
    {
      "provider": "OPENAI",
      "endpointDomain": "inference.example.com",
      "model": "acme/code-pro",
      "reasoning": { "efforts": ["low", "high"] },
      "sampling": { "temperature": false, "topP": false },
      "compatibility": { "emitStrictToolFlag": false }
    }
  ]
}
```

Use the full model ID after `Cloud/`, including `acme/`. The domain covers both `eu.inference.example.com` and `us.inference.example.com`. The rule removes `temperature` and `top_p` even when a preset supplies them. Other models on the host keep their own settings. To restrict the change to one account, add `"connection": "Cloud"` to the same rule.

### Fireworks behind a proxy

The bundled rule recognizes `fireworks.ai` and its subdomains. If both Fireworks and another upstream service are reached through `proxy.example.org`, the plugin sees only the proxy's host name. Target the Eclipse connection that routes to Fireworks.

```json
{
  "rules": [
    {
      "provider": "OPENAI",
      "connection": "Fireworks proxy",
      "compatibility": { "emitStrictToolFlag": false }
    }
  ]
}
```

Every model on `Fireworks proxy`, including `accounts/fireworks/models/gpt-oss-120b`, now omits `function.strict` from generated modern tool definitions. A second connection to the same proxy keeps its usual behavior. If you supply tools in a preset, edit their definitions there.

### One alias on two OpenAI APIs

Your gateway exposes `team-coder` over both APIs. Its Chat Completions route accepts Low and High, while its Responses route also accepts Max. A private alias needs its own rules because the plugin sees only the alias.

```json
{
  "rules": [
    {
      "provider": "OPENAI",
      "connection": "Chat",
      "model": "team-coder",
      "reasoning": { "efforts": ["low", "high"] }
    },
    {
      "provider": "OPENAI_RESPONSES",
      "connection": "Responses",
      "model": "team-coder",
      "reasoning": { "efforts": ["low", "high", "max"] }
    }
  ]
}
```

Choose Max on `Responses/team-coder`, then switch to `Chat/team-coder`. The selection changes to Model default. Choose High to send `"reasoning_effort": "high"` on Chat Completions. Responses encodes High as `"reasoning": {"effort": "high"}`. Remove fixed preset efforts before trying this check.

### Anthropic gateway aliases

An Anthropic Messages gateway exposes two Claude deployments as `legacy` and `current`. The first requires a manual thinking budget. The second uses adaptive thinking, supports Medium and High, and rejects sampling parameters.

```json
{
  "rules": [
    {
      "provider": "ANTHROPIC",
      "connection": "Claude gateway",
      "model": "legacy",
      "reasoning": { "mode": "TOKEN_BUDGET" }
    },
    {
      "provider": "ANTHROPIC",
      "connection": "Claude gateway",
      "model": "current",
      "reasoning": { "mode": "EFFORT", "efforts": ["medium", "high"] },
      "sampling": { "temperature": false, "topP": false, "topK": false }
    }
  ]
}
```

Selecting `Claude gateway/legacy` shows a checkbox and token budget. Enabling reasoning sends `thinking.budget_tokens`. Switching to `Claude gateway/current` shows the effort dropdown. Choosing High sends `output_config.effort` with the value `high`. The client strips all three sampling fields from chat, completion and title requests for this alias.

### Gemini and xAI token limits

You know the input ceiling on a Gemini deployment and the output ceiling on an xAI deployment. Record only the known values. Omitted limits stay inherited or unknown.

```json
{
  "rules": [
    {
      "provider": "GEMINI",
      "connection": "Google",
      "model": "models/gemini-example",
      "tokenLimits": { "input": 64000 }
    },
    {
      "provider": "XAI",
      "connection": "Research",
      "model": "grok-example",
      "tokenLimits": { "output": 4096 }
    }
  ]
}
```

For `Google/models/gemini-example`, keep the `models/` prefix in the rule. Gemini retains its budget control. `Research/grok-example` still has no reasoning control. These entries only record capacity. To change how many tokens the plugin requests, edit **Max. response tokens** in the relevant Chat or Completion section of preferences.

## Conversation compaction

Use **Compact conversation** in an idle chat to save the original and automatically resume with the chat model. Your draft and queued attachments stay unsent. If the compacted chat ends with an assistant message, the plugin adds a short request to continue. The [context gauge](#reading-the-context-gauge) below the input helps you decide when to compact.

Set defaults in **Preferences → Code Intelligence → Compaction preferences**. Model rules override individual defaults for the **source** chat. In **Chat Settings → Compaction for this model**, check a field to override it in the current conversation. Uncheck it to inherit. Switching models restores the overrides for that connection and model.

For example, to compact at 75% on one Ollama deployment, add this rule to the `rules` array. Replace the example capacity with the actual deployment limit.

```json
{
  "rules": [
    {
      "provider": "OLLAMA",
      "connection": "Local",
      "modelPattern": "qwen.*",
      "tokenLimits": { "contextWindow": 65536 },
      "compaction": {
        "automatic": true,
        "thresholdPercent": 75,
        "strategy": "PORTABLE",
        "keepRecentTurns": 1
      }
    }
  ]
}
```

The plugin uses the smaller applicable input and context limits. An output limit alone leaves capacity unknown. For Ollama, the CHAT preset's `options.num_ctx` takes precedence over the [running model's context](https://docs.ollama.com/api/ps). A lower configured ceiling still applies. A cold model may need one request before it appears. The plugin checks again after the first reply. Connections configured as OpenAI Chat Completions use model definitions for capacity even if Ollama serves the compatible endpoint. The plugin also checks Gemini and Anthropic model metadata. Bundled limits for selected [GPT-4.1](https://developers.openai.com/api/docs/models/gpt-4.1), [GPT-4o](https://developers.openai.com/api/docs/models/gpt-4o), [GPT-5](https://developers.openai.com/api/docs/models/gpt-5), [GPT-5.2](https://developers.openai.com/api/docs/models/gpt-5.2), [GPT-5.4](https://developers.openai.com/api/docs/models/gpt-5.4) and [GPT-5.5](https://developers.openai.com/api/docs/models/gpt-5.5) IDs are scoped to the OpenAI API domain. Set limits explicitly on compatible gateways.

- **Portable** asks the selected model for an editable text handoff. The default uses the current model and preserves exact evidence, constraints and unfinished work. Oversized histories are summarized chronologically in multiple requests. A custom model or prompt selects Portable in Auto mode. Select a named, enabled Compaction template applicable to the source model. A missing reference stops compaction.
- **Native** requires a supported deployment and the default model and prompt. [OpenAI Responses](https://developers.openai.com/api/docs/guides/compaction) returns an encrypted window. [Anthropic](https://platform.claude.com/docs/en/build-with-claude/compaction-on-demand) returns a signed summary. Native continuations retain a local copy of earlier content even after the source chat is deleted. Switching deployments can restore this larger history. Review the prompt before sending it to the new deployment.
- **Auto** prefers available native support and uses Portable for other models or when the native request exceeds capacity. Use `nativeSupported` only to describe a verified Responses or Anthropic endpoint. Other providers use Portable.

Compaction sends conversation content, including file context, tool arguments and results, to the summary model. It can incur charges. Check the destination before approving a different connection. To revoke approvals, use **Compaction preferences**. Set `images` to false on a text-only summary model to send image names with an omission notice.

Use **Test compaction** to preview an editable sample before sending it. Inspect the handoff for accuracy. No tools run during summarization. The sample stays out of chat history. A short sample may already be smaller than its summary.

If compaction fails, retry, stop or send once without compaction. Reduce the number of retained turns or the size of pending context if they alone fill the window. A context error or empty response offers a manual retry. An empty response can have other causes, so also check provider logs. The history size limit applies to both chats.

### Compaction output limits

For portable compaction, OpenAI Chat Completions (including vLLM), OpenAI Responses, Ollama, Gemini and xAI choose their own output limits by default. An explicit output limit in the summary connection's CHAT preset still applies. The chat view's ordinary reply limit applies again when the conversation resumes.

Anthropic requires `max_tokens` for both portable and native compaction. The plugin uses an explicit CHAT preset value when present. Otherwise it requests 16,384 tokens or the model's `tokenLimits.output` if smaller.

The plugin reserves space for summaries when splitting long histories. It checks that the resulting continuation fits the known context window and reduces the estimated size before saving it.

If the provider reports `finish_reason = length`, it stopped generating the handoff at a token limit. The error shows the summary model, the requested output limit when set and available usage counts. Reasoning can consume output tokens. Try a more concise compaction prompt or another summary model.

### Reading the context gauge

The gauge estimates how much of the **chat model's** context window the next request will use, even when a different model generates the handoff. The estimate includes the conversation, draft, attached context, images, tool definitions, calls and results. Actual token counts can differ. Leave room for the reply.

Hover over **Context** or the bar to see where the capacity came from, the configured threshold and whether automatic compaction is enabled.

| What you see | What it means |
| --- | --- |
| **Checking context size…** | The plugin is looking up the model's capacity. |
| **Context size unknown** or a diagonally hatched bar in earlier builds | The plugin cannot calculate a fill percentage. The conversation could still have room. Automatic compaction is unavailable, and you can still compact manually. |
| Vertical marker | The configured threshold, 80% by default. The marker remains visible when automatic compaction is off. |
| Green | Estimated usage is below the threshold and below 95%. |
| Yellow | Estimated usage has reached the threshold but is still below 95%. |
| Red | Estimated usage is at least 95%, regardless of the threshold. |
| **Compacting…** and an animated bar | The plugin is preparing the handoff or summarizing a part of the conversation. **Stop** cancels the operation. |

Typing can move the gauge past the marker. With automatic compaction enabled, the plugin checks the threshold just before sending a message and after each completed tool batch. If the estimate meets or exceeds the threshold, it compacts first, then resumes the pending request.

#### If Ollama shows an unknown context size

1. Hover over **Context size unknown** to check the connection, model and reason.
2. For an **Ollama** connection, send a short message to load the model. The plugin checks the running model again after the first reply. If `/api/ps` is unavailable or omits `context_length`, set `options.num_ctx` in the [CHAT preset](CUSTOM_PARAMS.md#increase-the-context-window) to request a specific window.
3. For an **OpenAI Chat Completions** connection to Ollama, the plugin does not query `/api/ps`. Set `tokenLimits.contextWindow` in [Model definitions](#try-a-connection-override) to match the deployed window. This tells the gauge which limit to use without changing the server configuration.

### Ollama with Qwen 4 for chat and Granite 4.2 for compaction

Select `Local/qwen4` as your chat model. This rule sends the conversation to `granite4.2:3b` on the same Ollama connection to generate the handoff. Qwen 4 then continues the chat with its usual reasoning settings.

```json
{
  "rules": [
    {
      "provider": "OLLAMA",
      "connection": "Local",
      "model": "qwen4",
      "compaction": {
        "strategy": "PORTABLE",
        "model": "Local/granite4.2:3b"
      }
    }
  ]
}
```

Use the exact model tags shown in Eclipse. If Qwen appears as `qwen4:latest`, change the outer `model` selector to `qwen4:latest`. Keep `compaction.model` set to `Local/granite4.2:3b`. If your connection has a different name, replace `Local` in both fields.

The plugin sends `"think": false` automatically on Ollama compaction requests.

## Field reference

Use a JSON object containing a `rules` array. An empty array or blank editor resets the user layer. There is no version field. Unknown fields, explicit nulls and incorrect types are invalid. All rule fields except `provider` are optional.

| Field | Type and meaning |
| --- | --- |
| `provider` | String enum, one of `OPENAI`, `OPENAI_RESPONSES`, `ANTHROPIC`, `OLLAMA`, `GEMINI`, `XAI` |
| `connection` | Nonempty string with the connection name |
| `model` / `modelPattern` | Nonempty exact model ID or regular expression. Choose at most one |
| `endpointDomain` | Host name string, matched case-insensitively against the host or its subdomains. Omit scheme, port and path |
| `reasoning.mode` | String enum. OpenAI APIs use `EFFORT`, Anthropic accepts `EFFORT` or `TOKEN_BUDGET`, Ollama uses `OLLAMA_EFFORT`, Gemini uses `TOKEN_BUDGET` and xAI uses `NONE` |
| `reasoning.efforts` | Ordered array of unique strings for effort controls. Choose from `none`, `minimal`, `low`, `medium`, `high`, `xhigh`, `max`. Model default is always added first. An empty list leaves only Model default. Ollama accepts only `none`, `low`, `medium`, `high` |
| `sampling.temperature`, `sampling.topP`, `sampling.topK` | Booleans for both OpenAI APIs and Anthropic. Default true permits the field. False removes `temperature`, `top_p` or `top_k` after presets and defaults |
| `compatibility.outputTokenParameter` | Chat Completions only. String `DEFAULT` or `OMIT`. The latter skips automatic `max_completion_tokens` for chat and completion, preserving explicit presets. Built in for IDs containing `mistral` in any case |
| `compatibility.emitStrictToolFlag` | Chat Completions only. Boolean, default true. False removes `function.strict` on generated modern tools. Built in for `fireworks.ai` and its subdomains. User-supplied tools and legacy format stay unchanged |
| `tokenLimits.contextWindow`, `tokenLimits.input`, `tokenLimits.output` | Positive integers up to 2,147,483,647 tokens for combined capacity, input and output respectively. Omission inherits the previous value or leaves it unknown |
| `compaction.automatic`, `compaction.thresholdPercent` | Boolean and integer from 1 through 100. Defaults are true and 80 |
| `compaction.strategy` | `AUTO`, `PORTABLE` or `NATIVE` |
| `compaction.model`, `compaction.prompt` | Summary model in `connection/model` form and enabled Compaction template name |
| `compaction.keepRecentTurns` | Nonnegative integer, default 0. The active request and latest tool batch are protected separately |
| `compaction.nativeSupported`, `compaction.images` | Boolean capability overrides for native compaction and portable image input |

## Troubleshooting

- **Effort changes after switching models.** Check whether the new model offers the previous effort. Unsupported choices revert to Model default.
- **Chat ignores the selected effort.** Check the connection's `CHAT` preset for a fixed effort. Completion and conversation titles use `INSTRUCT` separately.
- **A provider rejects a parameter.** Check the connection's API type and the corresponding preset. Chat Completions and Responses use different field names even for the same model ID.
- **Ollama omits thinking.** Check the selected effort, the preset's `think` value and whether the server reports thinking support for that model.
- **OK is disabled.** Correct the reported field. For example, `rules[0].provider` refers to the first rule. Check spelling, quotes and pattern escaping.
- **Overrides appear stale.** Apply preferences and reopen chat settings. Verify the connection name, API, provider ID, domain and overlapping selectors. A renamed connection needs an updated rule.
- **Stored JSON is damaged.** The Eclipse Error Log records the problem and the plugin uses bundled defaults. Open the editor to fix or clear the stored text.

## Adding a bundled rule

Start with a failing test for the affected API, an adjacent model that should stay unchanged and a captured outgoing request where relevant. Edit [model-definitions.json](com.chabicht.code-intelligence/src/com/chabicht/code_intelligence/apiclient/model-definitions.json) and rerun `./mvn.sh -q verify`. Keep wire formats and runtime probes in the clients. Update this guide and the example assertions in [ModelDefinitionsTest](com.chabicht.code-intelligence.tests/src/com/chabicht/code_intelligence/apiclient/ModelDefinitionsTest.java).

### Updating Eclipse help

The **?** button in the Model definitions dialog opens Eclipse context help. The plug-in includes the HTML pages and screenshots so Eclipse PDE exports work offline without a Maven build.

After editing this guide, [Custom request parameters](CUSTOM_PARAMS.md) or the [Model selection](README.md#model-selection) section, run `GenerateHelp` as a Java application in the Eclipse test project. You can also run it from the repository root with JDK 17 or later.

```sh
java -cp 'com.chabicht.code-intelligence/lib/*' com.chabicht.code-intelligence.tests/src/com/chabicht/codeintelligence/preferences/GenerateHelp.java
```

Refresh the plug-in project in Eclipse before exporting. Commit both Markdown changes and regenerated pages under [help/](com.chabicht.code-intelligence/help/). Update [contexts.xml](com.chabicht.code-intelligence/help/contexts.xml) when changing the related topics. `ModelDefinitionsHelpTest` checks for stale pages and broken local links.
