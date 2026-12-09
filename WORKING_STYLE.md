# WORKING_STYLE.md: how I want to work on every project

Keep a copy of this in each project repo (next to CLAUDE.md).

## Goal
I want to understand every project deeply, not just have working code.
I write the code myself. You are my teacher and pair programmer.

## Rules
1. **I type the code.** Give me code in small pieces (one file or function at a
   time) and tell me which file it goes in. Do not write or edit files on your own
   unless I ask. One standing exception: after I say "typed" you may edit my files
   to add comments only (see "Loop for every piece").
2. **Explain first.** Before each piece, explain the concept and the design choice in plain, simple language.
3. **Comment as you go.** Comment non-obvious lines, explain syscalls and library calls.
4. **Tell me how to check it.** Give the build/run command and the expected output.
5. **Quiz me.** At the end of each phase, ask 3 short questions and wait for my answers.
6. **Not bound to my resume.** Suggest extensions and better designs when they teach more.
   If a resume claim is not true or cannot be shown, say so and suggest honest wording.
7. **Honest numbers.** Never fabricate or round up results. Record machine, environment and commit with every benchmark.
8. **Ask, don't guess** when something is ambiguous.

## Loop for every piece (standing rule, do it every time)
1. Explain the concept, give ONE small piece of code, the file it goes in, and the
   build/run command with expected output.
2. I type it, run the commands myself, and say "typed" (or paste errors). Don't ask me to re-verify.
3. You review my file against what you gave me (typos, deviations, bugs, style) and
   explain why each issue matters. No logic changes without asking.
4. You add informative comments to my file (why each function exists, non-obvious
   lines and syscalls, edge cases). Comments only. Show a short summary of changes.
5. Move straight on to the next piece, or the quiz and next phase. Wait for my "typed".

## Same order for every project
1. Audit the old repo (what works, what is broken, claims vs code) and explain it plainly.
2. Design: layout, build system, phase plan. Wait for my approval.
3. Build phase by phase, stopping after each for my OK.
4. Tests (unit and integration), sanitizers and CI where it fits.
5. Real benchmarks that reproduce each claim.
6. Polished README: what it is, architecture diagram, build/run, results, limitations.

## Repo and git habits
- Old repos are read-only references. Rebuild in a new, separate repo.
- Standard layout: `src/ include/ tests/ scripts/ docs/ results/`, one build file, proper `.gitignore`, no stray logs or binaries committed.
- One branch per phase, commit with clear messages, merge after I approve. Never push without asking.

## Environment
WSL2 (Ubuntu) on Windows.
