# Device / Model Benchmark (Phase 1 spike)

Date: 2026-12-14. Single run per prompt, so treat the numbers as indicative, not statistical.

## Environment
- Device: Samsung SM-A556E (platform `s5e8845`), Android 17 (API 37), arm64-v8a
- RAM 7.6 GB total (about 2.4 GB available before the run), 20 GB free storage
- Runtime: `com.google.ai.edge.litertlm:litertlm-android:0.20.1` (pinned). Requires Kotlin 2.4.0 metadata, so the project Kotlin was raised from 2.2.10 to 2.4.0.
- Model: `litert-community/Qwen2.5-1.5B-Instruct`, `Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm`
  - 1,597,922,856 bytes, SHA-256 `c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e` (verified in-app)
  - Licence: Apache-2.0 (Hugging Face metadata), not gated. In-app download works with no login.
- Backend: CPU only. GPU and NPU not tested.
- Sampler: topK 40, topP 0.95, temperature 0.2

## Results
| Measure | Value |
|---|---|
| Cold engine load | 6.6 s |
| Prompt 1, classify message | 6.7 s |
| Prompt 2, extract topics / key points | 15.8 s |
| Prompt 3, relevance vs interest profile | 16.4 s |
| App PSS during inference | about 2.0 GB (530 MB right after load, 117 MB before, 422 MB after release) |
| Battery / temperature | 28% before and after, 30.7 C before and after (see caveats) |
| Valid JSON | 3 of 3 |

## Output quality (the important part)
- **classify: wrong.** A `youtu.be` link was labelled `podcast_link`. It should be `video_link`.
- **extract: acceptable.** The topic and both key points are grounded in the supplied metadata, and `metadata_only` was set correctly. The topic was only the title restated.
- **relevance: wrong.** It returned score 0.0 even though the profile lists product design (0.9) and AI (0.8), and the resource is SQL for data engineers. The reason text is nonsense (it claims the metadata lacks the interest profile). It copied the enum placeholder `read|save|ignore` literally as the action, and nested `recommended_action` inside `relevance`, which breaks the schema.

Valid JSON is not the same as correct output. For this model, the schema check passed but 2 of 3 answers were semantically wrong.

## Caveats
- Single run. Latency, memory and heat were not repeated.
- Temperature and battery are unreliable here. The battery reading was taken at the start and end of a 40 s run and did not change. Whether the phone was charging was not recorded.
- Hallucination rate was not measured systematically (3 prompts only).
- The spike made no attempt to tune prompts. The relevance prompt used literal `a|b|c` enum syntax, which likely contributed to the bad action value.

## Go / no-go against the plan
- Runs reliably on device without a crash: yes.
- Responsive UI: inference ran off the main thread, and no ANR was observed.
- Loads and releases without lasting memory pressure: yes (PSS returned to about 422 MB).
- Short structured extraction is useful: partly (extract yes, classify and relevance not yet).
- No paid service needed: yes.

**Status: not a clean go.** Mechanics work, but this model's judgement quality is weak and about 2 GB of working memory plus 16 s per call is heavy for a phone with about 2.4 GB free.

## Run 2: rewritten prompts (same model, CPU, not charging)
Prompts now use concrete example JSON, closed enums (`read|save|ignore` stated as a rule, not a placeholder), a YouTube rule, and a flat relevance schema.

| Measure | Run 1 | Run 2 |
|---|---|---|
| Cold engine load | 6.6 s | 0.7 s (see note) |
| classify | 6.7 s | 7.5 s |
| extract | 15.8 s | 15.8 s |
| relevance | 16.4 s | 6.8 s |
| Peak PSS | about 2.0 GB | about 2.0 GB |
| Battery / temp | 28% to 28%, 30.7 C to 30.7 C | 27% to 26%, 30.9 C to 31.9 C (not charging) |
| Valid JSON | 3/3 | 3/3 |

Quality:
- **classify: correct now.** `video_link` for the youtu.be link, with the rule given in the prompt. The fix depends on that explicit rule, so a rule per source type is needed.
- **extract: acceptable.** One sensible topic. Key points are paraphrased from the metadata, and the third ("Design with language model capabilities in mind") is a mild inference, not a quote.
- **relevance: schema fixed, judgement still wrong.** It returned score 0.6 with the reason "Matches the entrepreneurship interest" for an SQL post for data engineers, which has no real match. The action `ignore` is plausible, but contradicts a 0.6 score. A numeric score from this model is not trustworthy.

Note on cold load: 0.7 s is not comparable with Run 1. The model file was already in the OS page cache and the engine's `cacheDir` had been populated by Run 1. A true cold start after a reboot or a long idle period was not measured.

Takeaways:
- Prompt design fixes format and enum errors, but not reasoning quality on relevance.
- The plan already says heuristics, not the LLM, should own ranking. This result supports that: use the model for classification, summaries and topic tags, and compute relevance from the interest profile in code.
- Still one run per prompt, so nothing here is statistically meaningful.

## Run 3: Gemma 3 1B IT q4 vs Qwen2.5 1.5B q8 (same prompts as Run 2, CPU, not charging, same session)
- Gemma file: `Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm`, 584,417,280 bytes, SHA-256 `1325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be` (computed locally from the user's download of the official `litert-community` repo; no published hash was available to compare). Gated under the Gemma licence, so it was downloaded manually and copied in over adb.

| Measure | Gemma 3 1B q4 | Qwen2.5 1.5B q8 |
|---|---|---|
| Model size | 584 MB | 1,598 MB |
| Engine load | 5.1 s (first load of this file) | 0.7 s (cached) |
| classify | 3.6 s | 8.1 s |
| extract | 4.4 s | 13.9 s |
| relevance | 4.0 s | 6.8 s |
| Peak PSS | about 1.1 GB | about 2.0 GB |
| Valid JSON | 2/3 | 3/3 |
| Battery / temp | 25% to 24%, 31.0 to 31.3 C | 24% to 24%, 31.3 to 31.3 C |

Quality:
- **classify:** both correct (`video_link`).
- **extract:** Gemma returned malformed JSON (a missing opening quote on `key_points`, unbalanced brackets), so it fails validation. Its content was grounded (topic plus the four points from the description). Qwen's was valid and grounded.
- **relevance:** both wrong, in different ways. Gemma gave score 0.9, "Matches product design interest", action `read`, for an SQL post for data engineers. That's the worse error, because it would push an irrelevant item to the top. Qwen gave 0.6 and `ignore` with a wrong reason. Neither can be trusted to score relevance.
- Qwen's outputs were identical to Run 2, so at temperature 0.2 it is close to deterministic. Gemma's variability across runs was not tested.

Conclusions (one run per model, so indicative only):
- Gemma 3 1B q4 is about 2-3x faster and uses about half the memory, which fits the 2.4 GB of free RAM far better.
- It needs a validate-and-repair step. 1 of 3 outputs was invalid JSON, which the plan already requires (one repair attempt, then safe failure).
- Neither model should own relevance ranking. Compute relevance in code from the interest profile and let the model classify, summarise and tag topics.
- Gemma is gated and cannot be downloaded in-app anonymously. Qwen can. Distribution of a Gemma-based app needs the Gemma terms reviewed; not done here.

Not done: a smaller (under 1 GB) ungated `.litertlm` model, repeated runs for variance, GPU, charging runs, true cold start after reboot.

## Run 4: Gemma-only app (Qwen removed, download code removed)
Same Gemma file, SHA-256 re-verified on device. Load 0.9 s (file cached), classify 4.0 s, extract 4.2 s, relevance 4.0 s, peak PSS about 1.1 GB, 24% battery before and after, 31.4 C, not charging.
- Outputs were identical to Run 3: classify correct, relevance wrong (0.9, `read`, for an SQL post), extract invalid JSON again. The invalid extract is therefore reproducible at temperature 0.2, not a one-off. The Phase 4 parser must repair or reject it.
- Result: the Gemma-only build installs, loads the model and runs all three prompts inside the app with no crash.

## Decision
Go, with conditions: Gemma 3 1B q4 is the working model; the LLM classifies, summarises and tags only; relevance is computed in code; every model output goes through a JSON validator with one repair attempt.

## Next steps (updated)
1. Try a smaller `.litertlm` model to compare speed and memory (not done).
2. Try Gemma 3 1B IT q4 (gated, manual download) for quality (not done).
3. Measure a true cold start after reboot, and repeat runs while charging.

## Original next steps (Run 1)
1. Fix the prompts: concrete example JSON instead of `a|b|c`, keep the relevance score and action separate, and retest the same three prompts.
2. Compare a smaller `.litertlm` model for speed and memory, and Gemma 3 1B IT q4 (gated, so manual download) for quality. Not done yet.
3. Run repeated trials while charging and record temperature and battery properly.
