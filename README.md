# Mockingbird

**AI mock interviews that feel like the real thing.** Set up the companies you're targeting and their interviewer
panels, upload your resume, and step into a video-call style room where AI interviewers ask you questions out loud,
dig into your answers with follow-ups, ask you to sketch designs on a shared whiteboard or write code in a shared
editor, and finish with a scored, hiring-committee style report and a personal study guide.

> [!WARNING]
> **Vibe-coded: use with care.** This project was built largely by prompting an AI coding assistant, not through a
> conventional design-and-review process. It has automated tests, but it has not been security-audited, load-tested or
> reviewed for production use. Expect rough edges and bugs. It is meant for **local, personal use** on your own
> machine: the API has no authentication, so don't expose it to a network.
>
> Things to keep in mind:
> - **Cost:** every interview makes several paid calls to your AI provider (Anthropic or OpenAI). Keep an eye on your
>   usage. Voice uses Azure AI Speech: create it on the **free (F0) tier**, which should be enough for personal practice
>   and costs nothing (it has monthly limits; past them, speech stops working until the next month rather than
>   charging you).
> - **Your data:** your resume, job descriptions and answers are sent to your AI provider to run the interview, and
>   stored unencrypted in a local database (`backend/data/`).
> - **AI feedback is not ground truth:** scores, feedback and model answers come from a language model and can be
>   wrong or inconsistent. Treat them as practice aids, not as a prediction of how a real interview will go.
>
> Provided as is, without warranty (see [LICENSE](LICENSE)). Review the code before relying on it.

## Features

All screenshots use fictional demo companies, interviewers and a fictional candidate.

### Companies and interviewer personas

Add the companies you're preparing for, each with what its interviews focus on, and a panel of interviewers with their
own title, seniority, expertise, interviewing style, voice and photo. For each interview the AI reads your resume, the
role, the job description and the round, picks the best-fitting interviewers from the company and decides who asks
what. The lead opens the interview (and asks your introduction, if you want one), and each topic goes to whoever knows it best.

A fresh install comes with Google, Meta, Amazon, Apple and Netflix ready to use, each with ten interviewers of
different roles, seniority and accents, so you can start interviewing straight away. The interviewers are fictional,
and the app isn't affiliated with any of these companies. Edit or delete them like any other.

![Company page](docs/screenshots/company.jpg)

### Candidates

Enrol up to three candidates, each with their own resume (read into text once, when uploaded), interviews,
dashboard and solved problems. The candidate switcher in the header changes everything at once: the interview
lists, the Dashboard, the Problems page, who the start form starts an interview for, and whose interviews Nikolai
talks about.

![Candidates](docs/screenshots/candidates.jpg)

### Rounds and focus topics

Pick the company and format, choose a standard round, a system design round (one system to design: browse the built-in catalog of 40 classic problems by topic and choose one, ask Nikolai for one by name, e.g. "URL shortener" or "WhatsApp", or let the app pick one, on a topic if you like and run in four timed steps: clarify the requirements, high-level design on the whiteboard, deep dive, wrap-up; the interviewer answers your questions from a hidden brief with consistent numbers, and the report scores each step and names any red flags) or a coding (DSA) round (2 algorithm
problems by default: each shown in full beside the code editor, with worked examples, Excalidraw-style diagrams and
constraints, the class and method already written out, a **Run** button that runs your code against the examples, and
hidden tests run on submit so the interviewer knows whether it works; you can browse the built-in catalog of about 450 classic problems by concept and difficulty and choose them, or let the app pick them, never one you scored 6/10 or more on (or passed every test of) in the last 3 months, nor one you were asked in the last week), how many questions and whether to start with an introduction (off by default), name
the round you're practising (say "Onsite: system design"),
describe how it runs, and optionally restrict it to focus topics (one per main question at most, up to 8) from a
built-in catalog or your own. You get a per-topic breakdown at the end. Every main question is written before you
start, so a reattempt can ask exactly the same ones; after each answer the interviewer scores it and either probes
deeper with a follow-up or moves on.

![Start an interview](docs/screenshots/start-interview.jpg)

### Video-call interview room, hands-free

A lobby to check your camera and meet the panel, then everyone in equal tiles (click one to spotlight that
person), a live transcript, per-question and total timers (with a notice once you pass the interview's planned
length: 12 minutes per standard question, 30 per coding problem, 60 for system design), skip, and end at any time.
Interviewers speak their questions (Azure AI Speech, a distinct voice each, matching their gender and origin: Indian
interviewers speak Indian English, others their region's English or an accent of their background). Answer by voice and your answer is sent
after a pause you choose (3 to 60 s), so you practise talking without long silences. Typing always works too.

![Interview room](docs/screenshots/interview-room.jpg)

### Shared whiteboard

An Excalidraw board with a palette of basic, flowchart and sequence diagram shapes, system-design components and
well-known tools, plus the official AWS, Azure and
Google Cloud architecture icons for the most-used services, downloaded on first start (see
[Third-party assets](#third-party-assets)). The **Components** palette has Core, AWS, Azure and GCP tabs, grouped by
category with search: click a component to drop it in the middle of the board or drag it into place, and connect
components with arrows. **Clear** empties the board in one undoable step. Your drawing goes to the interviewers with
your answer, and they read it together with what you said. **Whiteboard** in the gear menu opens the same board full
window for practising on your own; each tab has its own board, and refreshing the page clears it.

![Whiteboard](docs/screenshots/whiteboard.jpg)

### Code editor

Write Java, Python or SQL (CodeMirror, with highlighting and optional autocomplete) when a question calls for code.
The question sits at the top of the editor as a comment, your code goes to the interviewers with your answer, and
follow-ups can ask you to change it. Java compile errors and Python syntax errors are underlined as you type. In a
coding round a console under the editor shows the example test cases; **Run** (`Ctrl`/`Cmd` + `'`) runs your code
against them and shows each case's output, what it printed, errors and timing. Submitting runs every test, hidden
ones included, and the interviewer sees the result (e.g. "7 of 9 passed, fails on empty input"). The tests are
checked against the problem's reference solution, which you never see. Code runs in a locked-down throwaway Docker container
(no network, read-only, memory, process and time limits); without Docker it runs as a local process.

![Code editor](docs/screenshots/code-editor.jpg)

**The interviewer judges from real results, not guesses.** Every problem's definition comes with its test cases,
inputs and expected outputs that cover its edge cases (empty and single-element inputs, duplicates, extremes, large
inputs). While you code, **Run** checks your code against the examples. When you submit, the app runs it against
every test case in the definition, hidden ones included, and the interviewer judges from exactly those results: which
cases pass and which fail. It never makes up inputs of its own, so there's nothing to argue about: code that passes
them all is correct, and a failing case is named, not guessed.

![Test results on submit](docs/screenshots/test-results.jpg)

### Coding problem catalog

About 450 classic interview problems, listed by name, difficulty and concept (no problem text is copied from
anywhere). Each problem's full write-up (statement, examples with diagrams, constraints, method signature, visible
and hidden tests and a reference solution) ships with the app, already written and checked by running the reference
solution against its own tests, for every one of the 455 problems in the catalog. Planning a coding round therefore
costs no tokens at all. Problems you add to the catalog yourself are written up by the AI the first time they're
used, checked the same way and stored, so later interviews reuse them for free. Pick them yourself by concept and
difficulty, or let the app pick ones the company is known to ask that you haven't solved well recently.

![Catalog browser](docs/screenshots/catalog-browser.jpg)

### Detailed report

An overall score out of 100 (the average of the main questions' overall scores,
for that attempt alone; once retaken, an **overall across attempts** counts each question at its best), then four tabs: **Summary** (a hiring-committee style
assessment, strengths, things to improve and, for system design, scores by phase and red flags), **Full Report**
(every question with your answer (and drawing or code), its score and feedback, each follow-up's score, and an
overall score for the whole discussion of the question), **Scores By Topic** (per-topic min/max/last scores) and
**Token Usage** (the AI tokens that attempt used).

![Report](docs/screenshots/report-summary.jpg)

![Full report](docs/screenshots/report-topics-questions.jpg)

### Ask Nikolai study guides

On any question, see your answer next to a first-person model answer built from your resume, plus a prioritised
reading list tied to the gaps in your answer.

![Ask Nikolai](docs/screenshots/ask-nikolai.jpg)

### Interviews, dashboard and reattempts

The landing page lists every past interview with its round type (Standard, Coding or System Design), score,
questions attempted and time spent. Interviews still in progress have their own tab, each showing the question
you're on and your time against the planned length, ready to resume. Retake any interview
with the same questions and compare scores with your previous attempt, question by question. The **Dashboard** (gear menu)
shows your average score on every topic as a bar chart, one tab per round type (standard, coding, system design;
system design also by phase), weakest first. **Problems** (gear menu) lists the coding and system design catalogs
on two tabs, with a green tick on every problem you have solved and how many you have solved per difficulty; open
one and **Practice in interview** sets up a round with it. Each tab also has a reference page with 10 practice
questions: a Big O cheat sheet, and a back-of-the-envelope estimation page.

![Interviews](docs/screenshots/interviews.jpg)

![Interviews in progress](docs/screenshots/interviews-in-progress.jpg)

![Dashboard](docs/screenshots/dashboard.jpg)

![Problems](docs/screenshots/problems-coding.jpg)

### Nikolai, your coach

A friendly in-app assistant (a Russian career coach persona, voiced) who can list and add companies and interviewers,
read any past interview in full (answers, code, scores and feedback) to coach you on it, add candidates and read or
replace their resumes, and start
an interview for you, by chat or voice. Ask him to explain an architecture ("how does a URL shortener work?") and he
draws it on the whiteboard step by step as he talks. He also draws UML sequence diagrams ("walk me through an OAuth
login": lifelines, activation bars, alt/loop fragments, notes) and flowcharts ("how does a token bucket decide?":
start/end ovals, decision diamonds, loops), laid out for him by the app; with the whiteboard open he can see your own
drawing and review it. He can also open the Big O cheat sheet or the back-of-the-envelope estimation page for you.

![Nikolai](docs/screenshots/nikolai.jpg)

### Preferences

Light or dark theme (dark mode uses the logo's orange as its accent), Nikolai's voice, dictation through Azure or
Whisper, the hands-free pauses and code suggestions, saved in your browser.

![Preferences](docs/screenshots/preferences.jpg)

![Dark mode](docs/screenshots/dark-mode.jpg)

### Billing

Every AI call's tokens (input, cached, output) with its model and date, in a ledger of their own that keeps the
numbers after an interview is deleted. The **Billing** page (gear menu) charts tokens per day for interviews, Nikolai
and problem write-ups, and lists them per interview attempt, by model and by activity; each report shows its own
usage on its **Token Usage** tab, with tokens per question and per answer in the full report.

![Billing](docs/screenshots/billing.jpg)

### And also

- **MCP server.** The same actions Nikolai uses are exposed over the Model Context Protocol, so Claude Code or any MCP
  client can drive the app.
- **Choice of AI provider.** Anthropic Claude (default) or OpenAI, including OpenAI-compatible servers such as a local
  Ollama or vLLM.
- **Private by design.** Everything (candidates and their resumes, companies, interviews) stays in a local database on your machine. The
  camera preview never leaves the browser, and API keys stay on the backend.

**New here? Read the [User guide](docs/USER_GUIDE.md)** for a step-by-step walkthrough.

## Quick start

### With Docker (simplest)

All you need is [Docker](https://docs.docker.com/get-docker/) with Compose. Set two keys, in your shell or in a
`.env` file (copy `.env.example`):

```bash
git clone https://github.com/amitt00r/mockingbird.git
cd mockingbird
cp .env.example .env      # then fill in ANTHROPIC_API_KEY (required) and AZURE_SPEECH_KEY (optional, voice)
docker compose up -d --build
```

Open **http://localhost:5173**. The backend container runs coding-round code in throwaway sandbox containers on
your Docker through the mounted Docker socket, which gives it control of your Docker; set `CODE_RUNNER_MODE=local`
to run code inside the backend container instead. To use OpenAI, comment out the Claude lines in
`docker-compose.yml` and uncomment the OpenAI ones. Data is kept in the `data` volume (`docker compose down -v`
deletes it). The Speech region defaults to `eastus` (`AZURE_SPEECH_REGION`), and the API is also on
`localhost:8888` for MCP clients (`claude mcp add --transport http interview-me http://localhost:8888/mcp`).

### Without Docker

#### Prerequisites

- Java 21 and Maven 3.8+
- Node.js 20.19+ (or 22.12+) and npm
- An API key for [Anthropic](https://console.anthropic.com/) (default) or [OpenAI](https://platform.openai.com/)
- Optional, to run code in coding rounds: [Docker](https://docs.docker.com/get-docker/) (the backend pulls
  `eclipse-temurin:21-jdk` and `python:3.12-slim` in the background on first start). Without Docker, code runs as
  local processes with the backend's JDK and your `python3`, with time limits but no isolation
- Optional, for voice: an [Azure AI Speech](https://learn.microsoft.com/azure/ai-services/speech-service/) resource
  on the **free F0 tier**, which should be enough for personal use

#### Run

```bash
git clone https://github.com/amitt00r/mockingbird.git
cd mockingbird
export ANTHROPIC_API_KEY=sk-ant-...         # required (or use OpenAI, see Configuration)
export AZURE_SPEECH_KEY=...                 # optional, enables voice
export AZURE_SPEECH_REGION=eastus           # optional, the Speech resource's region

./start.sh                                  # Linux and macOS
# start.cmd, or .\start.ps1 from PowerShell  # Windows
```

The start script starts the backend, waits until it answers, then starts the frontend; Ctrl+C stops both. Open
**http://localhost:5173**. Backend output goes to `logs/backend.log`.

Or run the two halves yourself:

```bash
cd backend && mvn spring-boot:run           # http://localhost:8888
cd frontend && npm install && npm run dev   # http://localhost:5173, proxies /api to the backend
```

A fresh install already has five starter companies (Google, Meta, Amazon, Apple, Netflix) with ten interviewers each,
so you can start an interview right away; add your own companies too (see the [User guide](docs/USER_GUIDE.md#2-set-up-a-company-and-its-interviewers)).

## Configuration

Settings live in `backend/src/main/resources/application.yml` and are read from environment variables.

### AI provider

`app.ai.provider` selects the provider, and only that provider's block is used. The backend refuses to start if the
selected provider has no API key.

```yaml
app:
  ai:
    provider: anthropic        # anthropic | openai
    anthropic:
      api-key: ${ANTHROPIC_API_KEY:}
      main-model: ${ANTHROPIC_MAIN_MODEL:claude-sonnet-5-6}
      efficiency-model: ${ANTHROPIC_EFFICIENCY_MODEL:claude-haiku-5-5}
    openai:
      api-key: ${OPENAI_API_KEY:}
      base-url: ${OPENAI_BASE_URL:}   # e.g. http://localhost:11434/v1 for Ollama
      main-model: ${OPENAI_MAIN_MODEL:gpt-5.1}
```

To use OpenAI on your machine without editing the main file, use the `local` profile, which switches to OpenAI:

```bash
export OPENAI_API_KEY=sk-...
cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=local
```

| Property | Default | Meaning |
|---|---|---|
| `app.ai.provider` | `anthropic` | `anthropic` or `openai` |
| `app.ai.<provider>.api-key` | `ANTHROPIC_API_KEY` / `OPENAI_API_KEY` | API key of the selected provider (required) |
| `app.ai.<provider>.base-url` | provider's public API | A proxy, or any OpenAI-compatible server (`ANTHROPIC_BASE_URL` / `OPENAI_BASE_URL`); its models must accept `reasoning_effort`, which every request sends |
| `app.ai.openai.organization` | none | OpenAI organization (`OPENAI_ORG_ID`) |
| `app.ai.<provider>.main-model` | `claude-sonnet-5-6` / `gpt-5.1` | Model for everything the interview's quality depends on: planning, scoring answers, the final evaluation, study guides, coding problem write-ups, reading resumes and Nikolai (`ANTHROPIC_MAIN_MODEL` / `OPENAI_MAIN_MODEL`) |
| `app.ai.<provider>.efficiency-model` | `claude-haiku-5-5` / `main-model` | Cheaper model for routine calls: choosing the panel and listing a resume's names for dictation (`ANTHROPIC_EFFICIENCY_MODEL` / `OPENAI_EFFICIENCY_MODEL`) |
| `app.ai.<provider>.quick-timeout-seconds` / `thorough-timeout-seconds` | `90` / `300` | Time limit for one attempt of a quick call (choosing the panel, scoring each answer, Nikolai) / a thorough one (planning, the final evaluation, study guides, coding problem write-ups) |
| `app.ai.<provider>.max-retries` | `2` | Retries of a failed request (rate limits, server errors, timeouts) before the error is shown |
| `app.ai.max-tokens-per-interview` | `5000000` | Safety limit: once an interview's AI calls have used this many tokens (cached input included), the next answer ends it with the final evaluation. `0` turns it off |
| `app.ai.max-questions` | `5` | Default main questions (after the introduction) for a standard interview started without a count, e.g. by Nikolai or MCP; the start dialog lets you choose 1-10 |
| `app.ai.max-follow-ups` | `2` | Follow-ups allowed per main question (coding and system design rounds ignore it: the AI asks as many as each problem needs, up to a safety limit of 12 and 30) |
| `app.problems.catalog` | `classpath:problems/catalog.json` | The coding problem catalog (names, difficulty, concepts, company tags) coding rounds pick from |
| `app.ai.panel-size` | `3` | Interviewers on a panel (capped by the company's interviewer count, minimum 2) |
| `app.code-runner.mode` | `auto` | Where coding-round code runs: `auto` (Docker when it's running, else local processes), `docker`, `local` or `off` (`CODE_RUNNER_MODE`) |
| `app.code-runner.java-image` / `python-image` | `eclipse-temurin:21-jdk` / `python:3.12-slim` | Docker images for Java and Python runs |
| `app.code-runner.timeout-seconds` | `15` | Time limit for compiling and running all tests of one run |
| `app.code-runner.memory-mb` | `512` | Container memory limit |
| `app.code-runner.work-dir` | `./data/code-runs` | Where each run's files are written (deleted after); must be a folder Docker can mount |

The prompts are written for Claude; other models work but may phrase and score differently. Claude Sonnet 5.6 is the
default main model, with Claude Haiku 5.5 for the routine calls; `ANTHROPIC_MAIN_MODEL=claude-opus-5-6` (which
needs 30-day data retention on your Anthropic account) gives the most careful planning and scoring at about twice the price per token (input included, which dominates here since every call
resends the resume and transcript, though mostly from the prompt cache) and is slower.
The app logs each AI call's token usage (uncached input, cache reads and writes, output) and each interview's
totals when it ends, so you can compare an interview on each.

### Voice

Voice uses [Azure AI Speech](https://learn.microsoft.com/azure/ai-services/speech-service/). In the Azure portal,
create a **Speech** resource and pick the **Free F0** pricing tier: it should comfortably cover personal practice,
and you aren't charged. The free tier has monthly limits on speech-to-text hours and text-to-speech characters (see
[Speech pricing](https://azure.microsoft.com/pricing/details/cognitive-services/speech-services/)); if you hit them,
voice stops until the next month and the room still works by typing. You can have one free Speech resource per
subscription. Copy its key and region from **Keys and Endpoint**:

| Variable | Meaning |
|---|---|
| `AZURE_SPEECH_KEY` | Azure AI Speech key. Without it the room runs text-only |
| `AZURE_SPEECH_REGION` | The Speech resource's region, e.g. `eastus` |

The key stays on the backend: all speech goes through it. Voices are synthesised there and streamed to the browser
as audio, and dictation streams your microphone to the backend over a WebSocket, which passes it to Azure or Whisper
and sends the text back. Both dictation services work the same way and are told the same words to listen for (Azure
as a phrase list, Whisper as a prompt; see below).

#### Dictation with Whisper

Your speech can be transcribed by your own [Whisper](https://github.com/openai/whisper) server instead of Azure. It must
speak the [Wyoming protocol](https://github.com/OHF-Voice/wyoming), as `wyoming-mlx-whisper` (Apple silicon) and
`wyoming-faster-whisper` do; for example:

```bash
uvx --python 3.12 wyoming-mlx-whisper --uri tcp://127.0.0.1:10300 --model mlx-community/whisper-large-v3-turbo --language en
```

Then choose **Whisper** under **Dictation** on the Preferences page; it takes effect the next time the mic opens, without
a restart. The server's URL, and the default for browsers that haven't chosen, are set in
`backend/src/main/resources/application.yml` or with the variables:

```yaml
app:
  speech:
    speech-to-text-provider: whisper     # whisper (default) | azure | parakeet
    text-to-speech-provider: azure       # azure (default, the only one so far)
    whisper:
      url: tcp://localhost:10300
```

| Property | Variable | Default | Meaning |
|---|---|---|---|
| `app.speech.speech-to-text-provider` | `SPEECH_TO_TEXT_PROVIDER` | `whisper` (Docker: `azure`) | What transcribes your microphone until you choose in Preferences: `whisper`, `azure` or `parakeet` (below). Whisper is the default because it is given the interview's vocabulary: in a test reading coding and system design sentences it wrote 81% of the technical terms right, Azure 81%, Parakeet 55% |
| `app.speech.text-to-speech-provider` | `TEXT_TO_SPEECH_PROVIDER` | `azure` | What speaks the interviewers' and Nikolai's lines. Separate from dictation, so any voice provider works with any dictation provider; Azure is the only one so far |
| `app.speech.whisper.url` | `WHISPER_URL` | `tcp://localhost:10300` | The Whisper server (with Docker: `tcp://host.docker.internal:10300`, which must listen on more than loopback on Linux) |
| `app.speech.whisper.language` | `WHISPER_LANGUAGE` | `en` | Language you speak; blank leaves it to the server |
| `app.speech.whisper.timeout-seconds` | | `60` | How long to wait for one phrase |
| `app.speech.dictation.chunk-seconds` | `DICTATION_CHUNK_SECONDS` | `5` | While someone keeps talking, about how often what was said is checked and transcribed, at the nearest short pause (at least 3; Whisper and Parakeet). A long pause ends a chunk sooner |
| `app.speech.dictation.max-chunk-seconds` | `DICTATION_MAX_CHUNK_SECONDS` | `8` | Without a short pause a chunk is cut here (at most 28), and the next one repeats its last second; words in both are written once |
| `app.speech.dictation.log` | `DICTATION_LOG` | `true` | Keep each chunk's audio (as cut and as sent) and text in `backend/data/dictation-log`, one folder per dictation with a `chunks.jsonl`, to see where words get lost. These are recordings of whoever dictates: they stay on this machine, only the last 20 dictations (200 MB) are kept, and `false` turns it off |
| `app.speech.voice-profile.threshold` | `VOICE_PROFILE_THRESHOLD` | `0.35` | For candidates with a voice profile (optional, on the candidate form; Whisper and Parakeet only): how alike a voice must be to count as theirs (0-1). Raise it if other people still get transcribed, lower it if the candidate's own words are dropped |
| `app.speech.whisper.voice-detection` | `WHISPER_VOICE_DETECTION` | `true` | Check each phrase with the bundled [Silero VAD](https://github.com/snakers4/silero-vad) model and send Whisper only the speech in it, since Whisper makes up words ("Thank you.") for silence and noise |
| `app.speech.whisper.voice-threshold` | `WHISPER_VOICE_THRESHOLD` | `0.65` | How sure the detector must be that a moment is speech (0-1): raise it if noise still gets transcribed, lower it if quiet words are dropped |
| `app.speech.whisper.voice-above-background` | `WHISPER_VOICE_ABOVE_BACKGROUND` | `4.0` | How many times louder than the rest of the phrase speech must be: you are close to the microphone, a TV or people across the room are not. Raise it if background voices still get transcribed, lower it if you speak softly and words are dropped. Clear speech close to the microphone is kept in a noisy room whatever this says. `logging.level.com.mockinterviewer.speech.VoiceActivityDetector=DEBUG` logs each phrase's levels to tune it |

Whisper only listens: the interviewers' and Nikolai's voices still need the Azure key. Without one, you read the
questions and can still answer by voice. Whisper transcribes a phrase once you pause (the backend cuts the stream at
pauses), so the text appears phrase by phrase rather than word by word as with Azure. Before each phrase it is told the words likely to come up: in coding rounds the
algorithm and data-structure words it tends to mishear (Dijkstra, Kahn's algorithm, deque, memoization, O(n log n)…),
in system design rounds the design words (idempotent, geohash, quadtree, fan-out on write, write-ahead log…),
the question you are answering, the interviewers' and company's names (talking to Nikolai: his name and every company
in the app), and the names from your resume (the companies you worked at, projects, tools), which the AI lists once
per resume the first time you dictate. This needs a server that reads Wyoming's `initial_prompt` per request, as
`wyoming-mlx-whisper` does; others still work, just without it.

#### Dictation with NVIDIA Parakeet

[Parakeet](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3) is NVIDIA's speech recognition model; it writes
punctuation and capitals itself. The model runs in its own container and the backend calls its HTTP API
(`POST /v1/audio/transcriptions`, which NVIDIA's NIM containers and the community builds share), so you choose the
image for your hardware:

| Hardware | Compose profile | Image (variable) | Notes |
|---|---|---|---|
| NVIDIA GPU | `parakeet-gpu` | `nvcr.io/nim/nvidia/parakeet-0.6b-tdt:latest` (`PARAKEET_GPU_IMAGE`) | NVIDIA's own [Speech NIM](https://docs.nvidia.com/nim/speech/latest/asr/deploy-asr-models/parakeet-tdt.html): the most accurate way to run it. Needs the NVIDIA Container Toolkit and an `NGC_API_KEY`; set `PARAKEET_URL=http://parakeet-gpu:9000` and `PARAKEET_LANGUAGE=en-US`. `PARAKEET_NIM_TAGS` picks the NIM's profile (default `type=multi`) |
| Any machine (CPU) | `parakeet` | `ghcr.io/achetronic/parakeet:latest` (`PARAKEET_IMAGE`) | A community ONNX build of Parakeet TDT 0.6B v3 ([achetronic/parakeet](https://github.com/achetronic/parakeet)); on a Mac it runs in Docker's Linux VM, on the CPU |

With `SPEECH_TO_TEXT_PROVIDER=parakeet`, `./start.sh` (and `start.ps1`) runs its container for you with Docker:
NVIDIA's NIM when it finds an NVIDIA GPU and `NGC_API_KEY`, else the CPU image. The container is bound to localhost,
kept between runs (so the model is fetched once) and stopped when the script stops. With Docker Compose:

```bash
SPEECH_TO_TEXT_PROVIDER=parakeet docker compose --profile parakeet up -d --build
SPEECH_TO_TEXT_PROVIDER=parakeet PARAKEET_URL=http://parakeet-gpu:9000 PARAKEET_LANGUAGE=en-US \
  docker compose --profile parakeet-gpu up -d --build
```

Without Docker, set `PARAKEET_URL` to a Parakeet server you run, or choose another service.

Any other image that serves the same API works too (another Parakeet NIM such as
`nvcr.io/nim/nvidia/parakeet-1-1b-ctc-en-us:1.6.3`, or your own build): set the image variable, and `PARAKEET_URL` to
where it listens. Without Docker, run the server yourself and point `PARAKEET_URL` at it.

| Property | Variable | Default | Meaning |
|---|---|---|---|
| `app.speech.parakeet.url` | `PARAKEET_URL` | `http://localhost:5092` (Docker: `http://parakeet:5092`) | The Parakeet server; set it and `start.sh` leaves Parakeet to you |
| `app.speech.parakeet.language` | `PARAKEET_LANGUAGE` | `en` | Sent with each phrase: `en` or `en-US`, `multi` for a NIM's language detection, blank for none |
| `app.speech.parakeet.model` | `PARAKEET_MODEL` | | Sent when set, for servers that host several models |
| `app.speech.parakeet.api-key` | `PARAKEET_API_KEY` | | A bearer token, for servers started with one |
| `app.speech.parakeet.voice-detection` | `PARAKEET_VOICE_DETECTION` | `true` | Trim each phrase to its speech first, as for Whisper (also `PARAKEET_VOICE_THRESHOLD`, `PARAKEET_VOICE_ABOVE_BACKGROUND`) |

Like Whisper, Parakeet's servers transcribe whole recordings (NVIDIA's TDT NIM has only the offline API), so the
backend cuts your speech into phrases at pauses and the text appears phrase by phrase. Parakeet's API takes no
prompt, so it isn't told the interview's names and terms as Whisper is.

Whatever the service, complexity said aloud is then written as you would type it ("Big O of n squared" becomes
O(n²)); nothing else you say is changed.

### Data and storage

| What | Where |
|---|---|
| Database (candidates and resumes, companies, interviewers, interviews) | H2 file in `backend/data/` (delete the folder to reset) |
| Interviewer photos | `backend/data/uploads/` (`app.uploads.dir`); catalog faces in `frontend/public/faces/` |
| Code runs (temporary, deleted after each run) | `backend/data/code-runs/` (`app.code-runner.work-dir`) |
| Company logos | Any image URL, or a file you place in `frontend/public/companies/` and reference as `/companies/<file>` |

`backend/data/` and `frontend/public/companies/` are git-ignored, so your interviews, resumes and logos are never
committed.

## Use with Claude Code (MCP)

The backend serves an MCP server at `/mcp` (local connections only) with tools to list and add companies and
interviewers, list and add candidates and read or replace their resumes, list and read interviews, and start an
interview:

```bash
claude mcp add --transport http interview-me http://localhost:8888/mcp
```

## Development

```bash
cd backend && mvn test              # backend tests (in-memory H2, AI mocked)
cd frontend && npm test             # frontend tests (Vitest, jsdom)
cd frontend && npm run typecheck    # TypeScript checks
cd frontend && npm run build        # production build
```

To run a second frontend against another backend (for example a demo instance), set `BACKEND_URL`:
`BACKEND_URL=http://localhost:18080 npx vite --port 5174`.

Project layout:

- `backend/`: Java 21, Spring Boot 3.5, Spring Data JPA, H2, Anthropic and OpenAI Java SDKs, MCP Java SDK, PDFBox,
  Azure Speech SDK, Spring WebSocket
- `frontend/`: React 19, TypeScript, Vite, Mantine, Excalidraw, CodeMirror

[`CLAUDE.md`](CLAUDE.md) documents the architecture in depth: the interview state machine, how prompts are built,
the whiteboard, the code editor, and so on.

## Third-party assets

The whiteboard's AWS, Azure and GCP tabs use the official
[AWS Architecture Icons](https://aws.amazon.com/architecture/icons/),
[Azure Public Service Icons](https://learn.microsoft.com/azure/architecture/icons/) and
[Google Cloud icons](https://cloud.google.com/icons). Their terms cover creating architecture diagrams, not
republishing the icon sets, so **they are not included in this repository**. Instead they are downloaded from the
vendors' own sites the first time you start the app (about 3 MB, a few seconds), and only the most-used services are
kept:

- `./start.sh` / `start.ps1` do it when the icons are missing (needs Python 3).
- `docker compose up --build` does it while building the frontend image.
- Set `SKIP_CLOUD_ICONS=1` (or `--build-arg SKIP_CLOUD_ICONS=1` for Docker) to skip it. If the download fails, the app
  still starts and only the cloud tabs are empty.

To fetch them yourself, or later:

```bash
cd frontend && python3 -I scripts/import-cloud-icons.py --download
```

Other options (your own downloaded packages, every icon instead of the curated list) are in
[`frontend/public/whiteboard-icons/README.md`](frontend/public/whiteboard-icons/README.md). The Core tab's icons are
AI-generated for this app and ship with it in `frontend/public/whiteboard-core/`.

Interviewers without an uploaded photo get a face from a local catalog of 50 AI-generated professional headshots
(British, American, Indian and Japanese, women and men, late 20s to late 50s), matched to their voice's accent and
gender and to an age that fits their years of experience. None of them is a real person. They were generated with
Google Gemini and ship with the app in `frontend/public/faces/`. Without the catalog, interviewers get illustrated
avatars from [DiceBear](https://www.dicebear.com/). How the set was made, how to make your own and how matching works
are in [`frontend/public/faces/README.md`](frontend/public/faces/README.md).

## License

[MIT](LICENSE)
