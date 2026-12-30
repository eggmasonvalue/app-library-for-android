# Cloud vs. Local Decision Model Benchmark (Pixel 10, 2026-12-30)

Comparison of **Cloud `gemini-decision-2`** against **on-device ML Kit Decision Making (`com.google.mlkit:genai-decision:1.0.0-alpha1`)** running the full `runFullSort` + `Synthesizer` pipeline over all 226 installed launcher apps on a Pixel 10 (Android 17).

## Executive Summary

ML Kit's alpha Decisions API (`com.google.mlkit:genai-decision:1.0.0-alpha1`) is pre-available (`ModelReleaseStage.STABLE` → `FeatureStatus.AVAILABLE`) on Pixel 10 (Android 17, AICore `26.11.12.6`), requiring 0 bytes download and ~60 ms warmup.

As a drop-in replacement for Cloud `gemini-decision-2` in the existing 2-stage ontology sort, however, it is **2.1×–2.2× slower (352–369 s vs. 165 s)** and shows **severe out-of-the-box quality collapse (15.3%–17.6% exact folder agreement; 61.5%–68.6% dumped into `Other`)** due to two empirically isolated limitations:

1. **Positional attention decay on `BooleanQuestion` (`domainFits`) over the 8 KB `domains` JSON:** `domainFits` averages `0.654` for Domain #1 (`finance`) but drops to `0.074–0.141` for Domains #7–#15 (`camera` and `device_setup` hit **100% `< 0.30` rejection**), sending 155/226 apps to `Other` even when `ChoiceQuestion` is 95–99% confident.
2. **Multi-app batching breaks down:** `batch=8` (`q=16`, 10.9 KB state) exceeds AICore's 32,768-token KV-cache limit (`COMPUTE_ERROR`), while `batch=4` exhibits a severe U-shaped array-indexing collapse (`apps[0]` **80.4%** vs. `apps[1]` **38.2%**, `apps[2]` **32.1%**, `apps[3]` **67.3%**). Running `batch=1` is faster than `batch=4` (351.6 s vs. 369.3 s) and lifts raw Stage-1 `ChoiceQuestion` top-1 domain agreement from **54.5% → 74.3%** (top-2: **86.9%**) and Stage-2 leaf agreement to **84.6%** — still well behind `gemini-decision-2`, especially on regional finance/telecom/food apps and WebAPKs (40.0% Stage-1 agreement).

**Conclusion:** Keep `gemini-decision-2` for full and incremental sorting. On-device `genai-decision` is currently best suited to tiny, short-context foreground checks (~110–310 ms), not multi-KB taxonomy classification over 226 apps.

## Environment & Methodology

- **Device:** Pixel 10 (`frankel`), Android 17, AICore `26.11.12.6.thirdpartyexperimental.ffdf_aicore_20261112.00_RC06` (`versionCode=565355`).
- **Local artifact:** `com.google.mlkit:genai-decision:1.0.0-alpha1` (`ModelReleaseStage.STABLE` = `FeatureStatus.AVAILABLE`; `PREVIEW` = `UNAVAILABLE`).
- **Observed local API limits:** `ChoiceQuestion.MAX_OPTIONS = 26` (vs. Cloud 255), `ScoreQuestion.MAX_LEVELS = 10`, AICore `global_context_size = 32768`, foreground-only (`BACKGROUND_USE_BLOCKED = 30`).
- **Cloud baseline:** Saved `gemini-decision-2` `sort_trace.json` (`165.1 s`, `165,196` input tokens, `0` `Other`) and `library.json` (226 apps, 26 folders) using the same `ontology.json` (v2, 15 domains / 31 leaves, `minSplitSize = 5`, `minFolderSize = 3`).
- **Isolation:** Local runs executed inside an isolated side-by-side benchmark build (`dev.eggmasonvalue.applibrary.bench`), uninstalled after data collection; the production app's `library.json` was untouched.

## Speed, Latency & Batch Scaling

### Probes (Stage-1 Shaped Requests, 8.1–10.9 KB State)

| Probe | Questions | State Chars | Result | Wall Latency | ms / app |
| --- | ---: | ---: | --- | ---: | ---: |
| Warmup (`warmup()`) | — | — | OK | 62 ms | — |
| Sanity (1 Boolean) | 1 | 17 | OK (`P=0.915`) | 278 ms | — |
| Stage-1 `batch=1` | 2 | 8,134 | OK | 1,321 ms | 1,321 ms |
| Stage-1 `batch=4` | 8 | 9,115 | OK | 4,505 ms | 1,126 ms |
| Stage-1 `batch=8` | 16 | 10,876 | Failed (`GenAiException code=5`, AICore `COMPUTE_ERROR`) | ~8,530 ms | — |

### Full 226-App Sort Comparison (`runFullSort` + `Synthesizer`)

| Metric | Cloud `gemini-decision-2` (b=12) | Local ML Kit (`batch=4`) | Local ML Kit (`batch=1`) |
| --- | ---: | ---: | ---: |
| **Total Sort Wall-Clock** | **165.1 s** | 369.3 s (2.24×) | **351.6 s** (2.13×) |
| Download / Warmup | N/A | 0 B / 62 ms | 0 B / 57 ms |
| Stage 1 Latency (Calls) | included (165K tot tokens) | 290.4 s (57 calls) | 320.3 s (226 calls) |
| Stage 1 Per-Batch p50 / max | — | 5,026 / 6,378 ms | 1,439 / 1,689 ms |
| Stage 2 Latency (Calls) | included | 78.8 s (42 calls) | **31.2 s** (101 calls) |
| Stage 2 Per-Batch p50 / max | — | 1,951 / 2,402 ms | 308 / 363 ms |
| Battery Temp (Before → After) | — | 38.7°C → 44.6°C | 44.9°C → 46.2°C |
| Thermal Throttling (early → late S1) | — | +24% | +26% |

`batch=1` finished 17.7 s faster than `batch=4` because Stage 1 barely amortizes prefill across stacked questions (`1,126` vs. `1,321 ms/app`), while `batch=1`'s higher `Choice` confidence triggered fewer Stage-2 runner-ups and ran Stage 2 at `308 ms/call`.

## Agreement, Calibration & Failure Modes

### Overall Metrics (`n = 222` Trace-Matched / `226` Library Apps)

| Metric | Cloud (`gemini-decision-2`) | Local (`batch=4`) | Local (`batch=1`) |
| --- | ---: | ---: | ---: |
| **Exact Final Folder Agreement** | baseline | 15.3% (34/222) | 17.6% (39/222) |
| **Final Domain Agreement** | baseline | 23.4% (52/222) | 28.4% (63/222) |
| **`Other` / Out-of-Ontology Rate** | **0.0%** (0/225) | 61.5% (139/226) | 68.6% (155/226) |
| **Folder Count** | **26** | 17 | 15 |
| `domainFits` Mean / Median | 0.973 / 0.991 | 0.308 / 0.269 | 0.265 / 0.133 |
| **Raw Stage-1 Top-1 Domain Choice Agreement** *(ignoring `fits` gate)* | baseline | 54.5% (121/222) | **74.3%** (165/222) |
| **Raw Stage-1 Top-2 Domain Choice Agreement** | baseline | 67.6% (150/222) | **86.9%** (193/222) |
| **Among Local non-`Other` apps:** Final Domain / Exact Folder | — | 60.5% / 39.5% (n=86) | **90.0%** / 55.7% (n=70) |
| **Stage-2 Top-1 Leaf Agreement** *(same multi-leaf domain)* | — | — | **84.6%** (44/52) |
| **WebAPKs (n=20) Stage-1 Top-1 / Final Folder** | baseline | — | 40.0% / 10.0% |

### Positional Attention Decay on `BooleanQuestion` (`domainFits`, `batch=1`)

Ordered as domains appear inside the 8,007-char `state.domains` JSON:

| # | Domain | Cloud n | Local `b1` n | Raw S1 Recall | Local Mean `domainFits` | Rejected `< 0.30` |
| ---: | --- | ---: | ---: | ---: | ---: | ---: |
| 1 | `finance` | 36 | 31 | 72.2% | **0.654** | 12.9% |
| 2 | `communication` | 16 | 15 | 62.5% | 0.438 | 33.3% |
| 3 | `social` | 5 | 6 | 60.0% | 0.390 | 33.3% |
| 4 | `careers` | 3 | 3 | 100.0% | 0.592 | 0.0% |
| 5 | `shopping_food` | 17 | 13 | 70.6% | 0.360 | 46.2% |
| 6 | `travel_maps` | 7 | 8 | 85.7% | 0.476 | 25.0% |
| 7 | `media_entertainment` | 19 | 17 | 68.4% | 0.141 | 88.2% |
| 8 | `news_reading` | 7 | 12 | 85.7% | 0.246 | 75.0% |
| 9 | `games_domain` | 5 | 6 | 80.0% | 0.161 | 66.7% |
| 10 | `camera` | 8 | 10 | 87.5% | **0.086** | **100.0%** |
| 11 | `productivity` | 18 | 13 | 72.2% | 0.140 | 92.3% |
| 12 | `ai_developer` | 19 | 13 | 52.6% | 0.132 | 92.3% |
| 13 | `health_fitness` | 8 | 10 | 100.0% | 0.303 | 60.0% |
| 14 | `security_id` | 11 | 12 | 90.9% | 0.160 | 91.7% |
| 15 | `device_setup` | 43 | 53 | 79.1% | **0.074** | **100.0%** |

`ChoiceQuestion` repeats all 15 option labels inside the question and achieves 79–100% recall even on domains #10–#15, whereas `BooleanQuestion` (`"Does apps[0] fit any domain defined in domains?"`) loses attention past domain #6 and drops to `0.02–0.16`.

### Multi-App Array Indexing Collapse (`batch=4`)

| Position | Apps | Raw Stage-1 Top-1 Match | Mean `P(D)` |
| --- | ---: | ---: | ---: |
| `apps[0]` | 56 | **80.4%** (45/56) | 0.750 |
| `apps[1]` | 55 | **38.2%** (21/55) | 0.629 |
| `apps[2]` | 56 | **32.1%** (18/56) | 0.605 |
| `apps[3]` | 55 | **67.3%** (37/55) | 0.621 |

## Selected Disagreements (`batch=1` vs. Cloud)

| App | Cloud (`gemini-decision-2`) | Local `b1` Raw Top Choice (`P`, `fits`) | Local `b1` Final | Winner |
| --- | --- | --- | --- | --- |
| **CDSL** (Indian depository) | Investing & Markets (`0.98`) | `communication` (`0.49`, `0.29`) | Other | **Cloud** |
| **Kuvera** (Indian mutual funds) | Investing & Markets (`0.99`) | `communication` (`0.56`, `0.25`) | Other | **Cloud** |
| **RBIDATA** (RBI macro DB) | Investing & Markets (`0.88`) | `device_setup` (`0.57`, `0.09`) | Other | **Cloud** |
| **HDFC SKY / INDmoney / Lemonn / NSDL Speede / Rupeezy** | Investing & Markets (all `>0.92`) | `finance` → Stage 2: Banking & Payments | Banking & Payments | **Cloud** |
| **ACT Fibernet** (Indian ISP) | Telecom & TV Plans (`0.97`) | `device_setup` (`0.67`, `0.07`) | Other | **Cloud** |
| **SmartQ / Swish / MyCafeConnect** | Food & Groceries (all `>=0.95`) | `device_setup` / `communication` / `finance` | Other / Comm / Banking | **Cloud** |
| **JioHotstar** (streaming) | Video & TV | `media_entertainment` → runner-up `finance` won | Banking & Payments | **Cloud** |
| **District** (Zomato events) | Events & Services | `shopping_food` → Food & Groceries | Shopping & Food | **Cloud** |
| **Quartr / Polymarket / Mauboussin** | Investing & Markets | `device_setup` / `news_reading` / `shopping_food` | Other | **Cloud** |
| **OpenCode / fuzz / Antigravity** | AI & Developer | `device_setup` / `camera` / `device_setup` | Other | **Cloud** |
| **PO Pixel** (synth/sampler) | Music & Audio (`0.79`) | `games_domain` (`0.99`, `0.03`) | Other | **Cloud** |
| **Stargon** (browser) | Browsers & Search (`0.87`) | `security_id` (`0.78`, `0.08`) | Other | **Cloud** |
| **Calculator** | AI & Developer (absorbed) | `device_setup` (`0.76`, `0.15`) | Other | **Local raw Choice** |
| **AICore / Discord / FPL / Tailscale / Pixel Compass** | Utilities / Messages / Sports / AI / Travel | AI / Social / Games / Security / Device | Other / Social | **Tie** |

## Practical Caveats

- **Foreground lock (`BACKGROUND_USE_BLOCKED = 30`):** AICore blocks background execution, so `SortService` cannot run local `genai-decision` after the user leaves the app — sorting must keep an activity on screen for ~6 minutes.
- **32,768-token KV-cache cliff:** Stacking 16 questions (`batch=8`) over a 10.9 KB state hits AICore's `global_context_size=32768` limit and fails with `GenAiException(code=5)` (`COMPUTE_ERROR`).
- **Thermal throttling:** Sustained inference heats the Pixel 10 to ~46°C and degrades Stage-1 latency by 24–26%.
- **Option cap (`MAX_OPTIONS = 26`):** Blocks flat multi-leaf classification or large custom folder lists in `placeNew()` / `RefineParser`.
