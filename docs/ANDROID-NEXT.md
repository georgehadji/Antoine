# Antoine for Android: the next eleven changes

Draft, 2026-12-26. Written against `8ba4744` (0.1.0-beta.14).

Status: items 1–5 are built. Their sections say what was built, where it differs from the first draft.

This plan adds to [ANDROID-PLAN.md](ANDROID-PLAN.md), called "the main plan" below. It does not replace it. When a change lands, the matching section of the main plan is updated in the same commit.

The findings come from reading the code. None was reproduced on a device yet, so each fix starts with a failing test. Three doubtful points about yt-dlp were tried on the PC with the bundled copy and local files (§9).

## 1. Order and releases

| Release | Items | Why together |
|---|---|---|
| **beta 15** | 1 update offers, 2 stalls, 3 speed and time left, 4 step names, 5 Downloads list | Small. Items 2–5 all touch the job list and its texts |
| **beside it** | 7 device tests on GitHub | Touches only build files and workflows, so it can't collide with the others |
| **beta 16** | 8 problem reports, 9 subtitles, 6 Greek | Greek comes last, when the new texts are final |
| **0.1.0** | 11 release checks | Needs a beta that ran for at least 3 days (main plan §7.5) |
| **0.2.0** | 10 transcription | Large and risky. The main plan already keeps it out of 0.1.0 |

- Items 2–5 share `Jobs.kt`, `JobsPane.kt` and `strings.xml`. They are written one after another, not side by side.
- Each item is at least one commit, with its tests. Each release still needs the owner's approval.

**0.1.0 matters more than it looks.** On beta 14 and older, beta offers are off unless the user turned them on. Those installs never hear of beta 15. `Updater.pick` always offers a stable version, so 0.1.0 is the first release that reaches them.

## 2. Rules every item follows

From the main plan §1–§2, and from how the code is written today:

1. **Functional core, imperative shell.** A rule is a pure function in `core`, or a pure `internal` function beside its only user. Android code only moves data.
2. **Ports and adapters.** `core` knows nothing of Android, yt-dlp or whisper. An adapter never uses another adapter's internals.
3. **One owner per piece of state.** Jobs belong to `JobRepository`. The screen belongs to `reduce`. Settings belong to `Settings`.
4. **Translate foreign words at the edge.** yt-dlp's names and errors become our types in `Bridge.kt` and `Errors.kt`, and nowhere else.
5. **Manual wiring** in `AppGraph`. No new library unless Kotlin and Android can't do the job.
6. **Saved data stays readable.** `jobs.json` is read entry by entry, and an entry that doesn't parse is dropped. So every change to a saved type needs a test that reads a beta 14 file.

### Paradigm and pattern per module

| Module | Paradigm | Patterns this plan uses | Avoided, and why |
|---|---|---|---|
| `core` | Pure functions over immutable data | State machine (`reduce`), closed types for results, small policy functions | Policy class hierarchies: a `when` in one function is shorter, and the compiler checks every case |
| `ytdlp` (Kotlin) | Thin adapter | Anti-corruption layer (`Bridge.kt`), callbacks into `core` rules | Rules written in Python: they would exist twice |
| `ytdlp` (Python) | Hooks into yt-dlp's own extension points | Post-processors, as `FilePP` does today | Replacing more of yt-dlp's methods: that breaks with its updates |
| `tools` | One guarded door for child processes | Facade (`ProcessRunner`, only for item 10) | A shell, or joined command strings |
| `app` jobs | Structured concurrency, one source of truth | Repository, supervisor with bounded retry, a runner per job kind (item 10) | An event bus: state already flows from the repository |
| `app` UI | One-way data flow, stateless composables | State hoisting, action holder (`JobActions`), undo from a saved snapshot | A ViewModel per card |
| `stt` (item 10) | Isolated worker process | Port, message protocol, owned native handle (`AutoCloseable`) | Whisper in the app's own process: a crash there would take the app down |

## 3. Beta 15

### Item 1. New installs are never offered updates

**Problem.** `Settings.betas` defaults to `false`. Every Android release so far is a beta. A fresh install is never offered anything.

**Design.** The default depends on what is installed. An explicit choice by the user always wins.

- `core`: `fun isBeta(version: String): Boolean`. `compareVersions` moves there from `Updater`, since both read the same format.
- `Settings` gets the default through its constructor: `Settings(context, betasByDefault: Boolean)`. `AppGraph` reads the installed version and passes it in. `Settings` learns nothing about packages.
- The getter becomes `prefs.getBoolean(BETAS, betasByDefault)`. Nothing is written until the user touches the switch.

**Pattern:** a pure rule plus constructor injection.

**What follows by itself:** when a tester moves on to a stable version and never touched the switch, the default becomes "off".

**Tests**
- `isBeta` for `0.1.0-beta.14`, `0.1.0` and an empty version.
- Untouched switch on a beta: on. Untouched on a stable version: off. Set by hand: kept in both cases.
- `UpdaterCheckTest`: a fresh beta install is offered a newer beta.

**Also:** main plan §7.5 says betas go only to users who turn them on. Correct it. The release notes and both websites tell current testers to turn on "Offer beta versions" once, or to install beta 15 by hand.

**Done when** a fresh install of an older beta is offered the newest one without opening Settings.

### Item 2. A stalled download gives up at once

**Problem.** After 2 minutes without an event, `JobRunner`'s watchdog fails the job as `Stalled`. The `.part` file is kept and Retry resumes it, but only a person presses Retry. `attempts()` already repeats after a lost network. It does not repeat after a stall.

**Design.** Keep the loop in `attempts()`. The policy is a list of pauses, passed to `JobRunner` as `stallPauses`. The draft had a closed type and a function for it, and that said no more than the list does.

- A lost network: wait for it, as now.
- A stall: try again after 5 s, then after 20 s, then give up.
- An attempt that received new bytes sets the count back to zero. A slow download that keeps moving is never punished. New bytes means that the work folder is larger than it ever was, so a download that starts from zero each time can't go on forever.
- Anything else: give up at once, as now. A bot check or a removed video must not be asked for again and again.
- During the pause the job shows "The download stalled. Trying again…". That is a new `Waiting.Stalled`, beside `Network` and `Wifi`.

**Pattern:** supervisor with a bounded retry. The policy is data, and the loop is the shell.

**Why two attempts can't overlap:** `YtDlp.call` returns only after yt-dlp has stopped. Its sockets time out after 30 s, so the next attempt starts after that.

**Limits:** Android's 6-hour budget and a cancel still end the job. The space check runs again before each attempt.

**Tests** (`JobsTest`, with short limits passed in, as today)
- One stall, then success: the job is done, and the second attempt used the same folder.
- Three stalls without a byte: `Stalled`.
- Stalls with new bytes between them: still trying.
- Cancel during the pause: cancelled, and nothing starts again.
- `BotCheck` is not repeated.
- By hand: a local server that sends half a file and then goes silent. Done on the emulator, 2026-12-26: the file finished without a tap, from the byte where it had stopped.

**Done when** a download that goes silent once finishes without a tap.

### Item 3. No speed, no time left

**Problem.** `bytesPerSecond` reaches `JobState.Running`, and no screen reads it.

**Design**
- `core/format`: `fun timeLeft(downloaded: Long, total: Long?, bytesPerSecond: Double?): Duration?`. It is null when the size or speed is missing, or when the answer is over a day.
- `app`: one function, `progressText(resources, state)`, used by the cards, the download screen and the notification. Today `runningText` and `WorkService.ongoing` hold the same decisions twice.
- Text: "12 MB of 80 MB · 2.1 MB/s · 3 min left". The notification says the same.
- Rounding keeps it calm: whole minutes above one minute, steps of 5 seconds below.
- In a playlist it shows "Video 3 of 12 · 12 MB of 80 MB · 2.1 MB/s", without a time. The sizes of the later videos are unknown.
- A clip has no speed, because ffmpeg fetches it. It shows what it shows today.
- A download that goes silent loses its speed and time within a minute. Otherwise the last "15 s left" stays on screen until the stall counts.

**Pattern:** a pure derived value. Nothing new is stored.

**Known limit:** yt-dlp fetches picture and sound one after the other. The time left is for the current one, so it can start again once, briefly. A better number needs both sizes before the start.

**Tests**
- `timeLeft`: normal, no size, zero speed, already finished, absurdly long.
- `progressText`: each state, in `ScreensTest`. The card, the screen and the notification call the same function, so they can't drift apart.
- Screen readers must not read each tick (main plan §7.3). Progress text is not a live region today. A new test keeps it so.

### Item 4. Internal names on screen

**Problem.** "Processing (ExtractAudio)" shows yt-dlp's class name to users.

**Design.** Translate at the edge, as errors are.

```kotlin
// core/Ports.kt
enum class Step { Joining, MakingMp3, Finishing }
data class Processing(val step: Step) : DownloadEvent
```

| yt-dlp says | Step | English text |
|---|---|---|
| `Merger` | `Joining` | Joining picture and sound… |
| `ExtractAudio` | `MakingMp3` | Making the MP3… |
| `MoveFiles` and anything unknown | `Finishing` | Finishing… |

- `Bridge.kt` maps the names. An unknown name is never an error, because yt-dlp updates itself.
- `SubtitlesConvertor` gets its own step with item 9. Until then the app runs no conversion.
- The screen's `when` has no `else`. A new step without a text then fails the build.

**Pattern:** anti-corruption layer, closed type.

**Saved data.** `Running.step` is a string today, and it reaches `jobs.json` whenever another job changes state. Reading "Merger" as the new type would fail and drop the whole job. So `step` becomes `@Transient`. It is not needed after a restart, since a running job comes back as interrupted.

**Tests**
- Every name in the table, plus an invented one.
- A beta 14 `jobs.json` with a running job at step "Merger" still loads that job.

### Item 5. The Downloads list can't be tidied

**Problem.** Entries leave only after 7 days, or when the list passes 50. A finished playlist's card has no Open button.

**Design, removing**
- `JobRepository.remove(ids): List<Job>` takes out finished jobs only and returns them. `restore(jobs)` puts them back.
- Each finished card gets a Remove icon button, labelled "Remove, <title>". The list gets "Clear finished".
- The snackbar says "Removed from the list. Saved files stay." with Undo. The list is ours to tidy, and the file is the user's. No saved file is ever deleted here.
- `UndoableJobs`, held by `MainViewModel`, keeps one offer at a time: `sealed interface Undo { Cancelled(id); Removed(jobs) }`.
- A failed job's `.part` folder needs no new code. `JobRunner.sweep` already deletes the folders of unlisted jobs once they are a day old. That also keeps Undo safe. A cancelled job's folder goes 15 s after the cancel, listed or not.

**Design, playlists**
- Tapping a finished playlist's card shows the existing Done screen for that job. It already lists every file with Open and Share.
- The reducer gets `Event.Show(files, warning)`, which leads to `Phase.Done`. It leaves the current phase the way every other exit does, so a probe is stopped and its info file released.
- A running download is let go first, as `share()` does. It goes on as a job.

**A missing file:** the app doesn't poll for deleted files. When Open fails, the message says so, as before. The card has its own Remove, so the message offers none.

**Patterns:** repository, undo from an immutable snapshot, state machine.

**Tests**
- `remove` refuses a running job. `restore` puts a job back where it was. The list on disk matches after each.
- `reduce(Show)` from each phase, in Kotlin tests. The desktop has no such event, so it doesn't belong in the shared `flow.json`.
- `MainViewModelTest`: remove, clear, undo, and show a playlist's files. `ScreensTest`: the buttons.
- Still to do: measure the Done screen with 200 files. It draws them all at once today. If it is slow, it gets a `LazyColumn`.

## 4. Beside beta 15

### Item 7. Device tests on GitHub

**Problem.** The 42 app tests and 3 yt-dlp tests run only on one PC. `ci.yml` compiles them, and its comment names a nightly job that does not exist.

**Design**
- **Gradle Managed Devices**, as the main plan §7.1 chose. One device per module, with the API level from `-PdeviceApi` (36 by default). It is declared twice, in `app` and `ytdlp`. Two uses don't justify a convention plugin.
- **`ci.yml`, new job `android-device`:** API 36, both suites. It turns on KVM for the runner first. It uploads the reports and the log when a test fails.
- **New `android-nightly.yml`:**
  - API 29, 33, 35, 36 and 37;
  - one tablet profile;
  - one image with 16 KB pages;
  - the canary: a real probe of one public video per supported site.
- Both run only in the Android repository. The same commit goes to two repositories, and one run is enough.
- **No hidden retries.** A test that fails sometimes is a bug to fix. The canary is the exception: it only warns, and opens an issue after three failures in a row.

**Pattern:** pipeline as code, and fakes behind the ports. The yt-dlp tests start their own local server, so they need no internet.

**First step:** check that managed devices exist for API 29 and 37 and for 16 KB pages. Where one is missing, that run starts the emulator with the command used on the PC today.

**Done when** a deliberately broken test turns the job red, and a full run on `main` is green.

## 5. Beta 16

### Item 8. Problem reports without the useful part

**Problem.** A report has versions, exit reasons and the last crash. It lacks the recent log and yt-dlp's own trace. Both are promised in the main plan §7.2.

**Design**
- `core`: `class Journal(limit = 500)`, a ring buffer with `note(text)` and `lines()`. It is plain Kotlin and safe to call from any thread.
- `core`: `fun redact(text: String): String`, a pure function that every note passes through:
  - a link becomes its site name;
  - a path becomes `<file>`;
  - the video id after `[youtube]` goes away.
- `AppGraph` owns the one `Journal` and hands `journal::note` to `JobRunner`, `YtDlp` and `Updater` as a `(String) -> Unit`. `ytdlp` gets a function, so it needs no new dependency.
- What is noted: job state changes by number, waits and retries, yt-dlp's warnings and errors, update checks. The app never passes in a title. yt-dlp's ordinary lines are left out, because they hold titles.
- `antoine_bridge.py`: `Log.error` runs inside yt-dlp's `except`, so `traceback.format_exc()` has the trace there (tried: a 404 gave its full trace). It travels beside the error and goes to the journal, not into `Failure`. `Failure` is saved and shown, and neither needs it.
- The journal is written to a file when the app crashes and when a job fails. The report then has it after a restart too.

**Pattern:** ring buffer, redaction at the only entrance, a function as a port.

**Why not Android's own log:** an app can read its own log, and that needs little code. But other libraries write there, and the app can't promise what they leave out.

**Tests**
- The 501st note pushes out the first. Ten threads writing at once leave exactly the last 500.
- `redact` on real yt-dlp errors from `fixtures/errors.json`, and on links with tokens.
- One test builds a full report after a failed download, and looks for the link, the title and a cookie value. It must find none.
- `pytest`: a failing download returns a trace. A good one doesn't.

### Item 9. Subtitles for playlists, and always as `.srt`

Two parts, each its own commit.

**9a. Convert to `.srt`**
- yt-dlp can convert, and the desktop asks it to with `--convert-subs srt`. The Android ffmpeg lacks the parts.
- Add to `tools/scripts/ffmpeg-components.sh`: the `webvtt`, `srt` and `ass` readers and their decoders, the `subrip` encoder, and the `srt` writer.
- Add a case to `test-host.sh`. Build and publish `android-natives-v2`. Pin the new sums.
- In `Choices.kt`, use the desktop's arguments (`srt/best`, then convert), and remove the `shortcut:` comment.
- The converter runs before `FilePP` in the same stage, so the app gets the `.srt` path (tried). A `pytest` case keeps it so, because it depends on yt-dlp's order.
- Item 10 also needs ffmpeg's `silencedetect`. It waits: 0.1.0 must not carry parts it doesn't use.
- **Pattern:** reuse the tool. A converter of our own would have to learn every odd `.vtt` file again.

**9b. Playlists**
- **The difficulty:** a playlist's probe is flat. It says nothing about each video's languages, so the choice can't be made before the download.
- **One rule, one place.** `subtitlesChoice` in `core` already picks the right track. Split it into `ownSubtitles(info): Track?` (the rule) and the building of the `Choice`.
- A small post-processor in the bridge runs for each video once its details are known. It calls back into Kotlin with the video's languages, and `ownSubtitles` answers. Python then sets the track. The callback class is public and named in `consumer-rules.pro`, like `EventSink`, or R8 removes it.
- The picker offers "Subtitles, each in the video's own language" for playlists.
- The post-processor also reports "video 3 of 12". Without that, a run of videos with no subtitles sends nothing for 2 minutes, and the watchdog calls it a stall.
- Videos without subtitles are counted. The Done screen says "4 videos have no subtitles". If none has any, the job fails with a new `Failure.NoSubtitles` instead of "Something went wrong".
- **Pattern:** strategy by callback. The bridge asks, and `core` decides.

**Tried already (9b):** four made-up videos went through the bundled yt-dlp. A post-processor at the `pre_process` stage changed the track that yt-dlp had chosen, for each video on its own. A video without the right language gave no file and no error. A real playlist on the phone is still to be tried.

**Tests**
- `ownSubtitles` keeps every case that `subtitlesChoice` has today.
- `pytest`: a local playlist with own subtitles, automatic ones, only `.vtt`, and none.
- The APK stays under 30 MB (22.8 MB now).

### Item 6. Greek

**Problem.** All texts are in one file, in English only. The main plan §4 says the build generates `localeConfig`. It doesn't.

**Design**
- `values-el/strings.xml`, about 150 entries, with Greek plurals.
- `generateLocaleConfig = true` and `res/resources.properties` with the default language. Android 13 and later then list Greek under the app's language setting. No language switch of our own.
- `formatBytes` gets a `locale` parameter, with today's behaviour as the default. Greek writes "5,0 MB". The shared fixtures don't change.
- Greek store texts in `fastlane/metadata/android/el-GR/`.
- yt-dlp's own words stay English, under "Details". The sentence above them is ours, and is translated.

**Pattern:** the platform's resources. No code decides by language.

**Checks**
- Lint treats a missing translation as an error by default, and CI already runs it. Confirm it with one text left out on purpose.
- `ScreensTest` runs in Greek at 200% font size, on a narrow phone. Greek words are longer, and buttons are where it breaks.
- The owner reads every sentence before release. A machine check can't judge tone.

## 6. 0.1.0

### Item 11. Release checks

| # | Work | How | Who |
|---|---|---|---|
| a | TalkBack, 200% font, keyboard only | By hand on the phone and the tablet, through the whole flow. The About links are the open question in the main plan | together |
| b | The release checklist | Main plan §7.1: Doze, airplane mode, full storage, rotation, sharing during a job, `am kill`, `monkey` | Claude, with the phone connected |
| c | Upgrade test | Beta 14 with history, jobs and a sign-in, then 0.1.0 over it. Everything stays | Claude; the owner signs in |
| d | MobSF scan | In a local container, so the APK is not uploaded anywhere. High findings are fixed or explained in writing | Claude |
| e | Manifest review | One exported activity, nothing else of ours. A test reads the merged manifest and keeps it so | Claude |
| f | Pin GitHub Actions to commit hashes | The main plan §4 says they are pinned. All four workflows use version tags such as `@v5` | Claude |
| g | CycloneDX list of parts | A release asset, made in the release build. The plugin's hash is pinned like every other | Claude |
| h | Store screenshots | Phone and tablet, light and dark, English and Greek. Only freely licensed videos, such as the Blender films | Claude; the owner approves |
| i | Website | `main.js` takes the newest release, beta or not. Once a stable version exists it must prefer that one | Claude; the owner deploys |
| j | Developer verification | Register the package name and the key | **owner** |
| k | Key backup | The `.jks` file and its password, off this PC | **owner** |

**Pattern:** checks that can be code become code (e, f, g). A person does only what needs a person.

**Gate for 0.1.0:** a beta with the same code ran for at least 3 days. There is no open crash or data-loss bug. Items a–i and k are done. The main plan wants j before the first public beta, so it is late already.

## 7. 0.2.0

### Item 10. Transcription

The design exists in the main plan: §3.2 (`ProcessRunner`, `Ffmpeg`), §3.4 (`stt`) and step 8. It holds. This adds the order, the gates, and the one part it leaves open: jobs of more than one kind.

| Stage | Work | Module | Gate |
|---|---|---|---|
| 1 | **Spike:** whisper.cpp in its own process, both models, on two real phones. Measure time, peak memory, APK size, and priority with the screen off | throwaway | **Go or no-go.** The APK stays under 30 MB, and the base model needs at most half the audio's length |
| 2 | Lyrics and paragraph rules, ported from the desktop's `paragraphs.ts` | `core` | `fixtures/lyrics.json` passes on both platforms |
| 3 | Jobs of more than one kind | `app` | Every beta 14 and 0.1.0 job file still loads |
| 4 | `ProcessRunner` and `Ffmpeg`, plus `silencedetect` in the natives | `tools` | Cancel kills the child process. A silent child is stopped |
| 5 | `SttService`, the JNI layer, windows, thread choice, heat and memory guards | `stt` | Killing the process mid-job fails the job, and the app stays up |
| 6 | Model download, the Transcribe action, texts, settings | `app` | Same `.txt` as the desktop for the same file and model |

**Stage 3 in detail.** `Job` holds a `DownloadRequest` directly today.

```kotlin
@Serializable
sealed interface Work {
    @Serializable
    data class Download(val request: DownloadRequest) : Work

    @Serializable
    data class Transcribe(val file: SavedFile, val model: ModelId) : Work
}
```

- The queue, waiting, cancel, Undo, the saved list and the notification don't depend on the kind. They stay in one place.
- `JobRunner` keeps the lifecycle and hands the middle to a runner for the kind: `DownloadRunner` or `TranscribeRunner`. `AppGraph` wires both.
- `Work` is closed, so the compiler lists every place that must handle a new kind.
- Reading old files: a small serializer turns the old `request` field into `Work.Download`.
- This stage changes no behaviour. It lands alone, before any whisper code.

**Patterns**
- **Port and adapter:** `SpeechToText` in `core`, whisper in `stt`.
- **Strategy:** one runner per kind of job.
- **Worker process with messages:** only paths and numbers cross over.
- **Owned handle:** the native model sits in an `AutoCloseable` and is freed after every job.
- **Bounded pipeline:** windows of at most 10 minutes, cut at silences, one at a time.
- **State machine** for the model: absent, downloading, checking, ready, failed.

**Android rules:** transcription runs as a `mediaProcessing` foreground service on Android 15 and later, and as `dataSync` below (main plan §3.6). Low-memory phones don't show it.

## 8. What this plan leaves out

- Parallel downloads, Hilt, Room and WorkManager. The main plan weighed them, and nothing here changes that.
- Subtitles in a language the user picks. The video's own language comes first.
- Deleting saved files from inside the app. "Remove" only tidies the list.
- Desktop changes, except `lyrics.json`, which both apps share.

## 9. Open points

| Question | How it is settled |
|---|---|
| Why does a download go silent on the owner's phone: the network, or yt-dlp? | Item 8's journal will show it. Item 2 helps in both cases |
| Do the playlist subtitles work on a real site, on the phone? | First step of 9b. The mechanism works on the PC |
| Do managed devices exist for API 29, 37 and 16 KB pages? | First step of item 7 |
| How big does whisper make the APK? | The spike in item 10 |

**Settled on the PC, 2026-12-26**, with the bundled yt-dlp and a local server: a post-processor can change the subtitle track; the `.srt` conversion runs before the app is told the file's path; yt-dlp's trace is available where the bridge collects errors.

**Decisions for the owner**
1. Release 0.1.0 before transcription. Recommended: it reaches the testers who never get beta offers.
2. Greek as "εσύ" or "εσείς". Recommended: "εσύ", which matches the English tone.
