# AntiGem changelog

Every change in every AntiGem release, newest first: the stable releases and the betas before them (marked *beta*).
This file is made from the history of `version.json` by `scripts/changelog_history.py` after each release: don't
edit it by hand.

For what the app can do today, see the [README](README.md) and the [docs](https://antigem.github.io/docs/). The whole
documentation as one text file, for AI tools: [llms-full.txt](https://antigem.github.io/llms-full.txt).

## 2.0.9-beta.44 (beta) · 2027-01-01

1. merge: shared agent memory, browser click engine (~120ms/shadowDOM/PointerEvent/ref-first), skill self-update (.bak), and lessons_learned
2. merge: autonomous multi-agent v1 (KikiVoice 2000-char -> Colab fallback, 4-role pipeline, GoalRunner, project_memory.json) into feature/myraa-integration
3. merge: battery/heat fix, stuck Background cleanup, adaptive 6s/30s polling, bounded WakeLock & Single-Active Chat Focus
4. merge: Error 1005 fix, Quiet Smart Narration, Hands-Free Voice-Only Mode, one-tap ADB Connect, and universal-script-and-voice-director SKILL.md
5. merge: MYRAA natural Antigravity voice sync (22f4e86) into feature/myraa-integration
6. merge: clean-room SafetyFloor, on-demand redacted ScreenReader, ExecutionControlGate, and VoiceApproval rules (d7f9d74)

## 2.0.9-beta.43 (beta) · 2027-01-01

1. merge: autonomous multi-agent v1 (KikiVoice 2000-char -> Colab fallback, 4-role pipeline, GoalRunner, project_memory.json) into feature/myraa-integration
2. merge: battery/heat fix, stuck Background cleanup, adaptive 6s/30s polling, bounded WakeLock & Single-Active Chat Focus
3. merge: Error 1005 fix, Quiet Smart Narration, Hands-Free Voice-Only Mode, one-tap ADB Connect, and universal-script-and-voice-director SKILL.md
4. merge: MYRAA natural Antigravity voice sync (22f4e86) into feature/myraa-integration
5. merge: clean-room SafetyFloor, on-demand redacted ScreenReader, ExecutionControlGate, and VoiceApproval rules (d7f9d74)
6. fix(test,team): match fallback-first assertion and prefer longest specialist keyword match

## 2.0.9-beta.42 (beta) · 2027-01-01

1. merge: battery/heat fix, stuck Background cleanup, adaptive 6s/30s polling, bounded WakeLock & Single-Active Chat Focus
2. merge: Error 1005 fix, Quiet Smart Narration, Hands-Free Voice-Only Mode, one-tap ADB Connect, and universal-script-and-voice-director SKILL.md
3. merge: MYRAA natural Antigravity voice sync (22f4e86) into feature/myraa-integration
4. merge: clean-room SafetyFloor, on-demand redacted ScreenReader, ExecutionControlGate, and VoiceApproval rules (d7f9d74)
5. fix(test,team): match fallback-first assertion and prefer longest specialist keyword match
6. feat(ai-providers,chat,team): Settings AI Providers ON/OFF toggles, FreeAI.com main-chat fallback, Active indicator, chat XML block strip fix, and live AI brain for all 12 Team Control Room agents (v2.0.9-beta.37)

## 2.0.9-beta.41 (beta) · 2026-12-31

1. merge: Error 1005 fix, Quiet Smart Narration, Hands-Free Voice-Only Mode, one-tap ADB Connect, and universal-script-and-voice-director SKILL.md
2. merge: MYRAA natural Antigravity voice sync (22f4e86) into feature/myraa-integration
3. merge: clean-room SafetyFloor, on-demand redacted ScreenReader, ExecutionControlGate, and VoiceApproval rules (d7f9d74)
4. fix(test,team): match fallback-first assertion and prefer longest specialist keyword match
5. feat(ai-providers,chat,team): Settings AI Providers ON/OFF toggles, FreeAI.com main-chat fallback, Active indicator, chat XML block strip fix, and live AI brain for all 12 Team Control Room agents (v2.0.9-beta.37)
6. merge: Colab-style one-tap Google Connect (Drive/YouTube/Docs/Sheets) via play-services-auth (v2.0.9-beta.36)

## 2.0.9-beta.40 (beta) · 2026-12-30

1. merge: MYRAA natural Antigravity voice sync (22f4e86) into feature/myraa-integration
2. merge: clean-room SafetyFloor, on-demand redacted ScreenReader, ExecutionControlGate, and VoiceApproval rules (d7f9d74)
3. fix(test,team): match fallback-first assertion and prefer longest specialist keyword match
4. feat(ai-providers,chat,team): Settings AI Providers ON/OFF toggles, FreeAI.com main-chat fallback, Active indicator, chat XML block strip fix, and live AI brain for all 12 Team Control Room agents (v2.0.9-beta.37)
5. merge: Colab-style one-tap Google Connect (Drive/YouTube/Docs/Sheets) via play-services-auth (v2.0.9-beta.36)
6. fix(test): use pure Kotlin JSON payload builder in FreeAiApiRules to avoid Android org.json JVM stub NPE

## 2.0.9-beta.39 (beta) · 2026-12-30

1. merge: clean-room SafetyFloor, on-demand redacted ScreenReader, ExecutionControlGate, and VoiceApproval rules (d7f9d74)
2. fix(test,team): match fallback-first assertion and prefer longest specialist keyword match
3. feat(ai-providers,chat,team): Settings AI Providers ON/OFF toggles, FreeAI.com main-chat fallback, Active indicator, chat XML block strip fix, and live AI brain for all 12 Team Control Room agents (v2.0.9-beta.37)
4. merge: Colab-style one-tap Google Connect (Drive/YouTube/Docs/Sheets) via play-services-auth (v2.0.9-beta.36)
5. fix(test): use pure Kotlin JSON payload builder in FreeAiApiRules to avoid Android org.json JVM stub NPE
6. merge: viral-shorts-pack dual-mode (offline_free + paid_cloud) & bloodshot-craft lite refs + 6 MIT SFX (v2.0.9-beta.34)

## 2.0.9-beta.38 (beta) · 2026-12-29

1. fix(test,team): match fallback-first assertion and prefer longest specialist keyword match
2. feat(ai-providers,chat,team): Settings AI Providers ON/OFF toggles, FreeAI.com main-chat fallback, Active indicator, chat XML block strip fix, and live AI brain for all 12 Team Control Room agents (v2.0.9-beta.37)
3. merge: Colab-style one-tap Google Connect (Drive/YouTube/Docs/Sheets) via play-services-auth (v2.0.9-beta.36)
4. fix(test): use pure Kotlin JSON payload builder in FreeAiApiRules to avoid Android org.json JVM stub NPE
5. merge: viral-shorts-pack dual-mode (offline_free + paid_cloud) & bloodshot-craft lite refs + 6 MIT SFX (v2.0.9-beta.34)
6. fix(test): match quota-friendly chunk packing and verify danda split at maxChunkChars=35

## 2.0.9-beta.37 (beta) · 2026-12-29

1. feat(ai-providers,chat,team): Settings AI Providers ON/OFF toggles, FreeAI.com main-chat fallback, Active indicator, chat XML block strip fix, and live AI brain for all 12 Team Control Room agents (v2.0.9-beta.37)
2. merge: Colab-style one-tap Google Connect (Drive/YouTube/Docs/Sheets) via play-services-auth (v2.0.9-beta.36)
3. fix(test): use pure Kotlin JSON payload builder in FreeAiApiRules to avoid Android org.json JVM stub NPE
4. merge: viral-shorts-pack dual-mode (offline_free + paid_cloud) & bloodshot-craft lite refs + 6 MIT SFX (v2.0.9-beta.34)
5. fix(test): match quota-friendly chunk packing and verify danda split at maxChunkChars=35
6. merge: OpenMontage lite skills & 19 free SFX (v2.0.9-beta.32)

## 2.0.9-beta.36 (beta) · 2026-12-29

1. merge: Colab-style one-tap Google Connect (Drive/YouTube/Docs/Sheets) via play-services-auth (v2.0.9-beta.36)
2. fix(test): use pure Kotlin JSON payload builder in FreeAiApiRules to avoid Android org.json JVM stub NPE
3. merge: viral-shorts-pack dual-mode (offline_free + paid_cloud) & bloodshot-craft lite refs + 6 MIT SFX (v2.0.9-beta.34)
4. fix(test): match quota-friendly chunk packing and verify danda split at maxChunkChars=35
5. merge: OpenMontage lite skills & 19 free SFX (v2.0.9-beta.32)
6. merge: fix duplicate sent user messages & cramped MyraaChatLiveBar layout (v2.0.9-beta.31)

## 2.0.9-beta.35 (beta) · 2026-12-29

1. fix(test): use pure Kotlin JSON payload builder in FreeAiApiRules to avoid Android org.json JVM stub NPE
2. merge: viral-shorts-pack dual-mode (offline_free + paid_cloud) & bloodshot-craft lite refs + 6 MIT SFX (v2.0.9-beta.34)
3. fix(test): match quota-friendly chunk packing and verify danda split at maxChunkChars=35
4. merge: OpenMontage lite skills & 19 free SFX (v2.0.9-beta.32)
5. merge: fix duplicate sent user messages & cramped MyraaChatLiveBar layout (v2.0.9-beta.31)
6. fix(ui): resolve Brush/Color BorderStroke type mismatch in SettingsDialog.kt

## 2.0.9-beta.34 (beta) · 2026-12-28

1. merge: viral-shorts-pack dual-mode (offline_free + paid_cloud) & bloodshot-craft lite refs + 6 MIT SFX (v2.0.9-beta.34)
2. fix(test): match quota-friendly chunk packing and verify danda split at maxChunkChars=35
3. merge: OpenMontage lite skills & 19 free SFX (v2.0.9-beta.32)
4. merge: fix duplicate sent user messages & cramped MyraaChatLiveBar layout (v2.0.9-beta.31)
5. fix(ui): resolve Brush/Color BorderStroke type mismatch in SettingsDialog.kt
6. merge: compact gold-pill Video Generator Bridge UI [Flow | Kaggle T4 | दोनों], slim URL pill & direct SKILL.md/.ipynb/.zip upload

## 2.0.9-beta.33 (beta) · 2026-12-28

1. fix(test): match quota-friendly chunk packing and verify danda split at maxChunkChars=35
2. merge: OpenMontage lite skills & 19 free SFX (v2.0.9-beta.32)
3. merge: fix duplicate sent user messages & cramped MyraaChatLiveBar layout (v2.0.9-beta.31)
4. fix(ui): resolve Brush/Color BorderStroke type mismatch in SettingsDialog.kt
5. merge: compact gold-pill Video Generator Bridge UI [Flow | Kaggle T4 | दोनों], slim URL pill & direct SKILL.md/.ipynb/.zip upload
6. merge: cinecode_core (immutable identity, 3-layer FTS5 memory, critic, checkpoints, HITL gate, scheduler, 2050 registry) & research-first Hindi script engine

## 2.0.9-beta.32 (beta) · 2026-12-28

1. merge: OpenMontage lite skills & 19 free SFX (v2.0.9-beta.32)
2. merge: fix duplicate sent user messages & cramped MyraaChatLiveBar layout (v2.0.9-beta.31)
3. fix(ui): resolve Brush/Color BorderStroke type mismatch in SettingsDialog.kt
4. merge: compact gold-pill Video Generator Bridge UI [Flow | Kaggle T4 | दोनों], slim URL pill & direct SKILL.md/.ipynb/.zip upload
5. merge: cinecode_core (immutable identity, 3-layer FTS5 memory, critic, checkpoints, HITL gate, scheduler, 2050 registry) & research-first Hindi script engine
6. merge: multi-user Kaggle Dual T4 GPU Video Bridge (3-mode selector, chat prompt, SKILL.md, 3 rebranded notebooks & encrypted Settings UI)

## 2.0.9-beta.31 (beta) · 2026-12-27

1. merge: fix duplicate sent user messages & cramped MyraaChatLiveBar layout (v2.0.9-beta.31)
2. fix(ui): resolve Brush/Color BorderStroke type mismatch in SettingsDialog.kt
3. merge: compact gold-pill Video Generator Bridge UI [Flow | Kaggle T4 | दोनों], slim URL pill & direct SKILL.md/.ipynb/.zip upload
4. merge: cinecode_core (immutable identity, 3-layer FTS5 memory, critic, checkpoints, HITL gate, scheduler, 2050 registry) & research-first Hindi script engine
5. merge: multi-user Kaggle Dual T4 GPU Video Bridge (3-mode selector, chat prompt, SKILL.md, 3 rebranded notebooks & encrypted Settings UI)
6. merge: Google Drive Storage Pool (1/3/5/6+ presets, encrypted Settings UI, >=90% auto-switch & OAuth folder provisioner)

## 2.0.9-beta.30 (beta) · 2026-12-26

1. fix(ui): resolve Brush/Color BorderStroke type mismatch in SettingsDialog.kt
2. merge: compact gold-pill Video Generator Bridge UI [Flow | Kaggle T4 | दोनों], slim URL pill & direct SKILL.md/.ipynb/.zip upload
3. merge: cinecode_core (immutable identity, 3-layer FTS5 memory, critic, checkpoints, HITL gate, scheduler, 2050 registry) & research-first Hindi script engine
4. merge: multi-user Kaggle Dual T4 GPU Video Bridge (3-mode selector, chat prompt, SKILL.md, 3 rebranded notebooks & encrypted Settings UI)
5. merge: Google Drive Storage Pool (1/3/5/6+ presets, encrypted Settings UI, >=90% auto-switch & OAuth folder provisioner)
6. merge: local skill importer (.zip/.md/.txt/.json, backup to Download/CineCode-Skills) + Google Drive on-demand asset & plugin streamers

## 2.0.9-beta.29 (beta) · 2026-12-26

1. merge: compact gold-pill Video Generator Bridge UI [Flow | Kaggle T4 | दोनों], slim URL pill & direct SKILL.md/.ipynb/.zip upload
2. merge: cinecode_core (immutable identity, 3-layer FTS5 memory, critic, checkpoints, HITL gate, scheduler, 2050 registry) & research-first Hindi script engine
3. merge: multi-user Kaggle Dual T4 GPU Video Bridge (3-mode selector, chat prompt, SKILL.md, 3 rebranded notebooks & encrypted Settings UI)
4. merge: Google Drive Storage Pool (1/3/5/6+ presets, encrypted Settings UI, >=90% auto-switch & OAuth folder provisioner)
5. merge: local skill importer (.zip/.md/.txt/.json, backup to Download/CineCode-Skills) + Google Drive on-demand asset & plugin streamers
6. merge: Free Assets & Auto-Audio/Transition module (Pixabay + Freesound CC0, 11 folders, 24h cache, encrypted Settings API keys UI)

## 2.0.9-beta.28 (beta) · 2026-12-26

1. merge: cinecode_core (immutable identity, 3-layer FTS5 memory, critic, checkpoints, HITL gate, scheduler, 2050 registry) & research-first Hindi script engine
2. merge: multi-user Kaggle Dual T4 GPU Video Bridge (3-mode selector, chat prompt, SKILL.md, 3 rebranded notebooks & encrypted Settings UI)
3. merge: Google Drive Storage Pool (1/3/5/6+ presets, encrypted Settings UI, >=90% auto-switch & OAuth folder provisioner)
4. merge: local skill importer (.zip/.md/.txt/.json, backup to Download/CineCode-Skills) + Google Drive on-demand asset & plugin streamers
5. merge: Free Assets & Auto-Audio/Transition module (Pixabay + Freesound CC0, 11 folders, 24h cache, encrypted Settings API keys UI)
6. merge: browser multi-account session fix, tab & cookie persistence, device browser bridge & live WebView sync

## 2.0.9-beta.27 (beta) · 2026-12-26

1. merge: multi-user Kaggle Dual T4 GPU Video Bridge (3-mode selector, chat prompt, SKILL.md, 3 rebranded notebooks & encrypted Settings UI)
2. merge: Google Drive Storage Pool (1/3/5/6+ presets, encrypted Settings UI, >=90% auto-switch & OAuth folder provisioner)
3. merge: local skill importer (.zip/.md/.txt/.json, backup to Download/CineCode-Skills) + Google Drive on-demand asset & plugin streamers
4. merge: Free Assets & Auto-Audio/Transition module (Pixabay + Freesound CC0, 11 folders, 24h cache, encrypted Settings API keys UI)
5. merge: browser multi-account session fix, tab & cookie persistence, device browser bridge & live WebView sync
6. merge: MYRAA voice upgrade (Jarvis->MYRAA UI, Gemini Live compression/resumption/goAway/auto-reconnect, 3-tier voice router & barge-in)

## 2.0.9-beta.26 (beta) · 2026-12-26

1. merge: Google Drive Storage Pool (1/3/5/6+ presets, encrypted Settings UI, >=90% auto-switch & OAuth folder provisioner)
2. merge: local skill importer (.zip/.md/.txt/.json, backup to Download/CineCode-Skills) + Google Drive on-demand asset & plugin streamers
3. merge: Free Assets & Auto-Audio/Transition module (Pixabay + Freesound CC0, 11 folders, 24h cache, encrypted Settings API keys UI)
4. merge: browser multi-account session fix, tab & cookie persistence, device browser bridge & live WebView sync
5. merge: MYRAA voice upgrade (Jarvis->MYRAA UI, Gemini Live compression/resumption/goAway/auto-reconnect, 3-tier voice router & barge-in)
6. merge: integrate Cinema Obsidian modern dark-gold UI theme, MYRAA live bar & 2-column Video Studio

## 2.0.9-beta.25 (beta) · 2026-12-26

1. merge: local skill importer (.zip/.md/.txt/.json, backup to Download/CineCode-Skills) + Google Drive on-demand asset & plugin streamers
2. merge: Free Assets & Auto-Audio/Transition module (Pixabay + Freesound CC0, 11 folders, 24h cache, encrypted Settings API keys UI)
3. merge: browser multi-account session fix, tab & cookie persistence, device browser bridge & live WebView sync
4. merge: MYRAA voice upgrade (Jarvis->MYRAA UI, Gemini Live compression/resumption/goAway/auto-reconnect, 3-tier voice router & barge-in)
5. merge: integrate Cinema Obsidian modern dark-gold UI theme, MYRAA live bar & 2-column Video Studio
6. merge: integrate AnimeStudio v0.6.2 cross-platform (Android WebView + Desktop Tauri v2 + #15 style picker)

## 2.0.9-beta.24 (beta) · 2026-12-25

1. merge: Free Assets & Auto-Audio/Transition module (Pixabay + Freesound CC0, 11 folders, 24h cache, encrypted Settings API keys UI)
2. merge: browser multi-account session fix, tab & cookie persistence, device browser bridge & live WebView sync
3. merge: MYRAA voice upgrade (Jarvis->MYRAA UI, Gemini Live compression/resumption/goAway/auto-reconnect, 3-tier voice router & barge-in)
4. merge: integrate Cinema Obsidian modern dark-gold UI theme, MYRAA live bar & 2-column Video Studio
5. merge: integrate AnimeStudio v0.6.2 cross-platform (Android WebView + Desktop Tauri v2 + #15 style picker)
6. merge: integrate Indian Mythology Puppet Studio (#14 style picker + playbook)

## 2.0.9-beta.23 (beta) · 2026-12-25

1. merge: browser multi-account session fix, tab & cookie persistence, device browser bridge & live WebView sync
2. merge: MYRAA voice upgrade (Jarvis->MYRAA UI, Gemini Live compression/resumption/goAway/auto-reconnect, 3-tier voice router & barge-in)
3. merge: integrate Cinema Obsidian modern dark-gold UI theme, MYRAA live bar & 2-column Video Studio
4. merge: integrate AnimeStudio v0.6.2 cross-platform (Android WebView + Desktop Tauri v2 + #15 style picker)
5. merge: integrate Indian Mythology Puppet Studio (#14 style picker + playbook)
6. merge: integrate mahapauranik-flow-plugin, rebranded prompt packs & 13-option style picker

## 2.0.9-beta.22 (beta) · 2026-12-25

1. merge: MYRAA voice upgrade (Jarvis->MYRAA UI, Gemini Live compression/resumption/goAway/auto-reconnect, 3-tier voice router & barge-in)
2. merge: integrate Cinema Obsidian modern dark-gold UI theme, MYRAA live bar & 2-column Video Studio
3. merge: integrate AnimeStudio v0.6.2 cross-platform (Android WebView + Desktop Tauri v2 + #15 style picker)
4. merge: integrate Indian Mythology Puppet Studio (#14 style picker + playbook)
5. merge: integrate mahapauranik-flow-plugin, rebranded prompt packs & 13-option style picker
6. fix(ci-test): isolate PATH with coreutils symlinks in curl-default downloader test

## 2.0.9-beta.21 (beta) · 2026-12-25

1. merge: integrate Cinema Obsidian modern dark-gold UI theme, MYRAA live bar & 2-column Video Studio
2. merge: integrate AnimeStudio v0.6.2 cross-platform (Android WebView + Desktop Tauri v2 + #15 style picker)
3. merge: integrate Indian Mythology Puppet Studio (#14 style picker + playbook)
4. merge: integrate mahapauranik-flow-plugin, rebranded prompt packs & 13-option style picker
5. fix(ci-test): isolate PATH with coreutils symlinks in curl-default downloader test
6. fix(ci-gate): parse binary AXML minSdk/targetSdk directly and broaden aapt2 regex

## 2.0.9-beta.20 (beta) · 2026-12-24

1. merge: integrate AnimeStudio v0.6.2 cross-platform (Android WebView + Desktop Tauri v2 + #15 style picker)
2. merge: integrate Indian Mythology Puppet Studio (#14 style picker + playbook)
3. merge: integrate mahapauranik-flow-plugin, rebranded prompt packs & 13-option style picker
4. fix(ci-test): isolate PATH with coreutils symlinks in curl-default downloader test
5. fix(ci-gate): parse binary AXML minSdk/targetSdk directly and broaden aapt2 regex
6. merge: fix agyHubUrl Flow read in ChatScreen

## 2.0.9-beta.19 (beta) · 2026-12-24

1. merge: integrate Indian Mythology Puppet Studio (#14 style picker + playbook)
2. merge: integrate mahapauranik-flow-plugin, rebranded prompt packs & 13-option style picker
3. fix(ci-test): isolate PATH with coreutils symlinks in curl-default downloader test
4. fix(ci-gate): parse binary AXML minSdk/targetSdk directly and broaden aapt2 regex
5. merge: fix agyHubUrl Flow read in ChatScreen
6. merge: integrate verified Option 1 Hybrid AI graphic-novel horror pipeline

## 2.0.9-beta.18 (beta) · 2026-12-24

1. merge: integrate mahapauranik-flow-plugin, rebranded prompt packs & 13-option style picker
2. fix(ci-test): isolate PATH with coreutils symlinks in curl-default downloader test
3. fix(ci-gate): parse binary AXML minSdk/targetSdk directly and broaden aapt2 regex
4. merge: fix agyHubUrl Flow read in ChatScreen
5. merge: integrate verified Option 1 Hybrid AI graphic-novel horror pipeline
6. merge: update verified ModernHorrorPluginTest on feature/myraa-integration

## 2.0.9-beta.17 (beta) · 2026-12-23

1. fix(ci-test): isolate PATH with coreutils symlinks in curl-default downloader test
2. fix(ci-gate): parse binary AXML minSdk/targetSdk directly and broaden aapt2 regex
3. merge: fix agyHubUrl Flow read in ChatScreen
4. merge: integrate verified Option 1 Hybrid AI graphic-novel horror pipeline
5. merge: update verified ModernHorrorPluginTest on feature/myraa-integration
6. feat(unified-chat,myraa): integrate verified 5-year creator/boss lock & unified AI chat router

## 2.0.9-beta.16 (beta) · 2026-12-22

1. fix(ci-gate): parse binary AXML minSdk/targetSdk directly and broaden aapt2 regex
2. merge: fix agyHubUrl Flow read in ChatScreen
3. merge: integrate verified Option 1 Hybrid AI graphic-novel horror pipeline
4. merge: update verified ModernHorrorPluginTest on feature/myraa-integration
5. feat(unified-chat,myraa): integrate verified 5-year creator/boss lock & unified AI chat router
6. feat(skills): integrate verified Desi Horror 2D Studio & Arushi voice upgrades from feature/horror-and-arushi-skills

## 2.0.9-beta.15 (beta) · 2026-12-18

1. merge: fix agyHubUrl Flow read in ChatScreen
2. merge: integrate verified Option 1 Hybrid AI graphic-novel horror pipeline
3. merge: update verified ModernHorrorPluginTest on feature/myraa-integration
4. feat(unified-chat,myraa): integrate verified 5-year creator/boss lock & unified AI chat router
5. feat(skills): integrate verified Desi Horror 2D Studio & Arushi voice upgrades from feature/horror-and-arushi-skills
6. fix(branding): integrate verified CineCode-AI notification & splash logo from fix/cinecode-notification-logo

## 2.0.9-beta.14 (beta) · 2026-12-18

1. merge: integrate verified Option 1 Hybrid AI graphic-novel horror pipeline
2. merge: update verified ModernHorrorPluginTest on feature/myraa-integration
3. feat(unified-chat,myraa): integrate verified 5-year creator/boss lock & unified AI chat router
4. feat(skills): integrate verified Desi Horror 2D Studio & Arushi voice upgrades from feature/horror-and-arushi-skills
5. fix(branding): integrate verified CineCode-AI notification & splash logo from fix/cinecode-notification-logo
6. feat(video-editor): integrate verified topic-naming & visual timeline editor from feature/visual-video-editor

## 2.0.9-beta.13 (beta) · 2026-12-17

1. merge: update verified ModernHorrorPluginTest on feature/myraa-integration
2. feat(unified-chat,myraa): integrate verified 5-year creator/boss lock & unified AI chat router
3. feat(skills): integrate verified Desi Horror 2D Studio & Arushi voice upgrades from feature/horror-and-arushi-skills
4. fix(branding): integrate verified CineCode-AI notification & splash logo from fix/cinecode-notification-logo
5. feat(video-editor): integrate verified topic-naming & visual timeline editor from feature/visual-video-editor
6. test(video-studio): fix expected token count in parsesCuesForBehindWordsCountersAndItalicsInEnglishAndHindi

## 2.0.9-beta.12 (beta) · 2026-12-17

1. feat(unified-chat,myraa): integrate verified 5-year creator/boss lock & unified AI chat router
2. feat(skills): integrate verified Desi Horror 2D Studio & Arushi voice upgrades from feature/horror-and-arushi-skills
3. fix(branding): integrate verified CineCode-AI notification & splash logo from fix/cinecode-notification-logo
4. feat(video-editor): integrate verified topic-naming & visual timeline editor from feature/visual-video-editor
5. test(video-studio): fix expected token count in parsesCuesForBehindWordsCountersAndItalicsInEnglishAndHindi
6. fix(branding): replace remaining AntiGem UI text including Security Review with CineCode-AI

## 2.0.9-beta.10 (beta) · 2026-12-17

1. feat(skills): integrate verified Desi Horror 2D Studio & Arushi voice upgrades from feature/horror-and-arushi-skills
2. fix(branding): integrate verified CineCode-AI notification & splash logo from fix/cinecode-notification-logo
3. feat(video-editor): integrate verified topic-naming & visual timeline editor from feature/visual-video-editor
4. test(video-studio): fix expected token count in parsesCuesForBehindWordsCountersAndItalicsInEnglishAndHindi
5. fix(branding): replace remaining AntiGem UI text including Security Review with CineCode-AI
6. chore(ci): increase Kotlin compiler daemon heap to 6GB to prevent OOM

## 2.0.9-beta.8 (beta) · 2026-12-17

1. fix(branding): integrate verified CineCode-AI notification & splash logo from fix/cinecode-notification-logo
2. feat(video-editor): integrate verified topic-naming & visual timeline editor from feature/visual-video-editor
3. test(video-studio): fix expected token count in parsesCuesForBehindWordsCountersAndItalicsInEnglishAndHindi
4. fix(branding): replace remaining AntiGem UI text including Security Review with CineCode-AI
5. chore(ci): increase Kotlin compiler daemon heap to 6GB to prevent OOM
6. feat(core): merge AntiGem 2.0.9-beta.7 core (long-chat OOM pagination, Message Queue, Teams, VScreen, DeepSeek Harness, 16KB Termux, Community Plugins details) with privacy hardening & CineCode-AI download branding

## 2.0.9-beta.6 (beta) · 2026-12-16

1. feat(video-editor): integrate verified topic-naming & visual timeline editor from feature/visual-video-editor
2. test(video-studio): fix expected token count in parsesCuesForBehindWordsCountersAndItalicsInEnglishAndHindi
3. fix(branding): replace remaining AntiGem UI text including Security Review with CineCode-AI
4. chore(ci): increase Kotlin compiler daemon heap to 6GB to prevent OOM
5. feat(core): merge AntiGem 2.0.9-beta.7 core (long-chat OOM pagination, Message Queue, Teams, VScreen, DeepSeek Harness, 16KB Termux, Community Plugins details) with privacy hardening & CineCode-AI download branding
6. feat(video-skill): integrate rebranded talking-head motion graphics editing skill & fix Chrome suggestions unit test

## 2.0.9-beta.4 (beta) · 2026-12-15

1. test(video-studio): fix expected token count in parsesCuesForBehindWordsCountersAndItalicsInEnglishAndHindi
2. fix(branding): replace remaining AntiGem UI text including Security Review with CineCode-AI
3. chore(ci): increase Kotlin compiler daemon heap to 6GB to prevent OOM
4. feat(core): merge AntiGem 2.0.9-beta.7 core (long-chat OOM pagination, Message Queue, Teams, VScreen, DeepSeek Harness, 16KB Termux, Community Plugins details) with privacy hardening & CineCode-AI download branding
5. feat(video-skill): integrate rebranded talking-head motion graphics editing skill & fix Chrome suggestions unit test
6. fix(browser): show all device Gmail accounts & enable reliable 2nd account join/switch

## 2.0.9-beta.3 (beta) · 2026-12-15

1. fix(branding): replace remaining AntiGem UI text including Security Review with CineCode-AI
2. chore(ci): increase Kotlin compiler daemon heap to 6GB to prevent OOM
3. feat(core): merge AntiGem 2.0.9-beta.7 core (long-chat OOM pagination, Message Queue, Teams, VScreen, DeepSeek Harness, 16KB Termux, Community Plugins details) with privacy hardening & CineCode-AI download branding
4. feat(video-skill): integrate rebranded talking-head motion graphics editing skill & fix Chrome suggestions unit test
5. fix(browser): show all device Gmail accounts & enable reliable 2nd account join/switch
6. fix(myraa): mark BookRag ingestFile and extractPdfPages suspend

## 2.0.9-beta.2 (beta) · 2026-12-15

1. chore(ci): increase Kotlin compiler daemon heap to 6GB to prevent OOM
2. feat(core): merge AntiGem 2.0.9-beta.7 core (long-chat OOM pagination, Message Queue, Teams, VScreen, DeepSeek Harness, 16KB Termux, Community Plugins details) with privacy hardening & CineCode-AI download branding
3. feat(video-skill): integrate rebranded talking-head motion graphics editing skill & fix Chrome suggestions unit test
4. fix(browser): show all device Gmail accounts & enable reliable 2nd account join/switch
5. fix(myraa): mark BookRag ingestFile and extractPdfPages suspend
6. feat(browser): add dark Material Google Account Switcher, CustomTabsClient chrome binding, & domain lock

## 2.0.9-beta.1 (beta) · 2026-12-15

1. feat(core): merge AntiGem 2.0.9-beta.7 core (long-chat OOM pagination, Message Queue, Teams, VScreen, DeepSeek Harness, 16KB Termux, Community Plugins details) with privacy hardening & CineCode-AI download branding
2. feat(video-skill): integrate rebranded talking-head motion graphics editing skill & fix Chrome suggestions unit test
3. fix(browser): show all device Gmail accounts & enable reliable 2nd account join/switch
4. fix(myraa): mark BookRag ingestFile and extractPdfPages suspend
5. feat(browser): add dark Material Google Account Switcher, CustomTabsClient chrome binding, & domain lock
6. feat(browser): add 1-tap Switch Google Account toolbar button

## 2.0.6-beta.20 (beta) · 2026-12-08

1. fix(browser): show all device Gmail accounts & enable reliable 2nd account join/switch
2. fix(myraa): mark BookRag ingestFile and extractPdfPages suspend
3. fix(browser): declare voiceSearchLauncher after navigateToUrl
4. feat(browser): add dark Material Google Account Switcher, CustomTabsClient chrome binding, & domain lock
5. feat(browser): add 1-tap Switch Google Account toolbar button
6. feat(myraa-voice): integrate Google AI Studio multi-character Hindi TTS + STT and KikiVoice.ai browser helper

## 2.0.6-beta.19 (beta) · 2026-12-05

1. fix(myraa): mark BookRag ingestFile and extractPdfPages suspend
2. fix(browser): declare voiceSearchLauncher after navigateToUrl
3. feat(browser): add dark Material Google Account Switcher, CustomTabsClient chrome binding, & domain lock
4. feat(browser): add 1-tap Switch Google Account toolbar button
5. feat(myraa-voice): integrate Google AI Studio multi-character Hindi TTS + STT and KikiVoice.ai browser helper
6. fix(myraa): use typed NarrationBlueprint data class for JVM-safe unit testing

## 2.0.6-beta.18 (beta) · 2026-12-05

1. fix(browser): declare voiceSearchLauncher after navigateToUrl
2. feat(browser): add dark Material Google Account Switcher, CustomTabsClient chrome binding, & domain lock
3. feat(browser): add 1-tap Switch Google Account toolbar button
4. feat(myraa-voice): integrate Google AI Studio multi-character Hindi TTS + STT and KikiVoice.ai browser helper
5. fix(myraa): use typed NarrationBlueprint data class for JVM-safe unit testing
6. fix(myraa): use explicit for-loop in GitHub build watcher

## 2.0.6-beta.17 (beta) · 2026-12-05

1. feat(browser): add dark Material Google Account Switcher, CustomTabsClient chrome binding, & domain lock
2. feat(browser): add 1-tap Switch Google Account toolbar button
3. feat(myraa-voice): integrate Google AI Studio multi-character Hindi TTS + STT and KikiVoice.ai browser helper
4. fix(myraa): use typed NarrationBlueprint data class for JVM-safe unit testing
5. fix(myraa): use explicit for-loop in GitHub build watcher
6. fix(myraa): handle Devanagari vowel marks and token-safe read-only shell classification

## 2.0.6-beta.16 (beta) · 2026-12-05

1. feat(browser): add 1-tap Switch Google Account toolbar button
2. feat(myraa-voice): integrate Google AI Studio multi-character Hindi TTS + STT and KikiVoice.ai browser helper
3. fix(myraa): use typed NarrationBlueprint data class for JVM-safe unit testing
4. fix(myraa): use explicit for-loop in GitHub build watcher
5. fix(myraa): handle Devanagari vowel marks and token-safe read-only shell classification
6. fix(myraa): sync live schedule timers, clear resolved errors, and route commands to current open chat

## 2.0.6-beta.15 (beta) · 2026-12-04

1. feat(myraa-voice): integrate Google AI Studio multi-character Hindi TTS + STT and KikiVoice.ai browser helper
2. fix(myraa): use typed NarrationBlueprint data class for JVM-safe unit testing
3. fix(myraa): use explicit for-loop in GitHub build watcher
4. fix(myraa): handle Devanagari vowel marks and token-safe read-only shell classification
5. fix(myraa): sync live schedule timers, clear resolved errors, and route commands to current open chat
6. build(ci): verify permanent release keystore from RELEASE_KEYSTORE_BASE64

## 2.0.6-beta.14 (beta) · 2026-12-03

1. fix(myraa): use typed NarrationBlueprint data class for JVM-safe unit testing
2. fix(myraa): use explicit for-loop in GitHub build watcher
3. fix(myraa): handle Devanagari vowel marks and token-safe read-only shell classification
4. fix(myraa): sync live schedule timers, clear resolved errors, and route commands to current open chat
5. build(ci): verify permanent release keystore from RELEASE_KEYSTORE_BASE64
6. fix(memory): exclude regenerated INDEX.md from backup skip count

## 2.0.6-beta.13 (beta) · 2026-12-03

1. fix(myraa): use explicit for-loop in GitHub build watcher
2. fix(myraa): handle Devanagari vowel marks and token-safe read-only shell classification
3. fix(myraa): sync live schedule timers, clear resolved errors, and route commands to current open chat
4. build(ci): verify permanent release keystore from RELEASE_KEYSTORE_BASE64
5. fix(memory): exclude regenerated INDEX.md from backup skip count
6. feat(updater,rea-video): fix multi-branch auto-update popup and integrate rea-video CLI + skill

## 2.0.6-beta.12 (beta) · 2026-12-03

1. fix(myraa): handle Devanagari vowel marks and token-safe read-only shell classification
2. fix(myraa): sync live schedule timers, clear resolved errors, and route commands to current open chat
3. build(ci): verify permanent release keystore from RELEASE_KEYSTORE_BASE64
4. fix(memory): exclude regenerated INDEX.md from backup skip count
5. feat(updater,rea-video): fix multi-branch auto-update popup and integrate rea-video CLI + skill
6. chore(rebrand): use CineCode-AI paths and shriramnag/cinecode_plugins for checkpoints, plugins, and backups

## 2.0.6-beta.11 (beta) · 2026-12-03

1. fix(myraa): sync live schedule timers, clear resolved errors, and route commands to current open chat
2. build(ci): verify permanent release keystore from RELEASE_KEYSTORE_BASE64
3. fix(memory): exclude regenerated INDEX.md from backup skip count
4. feat(updater,rea-video): fix multi-branch auto-update popup and integrate rea-video CLI + skill
5. chore(rebrand): use CineCode-AI paths and shriramnag/cinecode_plugins for checkpoints, plugins, and backups
6. feat(myraa): add live file/error/completion reporting and immutable creator identity

## 2.0.6-beta.10 (beta) · 2026-12-02

1. build(ci): verify permanent release keystore from RELEASE_KEYSTORE_BASE64
2. fix(memory): exclude regenerated INDEX.md from backup skip count
3. feat(updater,rea-video): fix multi-branch auto-update popup and integrate rea-video CLI + skill
4. chore(rebrand): use CineCode-AI paths and shriramnag/cinecode_plugins for checkpoints, plugins, and backups
5. feat(myraa): add live file/error/completion reporting and immutable creator identity
6. fix(myraa): use ChoiceQuestion.prompt field in MyraaAgentMonitor

## 2.0.6-beta.9 (beta) · 2026-12-02

1. fix(memory): exclude regenerated INDEX.md from backup skip count
2. feat(updater,rea-video): fix multi-branch auto-update popup and integrate rea-video CLI + skill
3. chore(rebrand): use CineCode-AI paths and shriramnag/cinecode_plugins for checkpoints, plugins, and backups
4. feat(myraa): add live file/error/completion reporting and immutable creator identity
5. fix(myraa): use ChoiceQuestion.prompt field in MyraaAgentMonitor
6. chore(brand): replace remaining visible UI AntiGem labels (sidebar, service, widget, settings) with CineCode-AI

## 2.0.6-beta.8 (beta) · 2026-12-02

1. feat(updater,rea-video): fix multi-branch auto-update popup and integrate rea-video CLI + skill
2. chore(rebrand): use CineCode-AI paths and shriramnag/cinecode_plugins for checkpoints, plugins, and backups
3. feat(myraa): add live file/error/completion reporting and immutable creator identity
4. fix(myraa): use ChoiceQuestion.prompt field in MyraaAgentMonitor
5. chore(brand): replace remaining visible UI AntiGem labels (sidebar, service, widget, settings) with CineCode-AI
6. fix(ports,links): isolate CineCode-AI ports (1240/1241/8769) and point GitHub/Updater links to shriramnag/CineCode-AI

## 2.0.6-beta.7 (beta) · 2026-12-01

1. chore(rebrand): use CineCode-AI paths and shriramnag/cinecode_plugins for checkpoints, plugins, and backups
2. feat(myraa): add live file/error/completion reporting and immutable creator identity
3. fix(myraa): use ChoiceQuestion.prompt field in MyraaAgentMonitor
4. chore(brand): replace remaining visible UI AntiGem labels (sidebar, service, widget, settings) with CineCode-AI
5. fix(ports,links): isolate CineCode-AI ports (1240/1241/8769) and point GitHub/Updater links to shriramnag/CineCode-AI
6. fix(icon): replace unsupported XML inset foreground with PNG for Compose painterResource

## 2.0.6-beta.6 (beta) · 2026-11-30

1. feat(myraa): add live file/error/completion reporting and immutable creator identity
2. fix(myraa): use ChoiceQuestion.prompt field in MyraaAgentMonitor
3. chore(brand): replace remaining visible UI AntiGem labels (sidebar, service, widget, settings) with CineCode-AI
4. fix(ports,links): isolate CineCode-AI ports (1240/1241/8769) and point GitHub/Updater links to shriramnag/CineCode-AI
5. fix(icon): replace unsupported XML inset foreground with PNG for Compose painterResource
6. CineCode-AI clean build: unmodified AntiGem 2.0.5 code with CineCode-AI app name, logo, and ai.cinecod package ID

## 2.0.6-beta.5 (beta) · 2026-11-30

1. fix(myraa): use ChoiceQuestion.prompt field in MyraaAgentMonitor
2. chore(brand): replace remaining visible UI AntiGem labels (sidebar, service, widget, settings) with CineCode-AI
3. fix(ports,links): isolate CineCode-AI ports (1240/1241/8769) and point GitHub/Updater links to shriramnag/CineCode-AI
4. fix(icon): replace unsupported XML inset foreground with PNG for Compose painterResource
5. CineCode-AI clean build: unmodified AntiGem 2.0.5 code with CineCode-AI app name, logo, and ai.cinecod package ID

## 2.0.6-beta.4 (beta) · 2026-11-29

1. chore(brand): replace remaining visible UI AntiGem labels (sidebar, service, widget, settings) with CineCode-AI
2. fix(ports,links): isolate CineCode-AI ports (1240/1241/8769) and point GitHub/Updater links to shriramnag/CineCode-AI
3. fix(icon): replace unsupported XML inset foreground with PNG for Compose painterResource
4. CineCode-AI clean build: unmodified AntiGem 2.0.5 code with CineCode-AI app name, logo, and ai.cinecod package ID

## 2.0.6-beta.3 (beta) · 2026-11-28

1. fix(ports,links): isolate CineCode-AI ports (1240/1241/8769) and point GitHub/Updater links to shriramnag/CineCode-AI
2. fix(icon): replace unsupported XML inset foreground with PNG for Compose painterResource
3. CineCode-AI clean build: unmodified AntiGem 2.0.5 code with CineCode-AI app name, logo, and ai.cinecod package ID

## 2.0.6-beta.2 (beta) · 2026-11-28

1. fix(icon): replace unsupported XML inset foreground with PNG for Compose painterResource
2. CineCode-AI clean build: unmodified AntiGem 2.0.5 code with CineCode-AI app name, logo, and ai.cinecod package ID

## 2.0.6-beta.1 (beta) · 2026-11-28

1. CineCode-AI clean build: unmodified AntiGem 2.0.5 code with CineCode-AI app name, logo, and ai.cinecod package ID

## 2.0.5 · 2027-01-01

1. CineCode-AI v2.0.5 built on AntiGem 2.0.5 core (package ai.cinecod, native Termux relocation, CineCode-AI branding and logo)

## 2.0.5-beta.3 (beta) · 2026-11-28

1. chore(clean-brand): apply CineCode-AI app name, logo, ai.cinecod ID, and CI build on unmodified 2.0.4 core
2. CineCode-AI clean build: unmodified AntiGem 2.0.4 code with CineCode-AI app name, logo, and ai.cinecod package ID

## 2.0.5-beta.2 (beta) · 2026-11-28

1. CineCode-AI clean build: unmodified AntiGem 2.0.4 code with CineCode-AI app name, logo, and ai.cinecod package ID

## 2.0.4 · 2026-11-28

1. CineCode-AI v2.0.4 built on AntiGem 2.0.4 core (package ai.cinecod, native Termux relocation, CineCode-AI branding and logo)

## 0.227.579-beta · 2026-11-25

1. fix(core): resolve CI Kotlin compile errors in DeviceAccess, TerminalChatBackend, and BrowserAgentMcp
2. feat(core): port Termux relocation, DeviceAccess, Browser MCP, Jarvis MCP, and fix missing assets/paths
3. Fix remaining Kotlin compile errors in JarvisTasks and ChatScreen
4. ci: trigger automatic APK build on feature/cinecode-v2-upgrade branch
5. Fix Kotlin compile errors, exhaustive AgentKind checks, and Gemini state routing
6. fix: prevent workflow_dispatch from publishing releases

## 0.227.578-beta · 2026-11-24

1. Fix remaining Kotlin compile errors in JarvisTasks and ChatScreen
2. ci: trigger automatic APK build on feature/cinecode-v2-upgrade branch
3. Fix Kotlin compile errors, exhaustive AgentKind checks, and Gemini state routing
4. fix: prevent workflow_dispatch from publishing releases
5. feat(agent): implement unified AgentManager and genuine GeminiChatBackend (Phase 3)

## 0.227.577-beta · 2026-11-22

1. refactor: upgrade turbo APK downloader performance

## 0.227.576-beta · 2026-11-21

1. refactor: improve network reliability and resource management

## 0.227.575-beta · 2026-11-21

1. perf: optimize network and resource management

## 0.227.574-beta · 2026-11-21

1. ci: enhance CI reliability and improve APK downloader resilience

## 0.227.573-beta · 2026-11-21

1. feat(agent): implement post-setup connection orchestration

## 0.227.572-beta · 2026-11-21

1. ci: implement automated changelog generation

## 0.227.571-beta · 2026-11-21

1. CineCode AI v0.227.571-beta का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.570-beta · 2026-11-20

1. CineCode AI v0.227.570-beta का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.569-beta · 2026-11-20

1. CineCode AI v0.227.569-beta का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.568-beta · 2026-11-19

1. CineCode AI v0.227.568-beta का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.567-beta · 2026-11-19

1. CineCode AI v0.227.567-beta का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.566-beta · 2026-11-19

1. CineCode AI v0.227.566-beta का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.565-beta · 2026-11-18

1. CineCode AI v0.227.565-beta का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.564-beta · 2026-11-18

1. CineCode AI v0.227.564-beta का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.563-beta · 2026-11-18

1. CineCode AI v0.227.563-beta का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.562-beta · 2026-11-18

1. CineCode AI v0.227.562-beta का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.561-beta · 2026-11-18

1. CineCode AI v0.227.561-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.560-beta · 2026-11-18

1. CineCode AI v0.227.560-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.559-beta · 2026-11-17

1. CineCode AI v0.227.559-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.558-beta · 2026-11-17

1. CineCode AI v0.227.558-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.557-beta · 2026-11-17

1. CineCode AI v0.227.557-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.556-beta · 2026-11-17

1. CineCode AI v0.227.556-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.555-beta · 2026-11-17

1. CineCode AI v0.227.555-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.554-beta · 2026-11-16

1. CineCode AI v0.227.554-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.553-beta · 2026-11-16

1. CineCode AI v0.227.553-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.552-beta · 2026-11-16

1. CineCode AI v0.227.552-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.551-beta · 2026-11-16

1. CineCode AI v0.227.551-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.550-beta · 2026-11-16

1. CineCode AI v0.227.550-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.549-beta · 2026-11-16

1. CineCode AI v0.227.549-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.548-beta · 2026-11-16

1. CineCode AI v0.227.548-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.547-beta · 2026-11-15

1. CineCode AI v0.227.547-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.546-beta · 2026-11-15

1. CineCode AI v0.227.546-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.545-beta · 2026-11-15

1. CineCode AI v0.227.545-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.544-beta · 2026-11-14

1. CineCode AI v0.227.544-beta (Signed Beta APK) का नया ऑटो-बिल्ड अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.543-beta · 2026-11-14

1. CineCode AI v0.227.543-beta (Signed Beta APK) का नया अपडेट
2. YouTube Create स्टाइल Semantic Beta Versioning (auto-increment) जोड़ा गया
3. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
4. टर्मिनल, कोडिंग और परफॉर्मेंस में नए सुधार

## 0.227.542 · 2026-11-09

1. CineCode AI v0.227.542 (Signed APK) का नया अपडेट
2. बग्स और क्रैश होने की समस्याओं को पूरी तरह ठीक किया गया है
3. टर्मिनल और कोडिंग फीचर्स में नए सुधार
4. ऐप की परफॉर्मेंस और स्पीड को बेहतर किया गया है

## 2.0.9-beta.7 (beta) · 2026-12-15

1. Fixed crashes that could happen when AntiGem ran out of memory while loading long Antigravity chats, displaying large images or using the browser
2. Chats now load smaller image previews in the background so scrolling stays responsive. Antigravity shows previews of long notices and task results and frees memory when a reply finishes
3. Your first message and a working indicator now appear while a Teams DM opens. Fixed missing prompts in OpenCode and brief flashes of the previous conversation when starting a new chat
4. Queue follow-up messages while any agent is replying. Edit, reorder or remove messages, pause the queue, or send each one manually
5. In Settings → Agents → Message queue, choose how long to wait before sending the next message and whether to keep queued messages and attachments after a restart. Restored queues start paused for review
6. Teams members can now look up older decisions and exact messages in chats they have access to, including earlier DMs after a fresh start. They can also check their own work history and read the messages around a match
7. One-to-one Teams chats now use the agent and model you choose in New Chat. Group chats and tasks keep each member's configured agent and model
8. Group chats have more space around the text you type. Picking an @mention now places the cursor after the name and a space
9. You can name an OpenCode provider account when connecting it or rename it later in OpenCode settings under Custom providers
10. Preview and choose a custom font in Settings → Terminal. The terminal also reads ~/.termux/font.ttf and uses ~/.termux/colors.properties when Use app theme is off
11. Agent Memory now skips unchanged history and saves only new exchanges. Fixed duplicate saves and cases where an older copy could overwrite newer messages
12. Menus and dialogs now follow the layout direction of your chosen app language even when your phone uses a different direction. Fixed crashes in cloud previews and mini apps in some languages

## 2.0.8 · 2026-12-15

1. New way of loading chats, made so long chats open fast and can't crash the app by running out of memory: a chat now opens on its newest messages and loads older ones as you scroll up, for every agent (Antigravity, Claude Code, Codex, OpenCode and DeepSeek Harness). Chats you opened recently show at once while they load, and once you are back at the end of a chat its older part is let go again
2. Big tool outputs in a chat come in shortened, and the full text loads when you open the tool's card. Opening a chat no longer flashes or jumps up and down while it loads
3. Chats always open at their end (the remembered scroll position is gone). Whenever you have scrolled up, a ↓ button in the middle takes you back to the end; the ↑ button is gone
4. Scrolling very far up a huge chat now stops loading older messages before the app could run out of memory, with a note saying so. Going back to the end of the chat frees that memory again
5. Fixed "Loading earlier messages" spinning forever in some long chats: Claude Code chats whose process is still running (also after Stop), and Claude Code, Codex and OpenCode chats with very big turns (for Claude Code over Connect to PC, the PC side needs updating too)
6. Custom AntiGem Plugins: a plugin now has a details page before you install it: who made and listed it, its source, license, size and links, and in plain words what it can do (the websites it can act on, its permissions, tools and skills). An update shows what it asks for that is new
7. Developer options (tap the version in Settings → About 7 times): always get beta updates, the app's live log with a filter (shared logs hide keys, e-mail and IP addresses), runtime info (memory, threads, open ports, folder sizes), a CPU & processes pill, a pseudo-language to check translations, replay the first-run setup, show one-time notices again and restart the app. And a small surprise
8. TalkBack: small buttons all over the app (chat, agents, Settings, Teams) are at least 48dp while TalkBack is on, every row with a switch, checkbox or radio button is one item with its name and state, and Settings search reads the number of results and keeps your place when you go back
9. Teams: approvals now judge a member's whole command, not just its first line (a commit message followed by git push on a later line now asks first), the Needs you row shows all of it, and Always remembers chained or multi-line commands exactly
10. Connect to PC: the PC lists each paired app by phone and app ("… · AntiGem" or "… · AntiGem Dev"), so both apps on one phone can be paired and told apart
11. Settings search: Clear recent searches
12. Fixed Jarvis reporting an error after it had changed a setting successfully
13. Notes: export and import your notes from the Notes menu to back them up or move them to another phone
14. Terminal: now uses Termux's classic black look by default; turn on Use app theme in Settings → Terminal to use the app's theme colors and wallpaper again
15. Antigravity: if Google asks to verify your account while chatting (HTTP 403 VALIDATION_REQUIRED), AntiGem now opens the Verify Account dialog to verify in your browser
16. Teams: Codex members using a custom provider model now run even when signed out of ChatGPT
17. Voice call: fixed speakerphone echo loops on Qualcomm and other phones by enabling hardware echo cancellation and 48 kHz playback
18. Terminal: fixed crashes on 16 KB page-size Android devices and emulators with 16 KB-aligned Termux native libraries
19. Fixed crashes when Android restores screens after the app is killed in the background
20. Added a Support / Donate page in Settings, and removed TelemetryDeck analytics from the app

## 2.0.5 · 2026-11-28

1. Added Private Space: an encrypted page for passwords, API keys, 2FA codes and private notes that AI agents can't read. Open it with a master password, fingerprint or PIN, and make encrypted backups
2. Added the page overview: every page (Chat, IDE, Terminal, Browser, Notes, Files) as a card showing how it looked when you left it and what it is doing now. Tap a card to open it, hold and drag to reorder. Layouts: Large cards, Fit screen or List, and it remembers where you scrolled
3. A tap on the floating switcher's pill now opens the page overview. In Settings → Appearance you can give the overview its own pill instead (the switcher keeps its icon panel) or turn it off, change the size of both pills, and choose the icon of the collapsed switcher
4. With the keyboard open, the floating switcher now stays above the chat's input bar instead of covering it, and its pill shows a ripple when you press it
5. Added home-screen widgets: Chats (your newest chats), Quick actions, and Scripts
6. Put any chat on your home screen as its own icon: ⋮ on a chat in the sidebar → Add to home screen, or long-press the chat's title. Browser pages, pages of the app and scripts can get an icon too
7. Long-press AntiGem's app icon to jump straight into your recent chats
8. Added Settings → Home screen: add widgets and icons, widget colors (AntiGem theme or wallpaper), background opacity, and an option to hide chat names
9. Home-screen scripts, like Termux:Widget: run your ~/.shortcuts scripts from the Scripts widget, a home-screen icon or "AntiGem script" in your launcher's widget list (Settings → Home screen). Scripts can stay in ~/scripts through a link, get their own icons from ~/.shortcuts/icons, and work in the Ubuntu chroot too
10. Scripts can also go in the AntiGem icon's long-press menu, and on Android 11+ be Device controls buttons that show when a background script is done
11. Your AntiGem files now show up in Android's file picker and Files app, so other apps can open and save them. The Ubuntu chroot's home folder shows up too. Turn it on or off in Settings → Files in other apps
12. Added Settings → Troubleshoot: check the bridge, agents, ports and logs, and share a report
13. Added Settings → Pets: Gemmy now has 7 friends: Kitsu the nine-tailed fox, Frost the polar bear cub, Beep the robot, Mochi the cat, Cinder the baby dragon, Mist the ghost and Lotl the axolotl. Each has its own reactions, a signature move and a favourite treat
14. Added the Discord theme: Discord's dark look with deep greys and a blurple accent. It's now the default dark theme, followed by Obsidian and Midnight Aurora (a dark theme you already picked stays)
15. Added Settings → Language: make your own language for the app, edit its texts, and import, export or share language files. Switching languages changes the app at once, no restart
16. Added Get more languages in Settings → Language: download languages made by people who use AntiGem from the AntiGem Languages repository on GitHub. They show who made them and get updates right in the app. The app itself now ships only English
17. Downloaded languages can't be edited, so an update never overwrites your changes: duplicate one to change it
18. Name & details of your own language lists everyone who made it (with GitHub usernames), plus a description and a variant like Formal
19. Added Send to the community in a language's ⋮ menu: share a language you made so everyone can download it
20. AI agents can translate the app for you with the new Language MCP server (in each agent's MCP settings), and list and download community languages; you watch the app change while they work
21. Added a sessions drawer to the terminal, like Termux: swipe right from the left edge to switch, rename or close sessions (each has Rename and Close buttons), show the keyboard, start a new session or open terminal settings. With gesture navigation, choose where on the left edge the swipe works (top, middle or bottom)
22. The terminal's floating session pill is now off by default (turn it on in Settings → Terminal)
23. Terminal: change the extra keys above the keyboard (more rows, any keys, a ☰ key for the sessions menu, swipe-up keys, macros) and the CTRL shortcuts for sessions in Settings → Terminal → Extra keys and shortcuts. Your Termux settings can be imported
24. Swipe the terminal's extra-keys bar sideways for a text box where any keyboard works fully (Bangla/Japanese drafts, suggestions, voice typing)
25. The terminal keyboard now shows its toolbar and clipboard. For keyboards that misbehave there, turn on Character-Based Input in Settings → Terminal
26. Pasting into the terminal from the keyboard is now one quick paste instead of typing every character, and pasted lines aren't run one by one
27. Renaming a tmux session also renames its tmux window, so the name stays after reconnecting
28. With the Termux-style terminal icon, Recents now shows the terminal with the Termux icon and name
29. Fixed words lost when typing in the terminal with phonetic or Japanese keyboards, Bangla/Hindi marks shown as <09cd> in zsh, and fast typing getting scrambled in SSH/tmux terminals
30. Fixed the terminal keyboard sometimes not opening on tap (quick double taps, older Android); the sessions drawer also has a button to show it
31. Fixed SSH terminals skipping the server's host key check and your saved SSH key when opening or closing remote tmux windows
32. Fixed termux-tts-speak staying silent on its first text
33. Fixed crashes when the terminal starts on Android 8 and when opening a new terminal session
34. Added on/off switches for each skill, MCP server and plugin of Antigravity, Claude Code, Codex and OpenCode: turn one off without removing it
35. Antigravity: when a model's weekly limit is used up, the chat shows "7d 0%" instead of the 5-hour share, which could still read 100% while the model can't run
36. Added a Switch account button for Antigravity in the accounts dialog (tap your profile): save, switch, add or delete accounts without opening Settings
37. Antigravity subagent chats now sit under the chat that started them, and opening a chat no longer unfolds its subagents
38. Claude Code subagents can now be renamed, deleted and exported too
39. Antigravity cloud agents: fixed attachments (files up to 20 MB) and the chat list
40. Added provider chips to the Claude Code and OpenCode model pickers, to find a provider's models in one tap
41. "Clauding" now shows only in Claude Code chats while the agent works
42. Signing out of Antigravity, Claude Code or Codex now asks you to confirm first
43. Jarvis: approve a command by voice ("yes, run it"), see everything Jarvis approved for you, and it asks before switching Claude Code to a mode that asks you less
44. Fixed Claude Code sometimes losing the last reply or error line at the end of a turn
45. Fixed exporting and sharing OpenCode chats from the chat list ("conversation not found")
46. Fixed undoing the first message of an Antigravity chat leaving the input box empty, and attachments going missing when editing an Antigravity message
47. Fixed Antigravity sometimes failing to start with "text file busy"
48. Fixed huge agent error messages crashing the chat
49. Web pages in chat can now be sites made of several files (HTML, CSS, JS) or a page saved on the phone, and the new /playground command makes live HTML/CSS/JS pages
50. Long chats full of images use much less memory: pictures and voice notes are kept as files instead of in memory
51. Chats open faster and stay smooth: the message list is built in the background, scrolling no longer redraws the whole screen, and home-screen widgets no longer slow the chat while an agent is answering
52. The chat keeps following the agent when it asks for approval
53. Fixed voice messages in chat sometimes playing the wrong recording
54. The IDE can show Markdown files as a formatted preview and preview HTML files, and a path bar shows the open file's full path with its folders
55. Added Go to Line in the IDE's editor menu
56. The IDE's file tree now reads a folder only when you open it, so big projects open fast and use much less memory, and it updates by itself while the sidebar is open: new, deleted and renamed files show up within a few seconds
57. Fixed the phone freezing when opening a very big file in the IDE. Files too big for it (text over 5 MB, pictures over 15 MB) are refused before anything is downloaded, with a Share button to open them in another app
58. The IDE now asks before opening a file that isn't text, before downloading it
59. The file open in the IDE now reloads only when it changed on disk, instead of being downloaded again every few seconds
60. Tapping another file while one is still opening in the IDE now cancels the first one, and the file being opened shows a spinner
61. Saving a file in the IDE now keeps its permissions (scripts stay executable), and moving a folder into its parent folder no longer deletes it
62. Loading spinners in the IDE's file tree and when opening the terminal now show only when loading is actually slow, instead of flashing every time
63. Fixed a strip of a different color next to the IDE's sidebar and behind the status bar
64. Fixed Notes not scrolling to the cursor when you move it with the keyboard's arrow keys (Gboard, Ridmik), and note text no longer hides behind the keyboard
65. AntiGem now checks free storage before installing the Linux environment, Android dev tools, REA, the desktop or an app update, and tells you how much to free up instead of failing halfway
66. Running out of storage during an install now says so clearly, and the half-finished install is removed so it doesn't keep the phone full
67. Fixed AntiGem crashing when the phone's storage is full
68. Commands and scripts now show a clear message when the local environment isn't installed yet, instead of failing
69. More security: plugins ask before every install and update, other apps can no longer make AntiGem open its private files, and home-screen shortcuts and widgets are signed (Settings → Home screen → Link key)
70. Plugins in /sdcard/antiGem/extensions no longer load, because any app could put code there: install them again in Settings → Plugins
71. Backups without "include secrets" now leave out SSH keys, API keys, logins and shell histories, and crash reports hide paths, addresses and tokens before you see or send them
72. Added a Phone tools key in Settings → Where agents run: make a new key if you think yours leaked. On servers, the bridge token no longer shows in the process list
73. Wireless debugging that AntiGem turned on now turns itself off after 10 idle minutes, and a changed SSH host key now shows the new key's fingerprint
74. Better TalkBack and keyboard support across the app: labelled buttons and keys, show/hide password buttons, and hidden pages are no longer read out
75. TalkBack in chat: it says when a reply is finished, when the agent needs your approval or asks a question; your prompts are headings so you can jump between them; scrolling up stops following the agent; numbered and checklist items are read as one item each; choices and tabs say which one is selected; sign-in, setup and more screens read clearly
76. Better Android 7 support: Java file features missing on Android 7 now come with the app
77. Fixed the app icon on Android 7: it showed as a big dark square, now it's a rounded icon the same size as other apps
78. Fixed connection (SSL) errors and a crash on Android 7 and 7.1
79. Fixed the app showing its bridge offline on mobile data with a carrier proxy
80. Fixed a crash when changing the app's language while an agent was working
81. Fixed crashes when coming back to the app, in app previews, in the chat list when the same chat showed up twice, in half-open bottom sheets, and when dragging something onto a page in the browser
82. Settings: removed the On/Off badges next to switches (the switch already shows it), and long names no longer push the switch off the screen
83. Beta updates now turn off by themselves once the next stable version is installed; turn them on again in Settings → Updates

## 2.0.5-beta.11 (beta) · 2026-11-28

1. Home-screen scripts, like Termux:Widget: run your ~/.shortcuts scripts from the Scripts widget, a home-screen icon or "AntiGem script" in your launcher's widget list (Settings → Home screen). Scripts can stay in ~/scripts through a link, get their own icons from ~/.shortcuts/icons, and work in the Ubuntu chroot too
2. Scripts can also go in the AntiGem icon's long-press menu, and on Android 11+ be Device controls buttons that show when a background script is done
3. Terminal: change the extra keys above the keyboard (more rows, any keys, a ☰ key for the sessions menu, swipe-up keys, macros) and the CTRL shortcuts for sessions in Settings → Terminal → Extra keys and shortcuts. Your Termux settings can be imported
4. Beta updates now turn off by themselves once the next stable version is installed; turn them on again in Settings → Updates
5. Fixed the home-screen widgets all turning into the Chats widget after a while
6. The Scripts widget shows long script names in full when it's narrow
7. Antigravity cloud agents: fixed attachments (files up to 20 MB) and the chat list
8. Fixed a crash on long press in Private Space, and a crash when dragging something onto a page in the browser

## 2.0.4 · 2026-11-28

1. Added Shizuku and root next to ADB: choose how agents reach your phone in Settings → ADB Connect. Agents use adb, Shizuku (rish) or root only when you ask
2. ADB Connect now reconnects a paired phone by itself when you open it or tap refresh
3. Fixed Antigravity sign-in: when your Google account isn't allowed, the app now shows why instead of waiting forever
4. Fixed OpenCode custom providers whose models didn't show up in the model list or in chat (newer OpenCode versions)
5. Redesigned OpenCode's custom provider editor: full screen, fast with hundreds of models, with search, filters and select all
6. Added Images, Reasoning and Tools switches for each model of an OpenCode custom provider; "Fetch from endpoint" fills them in from the endpoint, Ollama or models.dev
7. Added Effort and Thinking controls to OpenCode chats for models that support them, and a warning when you attach an image to a model that can't read images
8. Added a "Fold after" option for grouped agent steps: how many steps fold into one pill (2 by default)
9. Agent memory is now on by default; saving chats for agents to look up is now off by default
10. Added Settings → Updates: get beta updates, and choose how often AntiGem checks for updates in the background
11. Fixed the app not starting on Android 7 and 8
12. Back on the main chat screen now moves AntiGem to the background instead of closing it
13. Fixed a crash on the Claude Code and Codex Plugins pages when the same plugin was installed more than once
14. Added a Discord community link in Settings → About

## 2.0.4-beta.2 (beta) · 2026-11-28

1. Fixed OpenCode custom providers whose models didn't show up in the model list or in chat (newer OpenCode versions)
2. Added Images, Reasoning and Tools switches for each model of an OpenCode custom provider
3. "Fetch from endpoint" now detects which models read images, think or use tools (from the endpoint, Ollama or models.dev)
4. Redesigned the custom provider editor: full screen, fast with hundreds of models, with search, filters and select all
5. Added Effort and Thinking controls to OpenCode chats for models that support them
6. The chat now warns when you attach an image to an OpenCode model that can't read images
7. Fixed the app not starting on Android 7 and 8
8. Back on the main chat screen now moves AntiGem to the background instead of closing it

## 1.1.2 · 2026-11-08

1. CineCode AI v1.1.2 का नया सुरक्षित Signed APK अपडेट
2. बग्स और क्रैश होने की समस्याओं को ठीक किया गया
3. टर्मिनल और कोडिंग फीचर्स में सुधार
4. ऐप की परफॉर्मेंस और स्पीड को बेहतर किया गया

## 1.0.19 · 2026-11-08

1. Added notes and todos in the app(see in floating one) and its mcp
2. Fix bug of copying on expand of code causing crash
3. Added video better preview support
