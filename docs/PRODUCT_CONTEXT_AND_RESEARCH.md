# Product Context & Research --- Personal AI Learning Assistant

**Purpose:** Persistent product memory for Claude Code and future
project decisions\
**Status:** Agreed direction and research snapshot\
**Last researched:** 13 December 2026

------------------------------------------------------------------------

## 1. Product in one paragraph

We are exploring a personal AI learning assistant for Android. The user
deliberately shares messages, links, articles, videos, podcasts, or
other supported resources into their own app. The app saves the content
locally, optionally enriches it with publicly available metadata, and
later uses an on-device language model to classify it, explain its
relevance, suggest whether it deserves attention, and help turn it into
learning actions. It should learn the user's interests gradually through
explicit feedback and learning history. It should be private,
lightweight, free to operate without paid services, and independent of a
laptop.

## 2. User and working context

-   User is a UX/Product Designer with a strong interest in product
    design, AI, technology, learning and entrepreneurship.
-   User is planning and validating the product, not asking for a
    premature full implementation.
-   User wants to use Android Studio and Claude Code to build the
    Android application.
-   The intended primary device is the user's Android phone. The session
    device metadata suggests Samsung Galaxy A55 5G / SM-A556E, but
    Claude Code must verify exact device model, RAM, Android version and
    available storage on the actual phone before choosing a model.
-   User is cost-sensitive and explicitly wants the core product to be
    entirely free: no paid API, paid automation, paid backend, or
    required subscriptions.
-   Supabase is not wanted. The user's existing Supabase account is
    already occupied/full.
-   User prefers a practical, low-maintenance system rather than a
    complex integration stack.

## 3. The problem the product solves

People collect useful information from many channels: - WhatsApp
messages and shared links - Articles and newsletters - YouTube links -
Podcast links - PDFs and other documents - Browser content and other
apps

The issue is not simply saving links. It is deciding: - Which
information is worth attention? - What is relevant to current interests
and goals? - What should be learned today? - What should be postponed or
ignored? - What did I consume, understand, and apply?

The product should reduce information overload and convert selected
information into useful learning, not create an endless backlog.

## 4. Core product loop

**Share → Understand → Recommend → Assign → Learn → Reflect → Improve**

1.  User deliberately shares content to the app.
2.  App saves it immediately.
3.  Metadata enrichment and AI analysis happen later when conditions are
    suitable.
4.  AI explains relevance and proposes a next action.
5.  User chooses whether to learn it now, save it for later, dismiss it,
    or ignore it.
6.  User can discuss the saved resource with local AI.
7.  User can capture key takeaways and record whether they applied the
    learning.
8.  Interest profile gradually adapts.

## 5. Decisions explicitly made

### 5.1 Phone-only local AI

-   The application should run on the Android phone.
-   It must not depend on a laptop or desktop computer being on.
-   Desktop Ollama is not the target runtime.
-   Use an Android-compatible local inference runtime.

### 5.2 No third-party service dependency

Do not make the core product depend on: - Raindrop.io - Google Tasks -
Inoreader - Readwise - Supabase - Firebase - n8n - WhatsApp Business
API - Paid LLM APIs or paid scraping APIs

These products were considered as possible shortcuts in earlier
exploration, but the chosen direction is a self-contained Android app.

### 5.3 Intentional sharing only

-   User selects content and shares it to the app.
-   No personal WhatsApp account connection.
-   No reading WhatsApp private chats.
-   No notification listener.
-   No background chat monitoring.
-   No clipboard surveillance.
-   No automatic import of chat history.
-   The app should only process content Android passes to it through the
    explicit share action or a user-selected import.

### 5.4 Deferred processing

-   The app does not need to respond immediately after a share.
-   Save first, process later.
-   Processing can run opportunistically when Android considers
    conditions suitable.
-   No always-on service.
-   No continuous polling.
-   No need to analyse every item as soon as it arrives.
-   The user can manually request "Analyse now" when desired.
-   Background scheduling is best-effort; Android may defer it.

### 5.5 Lightweight and selective

-   Keep inference short and infrequent.
-   Process small batches, initially one item per worker execution.
-   Load the model only when needed, release it when idle.
-   Do not analyse every saved resource if there is not enough useful
    information.
-   Generate only a small number of recommendations, not an endless
    feed.
-   Avoid adding embeddings or large models until benchmarks justify
    them.

### 5.6 Podcast/video boundary

The user explicitly does **not** want offline podcast or video
understanding. - No audio/video download. - No transcription. - No media
summarisation. - No visual video understanding. - Only inspect the
shared URL, title, description, creator/publisher, published date,
thumbnail URL and other accessible metadata. - If metadata is all that
is available, say the recommendation is metadata-only. - Do not claim to
know the episode's actual content.

### 5.7 Local memory

The LLM itself does not automatically remember everything. The
application must persist: - Shared resources - Metadata and extracted
text - AI summaries and topic labels - User interests and goals -
Feedback - Learning tasks and status - Conversation history - Takeaways
and application notes

Use local database and retrieval to bring relevant context into prompts.
Do not fine-tune the model for MVP.

## 6. Product principles

1.  **Save now, analyse later.**
2.  **Private by default.**
3.  **User-selected content only.**
4.  **AI suggests; user decides.**
5.  **Recommendations should be few and useful.**
6.  **Metadata is not the same as content understanding.**
7.  **Do not turn every saved resource into a task.**
8.  **Distinguish consumed, understood and applied.**
9.  **Graceful degradation:** the inbox and library remain useful
    without an installed model or internet.
10. **No paid infrastructure required for the core loop.**

## 7. Research findings and technical rationale

### 7.1 LiteRT-LM for Android

Google provides LiteRT-LM with an Android/Kotlin API for running local
language models. The official documentation describes: - Android/JVM
Kotlin API - CPU and GPU backends - NPU options on supported
configurations - Local model files (LiteRT model package format) -
Engine and Conversation APIs - Asynchronous/streaming message
generation - Model initialisation that should happen off the main/UI
thread

This is a better fit for the selected Android-only direction than
attempting to install desktop Ollama on Android.

Official sources: - Android guide:
https://developers.google.com/edge/litert-lm/android - Overview:
https://developers.google.com/edge/litert-lm/overview - Runtime
repository: https://github.com/google-ai-edge/LiteRT-LM - Google AI Edge
samples: https://github.com/google-ai-edge/litert-samples

Important implementation caution: - Pin a tested version; do not commit
`latest.release`. - Check Kotlin compiler metadata compatibility. -
Model artefacts are often hundreds of MB or more and should not be
bundled into the APK. - Verify each model's licence separately. -
CPU/GPU/NPU availability and performance depend on actual device and
runtime. - Do not assume the Samsung Exynos device has a supported NPU
backend merely because LiteRT-LM supports NPU on some devices.

### 7.2 Candidate model strategy

Start by benchmarking a small text-only instruction model in the
approximate 0.5B--1B parameter range. A LiteRT-compatible Gemma 3 1B IT
artefact is one candidate to investigate, not a final commitment.

Why small: - The task is mostly short text classification, metadata
analysis, summary and recommendation. - A large model would add storage,
RAM, latency, heat and battery costs. - The product does not need image,
audio or video understanding.

Choose the smallest model that passes real-device quality and
performance tests. Record model name, exact artifact/version, source,
licence, checksum, file size, cold start, inference latency and memory.

### 7.3 Room / SQLite

Android recommends Room as an abstraction over SQLite for non-trivial
structured local persistence. It provides compile-time query checks and
migration support. This is suitable for resources, interests,
recommendations, tasks and chat history.

Official source: -
https://developer.android.com/training/data-storage/room

### 7.4 WorkManager and Android background constraints

WorkManager is the recommended mechanism for persistent, deferrable
background work. It supports constraints such as: - Battery not low -
Storage not low - Charging - Network availability - Device idle where
supported by the selected API

Important limitations: - WorkManager does not promise an exact execution
time. - Periodic work can be delayed or skipped if constraints are not
met. - Android and device manufacturers may further restrict background
execution. - Force-stop prevents normal background work until the user
launches the app again. - A foreground service is not appropriate for
ordinary low-priority recommendation work because it is visible and
subject to restrictions.

Official sources: - Define work and constraints:
https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work -
Background restrictions:
https://developer.android.com/develop/background-work/background-tasks/bg-work-restrictions -
Background work overview:
https://developer.android.com/develop/background-work/background-tasks

Recommended policy: - Save share payload immediately to Room. - Enqueue
unique one-time work. - Defer while battery is low or storage is low. -
Offer a "process only while charging" option. - Process one resource per
execution initially. - Keep a persistent pending queue. - No polling
loop, no permanent service, no exact-time promise.

### 7.5 Android share receiver

Android supports receiving shared content via `ACTION_SEND` and the
Android Sharesheet. Implement a dedicated share receiver for text and
URLs. It should save the payload quickly and finish; it should not load
the LLM in the activity.

Official source: -
https://developer.android.com/develop/ui/compose/sharing/receive

### 7.6 Metadata fetching

No external metadata API is required for the first version. When
internet is available, the app can make a best-effort direct HTTP
request to a public page and parse ordinary HTML fields: - Title - Meta
description - Open Graph title/description/site name/image - Article
publication date - Twitter card title/description - JSON-LD where easily
available

Limits: - Some sites block requests. - Some sites require login or
cookies. - Some pages render content with JavaScript. - Some links are
paywalled. - Metadata can be missing or misleading. - A link does not
guarantee full article text is accessible.

The app should save the URL even if enrichment fails. Do not use a paid
scraping API or send the URL/content to a third party.

### 7.7 Embeddings and RAG

Persistent "memory" is application functionality, not automatic model
learning. A local retrieval system is needed: - Store resources and AI
output in Room. - Search relevant resources. - Add only a few relevant
snippets to the local LLM context. - Keep source links/resource IDs in
assistant answers.

MVP should begin with indexed/FTS keyword search. Add a separate local
embedding model only after measuring the limitations of keyword search.
This avoids a second model and extra memory use too early.

### 7.8 Open source and free operation

The core architecture can avoid paid services: - Android Studio /
Kotlin - Jetpack Compose - Room - WorkManager - LiteRT-LM - Local
model - Local storage

However: - Model licences differ. - Model downloads use internet and
storage. - Public page access is not guaranteed. - The user still
supplies the device and data connection. - "Free" means no mandatory
paid service/API/backend in the core design.

## 8. Competitor and alternative-tool exploration

Earlier exploration included: - Raindrop.io: good bookmark inbox, but
does not provide the full personalised learning workflow. - Google
Tasks: useful task list, but not an AI knowledge assistant. - Inoreader:
RSS/news reader; API availability can depend on paid plan. - Readwise
Reader: strong reading and review workflow, but paid. - wallabag:
self-hostable read-it-later, not a complete proactive learning
assistant. - Dotstell: open-source knowledge/task direction worth
examining, but not yet validated as a complete substitute for this exact
workflow.

These were considered as possible building blocks, but the user prefers
a self-contained local Android application. Do not reintroduce them as
required dependencies without explicit reconsideration.

## 9. MVP scope

### Must have

-   Android share receiver for text and URLs.
-   Immediate local save.
-   Inbox with pending/analysed/failed states.
-   Optional URL metadata enrichment.
-   LiteRT-LM local model integration.
-   Structured classification and relevance explanation.
-   WorkManager deferred queue.
-   Local Room database.
-   User-controlled interests and feedback.
-   Basic Today recommendation list.
-   Local search/chat over saved resources.
-   Manual "Analyse now" and pause processing.
-   Delete/export controls.

### Should have later

-   Local semantic embeddings.
-   More sophisticated topic graph.
-   Daily learning planner.
-   Reflection and application tracking.
-   Import selected PDFs/text files.
-   Recommendation diversity and time budgeting.

### Explicitly not now

-   Cloud sync.
-   Accounts and authentication.
-   WhatsApp Business bot.
-   Audio/video download or transcription.
-   Automated email/newsletter scanning.
-   Social network integrations.
-   Paid APIs.
-   Desktop companion server.
-   Multi-user product features.

## 10. Key risks and mitigations

  -----------------------------------------------------------------------
  Risk                                Mitigation
  ----------------------------------- -----------------------------------
  Local model too slow                Benchmark first; test smaller
                                      model; cap context/output

  RAM/thermal pressure                One inference at a time; load on
                                      demand; close engine; batch size 1

  Background work delayed             Persist queue in Room; show pending
                                      state; manual run

  OEM battery limits                  Test on actual Samsung device;
                                      explain optional battery settings
                                      only if necessary

  URL inaccessible                    Preserve URL; metadata-only/failed
                                      status; never invent summary

  LLM hallucination                   Structured output, source basis,
                                      uncertainty, bounded context

  Prompt injection in shared content  Treat resource text as untrusted
                                      data

  Model licence mismatch              Verify model card/licence before
                                      selecting and distributing

  Embeddings too heavy                Start with FTS; add embeddings only
                                      after evidence

  User overwhelmed by recommendations Limit to 1--3 recommendations and
                                      allow dismiss/snooze
  -----------------------------------------------------------------------

## 11. Open questions to validate during implementation

1.  Exact Android device model, RAM, Android version and free storage.
2.  Which current LiteRT-LM artifact and model combination works best on
    the target device.
3.  Whether CPU or GPU is more stable and efficient on the target
    chipset.
4.  Actual cold start, inference latency, peak memory and thermal
    behaviour.
5.  Which page metadata is reliably available from the user's common
    sources.
6.  How much content should be retained for privacy/storage balance.
7.  Whether FTS search is sufficient before embeddings.
8.  Whether Samsung background restrictions require user guidance.

Do not treat unknowns as settled facts.

## 12. First implementation milestone

Use Android Studio and Claude Code to complete only: -
Repository/project audit. - Device specification verification. -
LiteRT-LM dependency/version check. - Model licence and artifact
verification. - Minimal local model download and inference proof of
concept. - Three structured test prompts: message classification,
metadata analysis, relevance recommendation. - Device benchmark report.

Do not build all screens and product features before the model
feasibility spike passes.

## 13. Reference links

### Google AI Edge / local model runtime

-   https://developers.google.com/edge/litert-lm/android
-   https://developers.google.com/edge/litert-lm/overview
-   https://github.com/google-ai-edge/LiteRT-LM
-   https://github.com/google-ai-edge/litert-samples
-   https://huggingface.co/litert-community

### Android platform

-   https://developer.android.com/develop/ui/compose/sharing/receive
-   https://developer.android.com/training/data-storage/room
-   https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work
-   https://developer.android.com/develop/background-work/background-tasks/bg-work-restrictions
-   https://developer.android.com/develop/background-work/background-tasks

------------------------------------------------------------------------

## 14. Instructions to Claude Code

Treat this document as the product source of truth. If implementation
details conflict with these product decisions, stop and explain the
conflict before changing direction.

Read `ANDROID_AI_LEARNING_ASSISTANT_IMPLEMENTATION_PLAN.md` for
implementation detail.

The first task is a feasibility spike, not a full app. Do not add paid
APIs, cloud backends, external content managers, WhatsApp account
integrations, or media understanding. Keep all core user data and
inference on the Android device.
