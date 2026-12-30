# User guide

This guide walks through Mockingbird from an empty install to your first report. It assumes the app is running at
http://localhost:5173 (see [Quick start](../README.md#quick-start)).

All screenshots use fictional demo companies, interviewers and a fictional candidate.

- [1. Add yourself as a candidate](#1-add-yourself-as-a-candidate)
- [2. Set up a company and its interviewers](#2-set-up-a-company-and-its-interviewers)
- [3. Start an interview](#3-start-an-interview)
- [4. The interview room](#4-the-interview-room)
- [5. Draw on the whiteboard](#5-draw-on-the-whiteboard)
- [6. Write code](#6-write-code)
- [7. Read your report](#7-read-your-report)
- [8. Ask Nikolai for a better answer](#8-ask-nikolai-for-a-better-answer)
- [9. Reattempt and track progress](#9-reattempt-and-track-progress)
- [10. Nikolai, your coach](#10-nikolai-your-coach)
- [11. Preferences](#11-preferences)
- [12. Billing](#12-billing)
- [13. Tips](#13-tips)
- [Troubleshooting](#troubleshooting)

---

## 1. Add yourself as a candidate

Up to three people can practise in one app, each with their own resume, interviews and dashboard. Add them on the
**Candidates** page (the candidate button in the header → **Manage candidates**): a name and a resume (PDF or plain text, up to 10 MB). The resume is
read into text once, when you add it; **View text** shows what the interviewers will read. **Edit** renames a
candidate or replaces their resume (read again; interviews already taken keep the resume they were run with).
**Delete** removes the candidate together with all their interviews; companies, interviewers and the problem
catalogs stay.

![Candidates](screenshots/candidates.jpg)

**Voice profile (optional).** On the same form, turn on **Add a voice profile** and read five sentences in a quiet room.
Dictation then ignores other people talking around that candidate. Each sentence is checked as you read it, and you are asked
to read it again if it was too quiet or noisy. You can add, redo or delete the profile later with **Edit**. The voice is
matched on your own server and the recordings aren't kept. It works with Whisper and Parakeet dictation, not Azure.
Someone talking at exactly the same moment as you can't always be separated.

The candidate button in the header shows who is practising. Switching it switches everything: the interview lists,
the Dashboard, the Problems page, who the start form starts an interview for, and whose interviews Nikolai talks
about.

## 2. Set up a company and its interviewers

Interviews always happen at a company, run by that company's interviewers. A fresh install already has Google, Meta,
Amazon, Apple and Netflix, each with ten fictional interviewers, so you can skip to [starting an interview](#3-start-an-interview)
and come back here when you want your own. They're only added while the app has no companies at all, so once you
delete one it stays deleted. To add a company, open the gear menu in the header and choose **Companies**, then
**Add company**.

![Companies](screenshots/companies.jpg)

Give the company:

- **Name** and **industry**.
- **About**: a sentence or two on what it does. Interviewers use it for context.
- **Interview focus**: what its interviews care about, for example "distributed systems, payment correctness,
  ownership". This shapes every question.
- **Logo URL** (optional): any image URL, or `/companies/<file>` for a file you put in `frontend/public/companies/`.
  Initials are shown otherwise.

Open the company and add its interviewers with **Add interviewer**. Each interviewer is a persona:

- **Name, title and years of experience**: seniority changes how they ask.
- **Expertise**: what they know best. The AI uses this to choose who sits on your panel and who asks which question.
- **Background and style**: how they interview, for example "Socratic; asks you to reason out loud".
- **Voice** (optional): pick one and press **Voice** to hear it. Otherwise a voice matching the first name is chosen.
- **Photo** (optional): upload one when editing. Otherwise the interviewer gets a face from the local face catalog
  that matches their voice's accent and gender and looks about right for their years of experience (or an illustrated
  avatar if there's no face catalog).

![Company page](screenshots/company.jpg)

Add at least one interviewer for one-on-one interviews and two or more for panels. A richer roster (a hiring manager,
a staff engineer, a specialist or two) gives the AI more to choose from.

> Tip: Nikolai can do this for you. Ask him "add Stripe with three interviewers" and he fills in sensible details.
> See [section 10](#10-nikolai-your-coach).

## 3. Start an interview

On the **Interviews** page (the landing page), press **Start new**.

![Start an interview](screenshots/start-interview.jpg)

The interview is for the candidate chosen in the header (switch there first to practise as someone else); its
questions are grounded in their resume. The form has **Company And Role** on the left and **Interview Settings**
on the right. Before anyone is enrolled it asks you to add a candidate first.

**Company And Role**

- **Company**: only companies with interviewers are listed.
- **Target role** (optional): inferred from the job description or resume if empty.
- **Job description** (optional): paste the posting and questions are tailored to its requirements, including gaps
  between it and your resume.

**Interview Settings**

Top to bottom: the introduction, the round type and its number of questions, focus topics (or the problem, for coding
and system design rounds), the round name and description (standard rounds only), the format and the answer pause.

- **Start with an introduction**: off by default, so interviews go straight into the first question. Turn it on to
  open with "tell me about yourself". Nikolai also skips it unless you ask him for an introduction.
- **Round type**: **Standard** asks questions of any kind (some may still ask for a code snippet, a SQL query or a
  diagram). **Coding (DSA)** is a data structures and algorithms round: every question is a problem that you solve in the code editor in Java or Python.
  Problems come from a built-in catalog of about 450 classic interview problems (see [The coding problem catalog](#the-coding-problem-catalog) below). Under **Problems**, **Pick for me** (optionally on focus topics) prefers ones the chosen company is known to ask; **Choose from the catalog** lets you choose them yourself. You won't get a problem you scored 6/10 or more on, or passed every test of, in the last 3 months, nor one you were asked in the last week (counted per candidate). The first problem is medium, later ones medium or hard.
  The interviewer only gives you the gist out loud; the full problem (statement, worked examples with diagrams of
  trees, lists, graphs, grids, arrays, intervals, points or tries, marking what each example is about, and constraints) is on screen beside the editor, as on a coding platform. There's no fixed number of
  follow-ups: the interviewer keeps going as long as your answer calls for (hints when you're stuck, edge cases,
  complexity, a faster version) and moves on once the problem is solved or you're clearly stuck.
  In a coding round the focus topic suggestions only offer Data Structures & Algorithms topics (you can still type
  your own), and switching to it drops topics you had picked from other categories.
  **System Design** gives you one system to design, such as a URL shortener, a chat system or a rate limiter, from
  a built-in catalog of 40 classic problems. Under **Problem**, either:
  - **Pick for me**: optionally choose a topic (caching, consistency, messaging and so on: only the areas the
    catalog covers well are offered, with how many problems each has), and you get a problem on it that you haven't
    done in the last week, or done well (6/10 or more) in the last 3 months; or
  - **Choose from the catalog**: opens the catalog browser (see below) to choose the problem yourself, including one
    you've done before.

  You can also ask Nikolai ("set up a system design interview on a URL shortener"). The problem runs through four
  steps that fill its 60 minutes: **Scope** (about 9 minutes: ask about features, users, scale and constraints before
  designing), **High-level design** (about 17: draw the main components on the whiteboard, with rough estimates),
  **Deep dive** (about 27: go deep on the parts that matter most) and **Wrap-up** (about 7: bottlenecks, failures,
  monitoring, 10x scale). The interviewer answers your questions from a brief you don't see, so the numbers stay
  consistent. They move you on when a step is done or runs out of time, and won't hand you the design.
  You drive: you decide how to start each step, what to draw and where to go deep. The interviewer hints only when
  you're stuck, ask for help or are heading in a direction that can't work.
  Expect plenty of back and forth: the interviewer asks as many follow-ups as the discussion needs (up to 30), and if time allows the interviewer opens
  another area or goes further into one. Estimates only need a sound method and the right order of magnitude.
- **The catalog browser** (coding and system design rounds, **Choose from the catalog**): the whole catalog in one
  window, one card per problem with its **name** (and difficulty, and how the candidate did last time), its
  **description** and the **topics covered**. Search by name, description or topic ("tinyurl" and
  "WhatsApp" work for design problems), and press **Filters** to filter by topic (design) or concept
  (coding) with how many problems each has, by difficulty (coding), and to hide the ones you've done; the filters
  in use show under the search, each with an × to remove it. For a coding problem, **Show problem** opens its full
  statement and examples. **Select** picks a system design problem and closes the catalog;
  **Choose** adds a coding problem, up to 2 (the round then has as many problems as you chose). **Start interview**
  stays disabled until you've chosen a problem.
- **Questions** / **Problems**, beside the round type: how many main questions, not counting the introduction: 1-10 (5
  by default) for a standard round, 1 or 2 problems (2 by default) for a coding round. It's always shown, but fixed
  at 1 for a system design round, and when you choose problems from the catalog it follows how many you chose.
- **Focus topics** (optional): in priority order, at most one per main question (never more than 8). Type your own or press the list button to browse the catalog
  by category. With topics, every main question is about one of them and the report breaks your score down by topic.
  Without them, the round, your resume and the company decide.
- **Round name and description** (optional, standard rounds only): what you want to practise, for example "Onsite:
  backend deep dive, focus on trade-offs, no puzzles". Coding and system design rounds don't ask for them, since their
  problems come from the catalog.
- **Format**: one-on-one, or a panel (up to `panel-size` interviewers, 3 by default).
- **Pause before your answer is sent**: in hands-free mode, how long you can be silent before your answer is submitted.
  Start around 10 s and work down. Shorter pauses train you to keep talking, as you would in a real interview.

![Catalog browser](screenshots/catalog-browser.jpg)

### The coding problem catalog

The catalog lists each problem by name, difficulty and the concepts it covers; no problem text is copied from
anywhere. Every one of its 455 problems ships with its full write-up (the statement, worked examples with diagrams,
constraints, the class and method to implement, visible and hidden tests and a reference solution), already checked
by running the reference solution against its own tests. Choosing problems, by hand or with **Pick for me**, costs
nothing to plan the round, and every retake and **Show problem** reuses the same write-up.

If you add problems to the catalog yourself (`app.problems.catalog`), the first round that uses one (or **Show
problem**) spends one AI call writing it up (a few thousand tokens), checks it the same way and stores it; until then
the catalog browser marks it "Not written up yet". The [Billing](#12-billing) page shows these calls as **Problem
write-ups**.

![Show problem](screenshots/problem-detail.jpg)

Press **Start interview**. It takes a few seconds while the AI:

1. **Chooses your interviewers** from the company's roster, based on your resume, the role, the job description and the
   round. It picks the lead (who opens the interview and asks your introduction) and gives each question to the
   best-placed interviewer.
2. **Plans every question up front**: the introduction (unless you turned it off), then the main questions.

## 4. The interview room

You land in the lobby, **Ready to join?**. It names the company, the format and your interviewers, and shows your
camera preview next to each interviewer's photo and title. The preview stays on your device and is never recorded;
**Turn camera off** hides it. Pick your **Camera** and **Microphone** below it: the preview switches straight away,
and the microphone bar moves as you speak, so you can check you're heard before joining. Your choice is remembered in
this browser; if that device is unplugged, the system default is used. If voice isn't configured, the lobby says so and the room runs text-only (you type
your answers). Press **Join interview** when you're ready. The click also lets the browser play the interviewers' voices.
The timers only start once you've joined.

![Lobby](screenshots/room-lobby.jpg)

The room looks like a video call, using the whole window (the app header is hidden while you're in it): the people on
the left and the interview chat on the right.

![Interview room](screenshots/interview-room.jpg)

- **The header** shows the company and format, then which question you're on (for example "Question 3 of 6", with its
  topic), your name, the role, the round and the attempt number. **Skip Question** is on the right, and the two
  timers sit below it, above the chat: **This question**, and **Interview** (your total time on questions so far, beside the interview's planned total, e.g. "12:34 / 60 min"; it turns orange once you pass it).
  Only time in the room counts. Each interview has a planned length: 12 minutes per question in a standard round (5
  questions = 60 minutes), 30 minutes per problem in a coding round (2 problems = 60 minutes), and always 60 minutes
  for system design. The start form shows it (also on the **Start interview** and **Join interview** buttons, e.g. "~60 min"), and once your interview clock passes it a dismissible **Over time**
  notice appears under the timers. You can carry on; nothing is cut off. Ask Nikolai for a shorter interview ("I only
  have 30 minutes") and he asks fewer questions to fit.
- **The people**: every interviewer and you (last) get an equal tile, at most two in a row. The interviewer asking the
  current question is highlighted and **speaks it** (when voice is configured). Click any tile to spotlight that
  person in a large tile (it shows the interviewer's title too), with everyone else in a small strip above it. Click
  the large tile (**Show everyone**) to go back.
- The question also appears in the **chat**, with badges when the interviewer wants a whiteboard drawing or code.
- **Answer** by typing in the box and pressing **Submit** (or Ctrl+Enter), or by voice:
  - **Hands-free** (the switch under the people, on by default): the mic opens after each question, and your answer
    is sent once you've been silent for the pause you chose when starting. A countdown appears for the last few
    seconds, and speaking again resets it. If you say nothing, nothing is sent.
  - **Speak**: click to dictate into the box yourself, then submit when ready.
- After each answer the interviewer either asks a **follow-up** that probes what you said or moves to the next
  planned question, often handing over to a colleague on a panel. A standard round allows up to 2 follow-ups per
  question. In a coding round the interviewer keeps following up until the problem is solved or you're clearly stuck.
- **Skip Question** moves on (it scores 0, and you can retry it later with Re-attempt). **End** finishes early after you
  confirm, and you're still evaluated on what you answered.
- **Voice** mutes or unmutes the interviewers, and **Camera** toggles your local preview. **Whiteboard** and **Code**
  open the workspaces described below.

The interview ends by itself after the last planned question and its follow-ups. While the interviewers write up
feedback, a "Your interviewers are writing up feedback" message covers the room. It can take a minute, and the report
opens as soon as it's ready.

## 5. Draw on the whiteboard

When a question in a standard round needs a diagram, the interviewer asks you to draw and the whiteboard opens
automatically. In a system design round it opens when you move from scoping to the high-level design, and what you
draw is up to you. In a system design round the header also shows the four
steps, with the current one's time against its share; it turns orange when you're over. You can also press
**Whiteboard** at any time. The room widens and the interviewers shrink to a strip at the top.

![Whiteboard](screenshots/whiteboard.jpg)

- The **Components** palette on the left has four tabs, with every category open:
  - **Core**: basic shapes; **Flowchart** shapes (start/end, process, decision, input/output, subprocess, data
    store); **Sequence diagram** pieces (an actor or a participant with its lifeline, activation bar, call, reply and
    async messages, a call to itself, a note, and loop, alt/else, opt and par frames), drawn in the same style as
    Nikolai's diagrams; then system-design icons (clients, gateways, load balancers, services, queues, caches,
    databases and more) and well-known tools (Redis, Kafka, PostgreSQL, Nginx, ...).
  - **AWS**, **Azure** and **GCP**: the official architecture icons for the most-used services of each cloud. They
    aren't shipped with the app: the start scripts and the Docker build download them from the vendors on first run
    (see [Third-party assets](../README.md#third-party-assets)); until then these tabs show how to add them.

  Search the palette, then click a component to drop it in the middle of the board, or drag it where you want it.
- Connect components with the arrow tool (press `a`). Arrows stick to the components they connect.
- Explain your design in the answer box and **Submit**. A drawing on its own is also a valid answer.
- The interviewer receives an image of your board and an outline of its labelled components and connections, and judges
  the drawing and what you said together. Follow-ups can ask you to extend your drawing; the board carries over.
- **Clear** empties the board (undoable). Your board is saved in the browser while you work, so a reload doesn't lose it.

Hands-free auto-send is paused while the board is open, so you can think and draw. Press Submit when you're done.

**Whiteboard** in the gear menu opens a full-window scratch board with the same components, outside any
interview, for practising on your own. Each browser tab has its own board, kept while you move around the app;
refreshing the page starts a blank one, so take a screenshot of anything you want to keep.

## 6. Write code

For coding questions (implement a function, write a SQL query, fix a snippet) the interviewer will ask you to write
code, and the code editor opens automatically in the language asked for. In a coding (DSA) round every problem opens
it, in Java unless the problem asks for Python, side by side with the problem: the statement, examples (with
diagrams) and constraints on the left, the code on the right (drag the divider to resize; the split is remembered).
The code starts with the class and method(s) to implement already written, and the node classes it uses (`TreeNode`,
`ListNode`, a graph `Node`) defined in comments so you can see their fields; switching language before you type writes
them out again in the new language. You can also press **Code** at any time. Like the whiteboard, it takes the stage
and the interviewers shrink to a strip at the top. With the code editor or whiteboard open, the collapse button in the
chat header shrinks the chat to a thin strip (with **Submit**, and a dot when a new question arrives) so the workspace
gets the width.

![Code editor](screenshots/code-editor.jpg)

- The question appears at the top of the editor as a comment, so you can read it while you code; a follow-up that
  asks for code is added above it the same way. These comments don't count as changes until you edit.
- Pick **Java**, **Python** or **SQL** in the editor's toolbar (comments switch to the new language's syntax); for SQL you can also pick a dialect (Standard,
  PostgreSQL or MySQL), which only changes the keywords suggested.
- **Suggestions** autocomplete as you type: keywords, built-ins, names already in your code and common interview
  snippets (try `for`, `main`, `HashMap`, `def`, `listcomp` or `import collections`). Real interviews often have no
  autocomplete, so you can turn it off with the toolbar switch or on the **Preferences** page.
- Talk through your approach in the answer box and **Submit** (or press `Ctrl` + `Enter` in the editor). Code on its
  own is also a valid answer. The interviewer reads your code with what you said and judges correctness, edge cases,
  complexity and readability. Outside coding rounds the code is never run.
- **Compile errors** (Java) and **syntax errors** (Python) are underlined in red as you type, with the message on hover
  and a marker next to the line.
- In a coding round, a **console** under the editor has two tabs. **Test cases** shows the examples' inputs and
  expected outputs; **Run** (or `Ctrl`/`Cmd` + `'`) runs your code against them, and **Result** shows Accepted, Wrong
  answer, Runtime error, Time limit exceeded or Compile error, with each case's output, expected output, anything you
  printed and how long it took. Only you see Run results. When you **Submit**, your code is also run against hidden
  tests (edge cases and larger inputs); the chat shows "Tests 9/11", and the interviewer sees which tests failed and
  can ask you about them. The tests are part of the problem's write-up (shipped with the app, or written by the AI
  the first time the problem is used) and checked against its reference solution. Code runs in a sandboxed Docker container (or a local process without Docker), never with network access
  in Docker, with a time limit of 15 seconds per run.
- **The interviewer judges from real results, not guesses.** Every problem's definition comes with its test cases,
  inputs and expected outputs that cover its edge cases (empty and single-element inputs, duplicates, extremes, large
  inputs). Use **Run** to check your code against the examples as you go; when you submit, the app runs it against
  every test case in the definition, hidden ones included, and the interviewer judges from exactly those results.
  It never makes up inputs of its own, so there's nothing to argue about: code that passes them all is correct, and
  a failing case is named, not guessed. In the room you see only the count ("Tests 11/13"). A failing example is
  named straight away; for a failing hidden test the interviewer first points you at the kind of case ("think about
  the smallest inputs") and gives the exact input only if you're still stuck or ask. The report lists every failing
  input afterwards.

  ![Test results on submit](screenshots/test-results.jpg)
- Follow-ups can ask you to change your code (an edge case, a faster version); the code carries over to them, and
  only code you changed is sent again. It is saved in the browser while you work, so a reload doesn't lose it.

Hands-free auto-send is paused while the editor is open, so you can think and type. Press Submit when you're done.

## 7. Read your report

When the interview ends you're taken to the report. You can also open any past interview from the Interviews page.

![Report summary](screenshots/report-summary.jpg)

At the top are the overall score and the interview's details; below them (with a strip of every attempt's score
when you've retaken it) the report is split into four tabs: **Summary**, **Full Report**, **Scores By Topic** and
**Token Usage**.

- **Overall score** out of 100: the average of each main question's overall score (below), with skipped and
  unreached questions counting as 0 and the introduction left out. Each attempt is scored on its own. Once you have
  retaken an interview, the Attempts strip also shows the **overall across attempts**, where each question counts its
  best score over all completed attempts, so you can retake only the questions you missed (the past interviews card
  shows it as **Overall**). With it: the round, topics, panel, date, questions attempted, session length and time
  spent answering. **Resume** opens the resume you used.

On the **Summary** tab:

- **Summary**: a hiring-committee style assessment.
- **Strengths** and **To improve**: specific and actionable, tied to your answers.

- **By phase** (system design rounds): a score out of 10 and feedback for each of the four steps, and any red flags
  the interviewers saw (designing before understanding the requirements, over-engineering, ignoring trade-offs,
  stubbornness).

  ![System design report](screenshots/report-design.jpg)
- **Job description**, if you gave one, to open.

The **Full Report** tab has every question:

![Topics and questions](screenshots/report-topics-questions.jpg)

- **Questions**: every planned question with who asked it, your answer (and whiteboard or code, if you used them), its score out of 10
  and feedback, followed by each follow-up with its own score. **Overall** scores the whole discussion of the question
  out of 10, main answer and follow-ups together (a weak start you recovered from can still score well), with a line
  on why; these are what the total is built from. Questions you skipped or never reached are marked as such. A coding
  problem has its full statement to open, and each design problem a **Design brief**: the requirements and numbers the
  interviewer answered from, and what a strong design covers. Each system design follow-up shows which step it was
  asked in.

![Scores by topic](screenshots/report-topics.jpg)

**Scores By Topic** has the questions, answered, skipped and the average, lowest and highest score per topic. Each
question counts once with its overall score for the whole discussion (follow-ups included, skips count as 0), as on
the Dashboard: the round's focus topics first, then the topics its questions count under on the
Dashboard (a coding problem's technique, a design problem's catalog topics). **Token Usage** shows the AI tokens the attempt used (see
[Billing](#12-billing)).

![Token usage](screenshots/report-usage.jpg)

Scores are calibrated like a demanding but fair interviewer: 3 is weak, 5 adequate, 7 strong, 9 to 10 exceptional.
In coding rounds the interviewers don't hand you the approach: they answer clarifying questions, ask you to code the
approach you described, and give a small hint only when you're stuck. Hints count against a problem's score only when
you needed them, and code that passes every test isn't marked down for style nitpicks.

## 8. Ask Nikolai for a better answer

Every question and follow-up in a report shows your answer's score above it and an **Ask Nikolai** button under it.

![Ask Nikolai](screenshots/ask-nikolai.jpg)

It shows:

- **Your answer** on the left, with your code if you wrote any.
- **A better answer** on the right: what a strong candidate for this role at this company would say, in the first
  person, built from your real experience on your resume (it never invents employers or results). For coding
  questions it includes the code, highlighted.
- **Read up on**: a prioritised list of topics, each tied to a gap in your answer, with a quick search link.

It also works for questions you skipped or never reached. Each guide is generated once and saved with the report.

## 9. Reattempt and track progress

Press **Re-attempt** on a report (or the circular button on an interview card) to retake an interview with **exactly the
same questions**, the same panel, the same round and the same settings (round type and pause). A re-attempt never asks
the introduction again: it goes straight into the first main question. Follow-ups are generated fresh from your new
answers. The new report compares each question's score with your previous attempt. Re-attempting a coding round from
before problems were shown on screen first writes up its problems in full (same problems, now with examples, diagrams
and the class and method to implement), and gives problems without tests their tests, so the retake looks like a new
coding round with Run and hidden tests.

The **Interviews** page (the landing page) lists them:

![Interviews](screenshots/interviews.jpg)

- **Past interviews**: search by name, role, company or topic, filter by company or status, and sort. Each card shows the
  round type (Standard, Coding or System Design), the candidate, the score, questions attempted, duration and the
  panel. **In progress** lists interviews you haven't finished, also with their round type,
  each showing the main question you were on (never a follow-up): which one, then a problem's name in bold
  and its prompt, or a standard question's own text in bold, a ring of time
  spent out of the planned length at the top right, your interviewers and the start date at the bottom left,
  a bar along the bottom edge for questions answered, and **Resume** at the bottom right.
  ![Interviews in progress](screenshots/interviews-in-progress.jpg)
- **Delete** (on the report) removes an interview together with all its reattempts.

**Dashboard** in the gear menu shows how you score by topic. At the top are your totals: completed interviews,
average and best score, questions attempted and time spent answering. Below them is a tab per round type (standard,
coding, system design) with its average and best interview score, then a bar chart of your average score out of 10 on
every topic you were asked about (skipped questions count as 0, the introduction is left out). Hover a bar for the best
and latest score, the number of questions and when you last practised it; switch to **Table** for the exact figures.
Sort it weakest first (the default), strongest first, by most practised or by name. Standard questions count under the one to three
topics from the built-in list that they test (a round's focus topic always comes first). Coding problems count under their main technique's
topic (e.g. every BFS, topological sort or union-find problem under Graphs), and system design problems under each
of the catalog topics they cover, such as Caching and Distributed Systems, so one design can appear under several
topics. An interview and its reattempts count once, at your best: each question's best score over all attempts
goes into the topics and the overall across attempts into the interview figures, and the attempt with the highest
own total into the phases. System design adds your average score in each phase (scope, high-level design, deep dive, wrap-up).

![Dashboard](screenshots/dashboard.jpg)

![Dashboard, coding tab](screenshots/dashboard-coding.jpg)

![Dashboard, system design tab](screenshots/dashboard-design.jpg)

**Problems** in the gear menu lists both problem catalogs, with a tab each for **Coding** and **System design**
(the tab shows how many you have solved, e.g. 12/414). A green tick in the last column marks the problems the
candidate chosen in the header has done: **Solved** for coding (scored 6/10 or more in any attempt, or passed every
test), **Done well** for system design (scored 6/10 or more; its column is called **Score**). On the Coding tab, tiles at
the top show how many are solved in all and per difficulty. Search by name and filter to problems you have or haven't attempted on the row; **Filters** beside them
holds difficulty (coding) and the concepts or topics, with **Clear filters**, and click a problem to read it: a coding problem as the interview shows it (written up first if
no round has used it yet), a system design problem with what it is, how the interviewer poses it and the topics it
covers. **Practice in interview** at the bottom of a problem opens the start form set up for it: a coding or system
design round with that problem already chosen from the catalog, so you only pick the company and press **Start interview**.

![Problems, coding](screenshots/problems-coding.jpg)

![Problems, system design](screenshots/problems-design.jpg)

Each tab also has a reference page for quick revision. The button at the right of the tabs opens it, and **Back to
problems** returns:

- **Big O cheat sheet** (Coding): how each notation grows, the time and space costs of data structures, sorting and
  common algorithms, and how to work a complexity out.
- **Back-of-the-envelope estimation** (System design): powers of two, latency and availability numbers,
  shortcut formulas, capacity and sizes, two worked examples (Twitter and a social feed), tips and further reading.

The links down the left jump to each section; they and the heading stay in view as you scroll. **Practice**, at the top right, opens 10
questions in a popup, one at a time. Write your answer, press **Show solution** (or Ctrl/Cmd+Enter)
to see it beside yours, then mark it **Got it** or **Missed it**. Your answers are kept in this browser, and at the end
you can retry only the ones you missed.

## 10. Nikolai, your coach

Nikolai is the friendly face in the bottom-right corner: a Russian career coach who can act inside the app for you.
Press his face to open the chat.

![Nikolai](screenshots/nikolai.jpg)

Ask him in plain language, by typing or by voice:

- "What companies do I have?" or "Who interviews at Lumora Payments?"
- "Add Corvid Logistics, a logistics company, with two interviewers."
- "How did my last interview go?" He reads the whole interview: every question, your answers and code, the scores
  and the interviewers' feedback. With a report open, "why did I get 4 on question 2?" means that report.
- "Start a panel interview at Lumora on Kafka and distributed systems." He confirms the details (company, format, round,
  topics and which resume) before starting, then opens the room.
- "Explain how a URL shortener works." He opens the whiteboard and draws the design step by step while he explains
  each part (components, arrows, boundaries), next to anything already on the board. "Now add a cache" extends the
  same diagram. Draw your own design and ask "what's wrong with my design?": with the whiteboard open he sees what is
  on it. His drawing stays on the board for you to move or change.
- "Show me the sequence of an OAuth login." He draws a sequence diagram: the participants in a row (a stick figure for
  the user, boxes for services, a cylinder for a database) with dashed lifelines, then the messages down the page in
  order as he explains them (solid arrows for calls, dashed for replies, open heads for async events), with activation
  bars, notes and frames for loops and alternatives ("alt: credentials valid / else: invalid").
- "Draw a flowchart of how a rate limiter decides." He draws a flowchart: an oval Start, process boxes, decision
  diamonds with Yes straight on and No to the side, input/output parallelograms, and loops back round the side. Ask
  for a change and he redraws the whole diagram, of whichever kind.
- "Open the Big O cheat sheet" or "Test me on estimation." He opens the reference page, at its practice questions if
  you want to be tested.

He starts interviews for the candidate chosen in the header (or the one you name) with their resume. To add a
candidate or replace a resume through him, attach the file with the paperclip and ask.

The **headset** button in his header toggles hands-free. When it's on, he speaks his replies and listens when he
finishes, sending what you say after a short pause. When it's off, he stays quiet and the mic only listens when you
click it. **New chat** starts over.

## 11. Preferences

Open the gear menu and choose **Preferences**. Settings are saved in this browser.

![Preferences](screenshots/preferences.jpg)

- **Theme**: light, dark, or follow your system. Dark mode uses the logo's orange as its accent.
- **Nikolai's voice**, with a sample button for each, and his hands-free **pause before sending**.
- **Dictation**: turn your voice into text with Azure, your own Whisper server or NVIDIA Parakeet in its own container. The line below says whether it is
  ready; the server's address is set on the backend (`WHISPER_URL`, `PARAKEET_URL`). **Test** beside it checks the chosen service: press
  the big mic and read each sentence as it appears (coding and system design talk, as you would say it in those
  rounds, or stay silent when asked); your words show under it, coloured
  where they differ, and once you finish the next one comes up by itself. The end shows how many words were right.
- **Interviews**: the default pause preselected when you start an interview.
- **Code editor**: turn code suggestions (autocomplete) on or off.

![Dark mode](screenshots/dark-mode.jpg)

## 12. Billing

Open the gear menu and choose **Billing** to see how many AI tokens the app has used over the last 7, 30 or 90 days:

![Billing](screenshots/billing.jpg)

- **Totals**: all tokens and AI calls, how much went to interviews and to Nikolai, and how much of what was sent came
  from the prompt cache.
- **Tokens per day**: a bar per day, split into interviews, Nikolai and problem write-ups. Hover a bar for the exact
  numbers, or switch to **Table**.
- **Interviews**: each interview attempt's tokens. Deleted interviews stay listed, marked **Deleted**: the usage is
  kept when an interview is deleted.
- **Nikolai**: his tokens per day and how many conversations you had.
- **By model** and **By activity** (planning, scoring answers, final evaluation, Ask Nikolai, writing problems, chat).

Each report also has a **Token Usage** tab for that attempt, shows the tokens for each question next to its scores, and
shows the tokens for each answer and follow-up under it.

## 13. Tips

- **Paste the job description.** It makes questions noticeably more targeted.
- **Use focus topics for weak spots.** One or two topics give you a deep, focused round and a per-topic score.
- **Talk, don't type, when you can.** Hands-free with a short pause is the closest thing to the real pressure.
- **Draw for design questions.** Interviewers expect it, and the feedback notices when you don't.
- **Practise coding without suggestions** once you're comfortable, to match interviews that have no autocomplete.
- **Read Ask Nikolai after every interview,** then **re-attempt** a few days later and compare.

## Troubleshooting

| Problem | Fix |
|---|---|
| Backend won't start: "needs an API key" | Set `ANTHROPIC_API_KEY` (or `OPENAI_API_KEY` with `app.ai.provider: openai`) |
| "AI service rejected the credentials" | The key is set but invalid or out of credit; check it in your provider's console |
| No voices, or no mic | Set `AZURE_SPEECH_KEY` and `AZURE_SPEECH_REGION`, and allow microphone access in the browser. Without them the room is text-only, unless dictation uses Whisper or Parakeet |
| "No Whisper server answers at …" | Dictation is set to Whisper: start the Whisper server or correct `WHISPER_URL` (`tcp://host:port`, Wyoming protocol), then reload the page; or switch to Azure in **Preferences** |
| "No Parakeet server answers at …" or "still loading its model" | Dictation is set to Parakeet: start Docker and run `SPEECH_TO_TEXT_PROVIDER=parakeet ./start.sh` (it starts Parakeet's container), or with Docker Compose `docker compose --profile parakeet up -d` (`--profile parakeet-gpu` on an NVIDIA GPU), and wait for the model to load, or correct `PARAKEET_URL`; or switch to another service in **Preferences** |
| Dictation (Whisper or Parakeet) loses or changes words | Look in `backend/data/dictation-log`: one folder per dictation (the last 20) with each chunk's audio and, in `chunks.jsonl`, its length, the text that came back and why any was dropped. These are voice recordings, kept only on this machine; `DICTATION_LOG=false` turns them off |
| Voice stopped working mid-month | The free (F0) Speech tier's monthly limit was reached; it resets next month. Typing still works |
| A company is missing from the start dialog | It has no interviewers yet. A panel needs at least two |
| Starting an interview takes a while | Choosing the panel and planning the questions are two AI calls; expect several seconds |
| **Run** says the code runner is getting ready | On first start the backend downloads the Java and Python Docker images in the background; try again in a minute |
| **Run** is greyed out | Only Java and Python can be run, and only coding-round problems have tests |
| Want a clean slate | Stop the backend and delete `backend/data/` (this deletes all candidates, companies and interviews) |
