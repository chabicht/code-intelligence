# Code Intelligence

This Eclipse plugin enhances the Java Development Tools (JDT) with AI code completion and reasoning in a chat view.

## Installation

The update site is hosted on [https://chabicht.github.io/code-intelligence/update-site/](https://chabicht.github.io/code-intelligence/update-site/).

In Eclipse, open *Help* -> *Install New Software...*.  
In the dialog, click on *Add...* and enter the new repository information. For *Location*, use the URL above.  

![Screenshot: Add Repository](images/add-repository.png)

**Make sure the "Contact all update sites" box is checked, some dependencies are hosted in the update site of your Eclipse distribution.**

# Usage

## Chat

You can open a (for now rudimentary) chat view. Go to *Window* -> *Show View* -> *Other...* and select the *Code Intelligence Chat* view.

![Screenshot: Show chat view](images/show-view-chat.png)

![Screenshot: Example of the chat view.](images/chat-view-example.png)

### Compacting a conversation

Use **Compact conversation** beside the transcript when the chat is idle. The plugin saves the original in history and opens a new chat with a continuation handoff. The chat model automatically replies to the handoff using your current system prompt. Your draft and queued attachments stay unsent. For a portable handoff, use **Edit** on the first message to correct omissions without removing later work.

The [context gauge](MODEL_DEFINITIONS.md#reading-the-context-gauge) below the input estimates how much of the chat model's context window is in use. The marker shows the automatic compaction threshold (80% by default). **Context size unknown**, shown as a hatched bar in earlier builds, means the plugin lacks a capacity estimate. Hover for details. Manual compaction still works.

Automatic compaction checks the estimate before a send and after each completed tool batch. During compaction, the gauge switches to a progress indicator. Use **Stop** to cancel. Otherwise the pending request continues once the handoff is ready.

Open **Preferences → Code Intelligence → Compaction preferences** to change defaults or test a sample. Use **Chat Settings → Compaction for this model** for a per-chat override. For local Ollama, check the running model or set the CHAT preset's `options.num_ctx`. See [capacity and model overrides](MODEL_DEFINITIONS.md#conversation-compaction) and [custom handoff prompts](PROMPT-TEMPLATES.md#compaction-prompts).

Compaction can incur additional API charges. A different summary connection receives the selected conversation content after approval. Native continuations keep a local copy of earlier messages for model switching, even after deletion of the original chat. The configured history limit applies to both chats.

### Adding context information

If you select text in a Java editor, that selection is added automatically to the context of the next chat message.  
![Screenshot: Selection as context](images/selection-as-context1.png)  
![Screenshot: Selection as context](images/selection-as-context2.png)

You also can right-click on several Java code items such as files, classes, fields, search results, etc.  
![Screenshot: Adding search results as context](images/add-context-search.png)

It's important to be careful with the amount of context you add. Depending on the model used too much information can easily overwhelm the model or become expensive in terms of API fees.

## Completion

The completion feature is integrated in the JDT completion proposal mechanism.  
So when you invoke it by e.g. pressing *Ctrl + Space*, an AI completion is triggered by default.

![Screenshot: invocation of the plugin](images/example-vanilla.png)

What also works really well is adding a `// TODO` comment above where you want an ai completion.

![Screenshot: invocation of the plugin with a TODO comment](images/example-todo-prompt.png)

# Configuration

Open the preferences: *Window* -> *Preferences* -> *Code Intelligence*.

![Screenshot: Plugin configuration page](images/preferences.png)

Here you can add connections to different API providers and configure the model you want to use for *code completion* and *chat* requests.

## Ollama connection settings

![Screenshot: Ollama configuration](images/ollama.png)

- Use *Type* Ollama.
- For the *Base URI*, use the host and port your Ollama instance is running.  
  Default is `http://localhost:11434`.
- Usually you don't need an API key.

## OpenAI connection settings

![Screenshot: OpenAI configuration](images/openai.png)

- Use *Type* OpenAI.
- For the *Base URI*, use `https://api.openai.com/v1`.
- You have to create an API key in the [OpenAI Platform settings](https://platform.openai.com/settings/organization/api-keys).  
  Note: This doesn't work with a ChatGPT subscription. You need to set up API access.  
  For a tutorial, cf. e.g. [this video on YouTube](https://www.youtube.com/watch?v=OB99E7Y1cMA).

## Groq.com connection settings

![Screenshot: Groq configuration](images/groq.png)

- Use *Type* OpenAI.
- For the *Base URI*, use `https://api.groq.com/openai/v1`.
- You have to create an API key in the [Groq playground](https://console.groq.com/keys).

## Gemini connection settings

![Screenshot: Gemini configuration](images/gemini.png)

- Use *Type* Gemini.
- For the *Base URI*, use `https://generativelanguage.googleapis.com/v1beta`.
- You have to create an API key in the [Google AI Studio settings](https://aistudio.google.com/app/apikey).  

## Anthropic connection settings

![Screenshot: Anthropic configuration](images/anthropic.png)

- Use *Type* Anthropic.
- For the *Base URI*, use `https://api.anthropic.com/v1`.
- You have to create an API key in the [Anthropic Console settings](https://console.anthropic.com/settings/keys).  
- Claude 3.x and Claude 4.0–4.5 use fixed-budget thinking. Newer and unlisted Anthropic models use adaptive thinking with the shared *Effort* selector: Model default (high), Low, Medium, High, XHigh, or Max.

## X.ai/Grok connection settings

![Screenshot: X.ai configuration](images/xai.png)

- Use *Type* X.ai.
- For the *Base URI*, use `https://api.x.ai/v1`.
- You have to create an API key in the [X.ai Console settings](https://console.x.ai/).  

## DeepSeek connection settings

![Screenshot: DeepSeek configuration](images/deepseek.png)

- Use *Type* OpenAI.
- For the *Base URI*, use `https://api.deepseek.com`.
- You have to create an API key in the [DeepSeek platform](https://platform.deepseek.com/api_keys).  

## Model selection

The model is identified by `[Connection Name]/[Model ID]`, so assuming your OpenAI connection was named *OpenAI*, to use GPT-4o-Mini, you would enter `OpenAI/gpt-4o-mini`.

Clicking on *Change...* opens a dialog where you can select a model from the enabled connections.

## Model definitions

See [Model definitions](MODEL_DEFINITIONS.md) for supported reasoning settings, how the plugin handles incompatible saved choices, and how to override definitions in Eclipse preferences.

## Custom request parameters

For provider-specific request JSON such as Ollama `num_ctx`, `top_k`, or `top_p`, see [CUSTOM_PARAMS.md](CUSTOM_PARAMS.md).

## Prompt Templates

For an intro to writing custom prompts, see [PROMPT-TEMPLATES.md](PROMPT-TEMPLATES.md).

# Customizing code completion behaviour

By default the an AI request happens when a code completion is triggered.

You can change that behaviour in the settings under *Java* -> *Editor* -> *Content Assist* -> *Advanced*.

![Screenshot: content assist configuration](images/content-assist.png)

- If *Code Intelligence* is selected in the 'default' section, it is called every time a completion is triggered.
- If *Code Intelligence* is selected in the cycling section, it is triggered when you cycle through the different proposal kinds.
