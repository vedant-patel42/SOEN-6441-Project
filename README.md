# MAWA — Mastodon Analysis Web App

A Play Framework (Java) web application that retrieves public Mastodon posts by
hashtag through the Mastodon REST API, analyses them, and presents the results
through a web interface.

Delivery 2 adds a **reactive live feed**: results are pushed from the server
over a WebSocket by Apache Pekko actors, with one actor per connected user. The
browser makes no repeated requests.

---

## Team

| Member | Individual task (§4.3) |
|---|---|
| Vedant Patel | Post readability (Flesch–Kincaid Grade Level, Flesch Reading Ease) |
| Om Patel | Statistical analysis |
| Vatsal Raviya | Sentiment analysis |
| Ajita Jane Antony Vincent | Word statistics |
| Jeyasurya Chandrasekaran | Author analysis |

---

## Prerequisites

| Requirement | Notes |
|---|---|
| JDK 17 or 21 | `java -version` to check. macOS: `brew install openjdk@21` |
| sbt | macOS: `brew install sbt`. Verify with `sbt --version` |
| Mastodon access token | Shared among teammates |

An IDE is optional. Play projects are built and run from sbt either way, not
from an IDE run button.

---

## Installation

```bash
git clone <this-repository-url>
cd mawa
```

## Configuring the Mastodon instance and access token

The application reads its Mastodon settings from **environment variables** and
never from source code, as Section 3 of the project requires.

1. Create a `.env` file in the root directory.

2. Open `.env` and fill in the token you were given:

   ```
   MASTODON_INSTANCE=https://mastodon.social
   MASTODON_ACCESS_TOKEN=<the team token>
   ```

3. Confirm git is ignoring it — this must print a `.gitignore` rule:

   ```bash
   git check-ignore -v .env
   ```

`conf/application.conf` names these two variables but contains no credential, so
it is safe to commit. The token is used with the `read:statuses` scope only.

## Running the application

```bash
set -a && source .env && set +a
sbt run
```

Then open <http://localhost:9000>.

`set -a` exports the sourced variables so that sbt — and therefore Play — can
see them. Without it the application starts but reports that no token is
configured.

The first run downloads Play, Scala and all dependencies; expect several
minutes. Later runs are fast. Play hot-reloads on save, so editing a Java file
or a template and refreshing the browser is enough — no restart. Changes to
`build.sbt` do require `reload` in the sbt shell.

If startup fails with `Address already in use`, a previous server is still
holding port 9000. Find it with `lsof -nP -iTCP:9000 -sTCP:LISTEN` and stop that
process, or run on another port with `sbt "run 9001"`.

---

## Using the application

There are two views, and they are deliberately different.

### The search view (Delivery 1) — `/`

Enter a hashtag **without** the `#` character (for example `java`) and press
Search. Results arrive one page at a time, 40 posts per request, with Previous
and Next links. Every analysis panel is rendered by the server as part of the
response.

From a result page you can also open **Top authors**, **Word Statistics**, and
any single post's details.

### The live feed (Delivery 2) — `/live`

Linked from the landing page. Enter a hashtag and the page:

1. shows the **10 latest** posts immediately;
2. then appends new posts as they appear, pushed by the server, with no further
   request from the browser;
3. fills in the readability, sentiment, statistics, top-authors and
   word-statistics panels as each analysis completes;
4. shows the search history for that connection only.

Open two browser tabs with different hashtags to see the per-user actors: each
tab keeps its own history and its own feed.

A hashtag with little traffic will sit still for a long time. `#art`, `#news`
and `#music` produce new posts within a minute and are better for a
demonstration than `#java`.

---

## Architecture

![MAWA architecture](docs/mawa-architecture.png)

### Delivery 2: the actor system

Every arrow below is either a constructor argument or a message. Nothing is
shared mutable state, which is why the only `synchronized` block in the project
is the one in `SearchCache` left from Delivery 1.

| Actor | Responsibility |
|---|---|
| `UserActor` | One per WebSocket connection. Holds that user's search history and the ids already sent. Fetches on a timer, de-duplicates, dispatches to the task actors, serialises every push. Computes nothing itself. |
| `SupervisorActor` | Spawns the task actors once for the whole application and defines the failure strategy: restart, at most 5 times per minute. Watches each child so a permanent death is logged rather than silent. |
| `ReadabilityActor` | Wraps `ReadabilityAnalyzer` (Vedant Patel). |
| `SentimentActor` | Wraps `SentimentAnalyzer` (Vatsal Raviya). |
| `StatisticsActor` | Wraps `StatisticsAnalyzer` (Om Patel). Carries its own restart strategy. |
| `AuthorAnalysisActor` | Wraps `AuthorAnalyzer` (Jeyasurya Chandrasekaran). |
| `WordStatsActor` | Wraps `WordStats` (Ajita Jane Antony Vincent). |

Supporting classes: `PostJson`, `StatisticsJson`, `AuthorJson` and
`WordStatsJson` serialise each push, every message tagged with a `type` field
so one browser handler can route all of them. `app/Module.java` is Play's auto-loaded Guice module and the bridge
between Guice and Pekko — Guice cannot inject into an actor, because Pekko
constructs actors, so the module receives the analysers and hands them to the
supervisor as constructor arguments.

### How a live update travels

```
Mastodon REST API
        │  fetchNewerThan(hashtag, sinceId)
        ▼
MastodonServiceImpl ──► SearchCache (accumulates; no page stored)
        │  CompletionStage<List<Post>>
        ▼  context.pipeToSelf
     UserActor ──── filters by status id ────► PostJson ──┐
        │                                                 │
        ├──► ReadabilityActor ──► Result ──► PostJson ─────┤
        ├──► SentimentActor   ──► Result ──► PostJson ─────┤
        ├──► StatisticsActor  ──► Result ──► StatisticsJson┤
        ├──► AuthorAnalysisActor ─► Result ─► AuthorJson ──┤
        └──► WordStatsActor   ──► Result ──► WordStatsJson ┤
                                                           ▼
                                              ActorRef<String>
                                                           │
                                                      WebSocket
                                                           ▼
                                                  live.scala.html
```

The five analyses are dispatched together and reported separately, so a slow
analysis delays its own panel and nothing else.

---

## Testing and coverage

```bash
sbt clean test      # 479 tests
sbt clean jacoco    # 100% branch coverage
sbt doc             # Javadoc into target/scala-2.13/api
```

No test contacts the live Mastodon API. HTTP is replaced either by
`FakeMastodonClient` / `FakeService` — hand-written fakes that count calls and
script a sequence of replies — or by Mockito, both of which §5.6 permits.

Actor tests use the Java Pekko Testkit. `ActorTestKit` is used wherever real
time has to pass, which is every test involving the refresh timer, supervision
or an asynchronous reply; `BehaviorTestKit` is used where a synchronous,
system-free run is enough.

`StreamController.stream()` has no test of its own. Its body is entirely a
callback Play invokes on a WebSocket upgrade, and it contains no branches — four
stream stages, two constant lambdas, one completion hook — so JaCoCo reports no
missed branches for it. A test server built to raise its line coverage would be
testing Play's upgrade handling rather than any decision made here. What matters
is covered in `UserActorTest`, and the path is exercised by hand.

---

## Assumptions and limitations

**Assumptions**
- Hashtags are entered without `#`, using only letters, digits and underscores.
  The live feed additionally strips a leading `#` rather than rejecting it.
- A valid access token (`read:statuses`) is set in `MASTODON_ACCESS_TOKEN`; the
  instance defaults to `https://mastodon.social`.
- Only public posts from the hashtag timeline are used.
- The analysis pages work on the posts already loaded for that hashtag.
- Top authors groups posts by account, not display name; ties are listed
  alphabetically.

**Limitations**
- The search view returns at most 40 posts per request; more are loaded with
  Previous / Next.
- The cache is in memory and unbounded: it never expires and is lost on restart.
- The live feed **polls Mastodon on the server** every 5 seconds and pushes what
  is new. Mastodon's streaming API is out of scope for this delivery, so a post
  can be up to 5 seconds old before it appears. The browser never polls.
- A new search issues one redundant request: the refresh timer can fire before
  the first fetch has been recorded, so the newest page is requested twice.
  De-duplication absorbs it and the cursor corrects itself on the next tick.
- The live analyses are computed over the posts currently displayed in that
  connection, not over every post ever cached for the hashtag.
- `play.server.websocket.periodic-keep-alive-max-idle` is set to 30 seconds
  because Pekko HTTP closes a connection that passes no bytes for 75 seconds,
  which would otherwise kill the feed on a quiet hashtag. The setting appears in
  both `conf/application.conf` and `build.sbt`: `sbt run` starts the HTTP server
  before the application classpath exists, so Play does not read server settings
  from `application.conf` in development.
- `StatisticsActor` supervises itself with an unlimited restart on
  `RuntimeException`. In Pekko Typed the innermost strategy wins, so the
  supervisor's 5-per-minute limit applies to the readability and sentiment
  actors but not to that one.
- The search view and the live feed are separate pages. The search view remains
  the Delivery 1 request/response implementation, including its pagination; it
  was not converted to a socket.
- Sentiment uses fixed word, emoji and emoticon lists.
- Readability assumes English text. Syllables are counted by a vowel-group
  heuristic, so scores are approximate; posts in non-Latin scripts have no
  vowels detected and score as easier than they are.
- Word statistics keeps common words such as "the" and "and".
- Top authors shows at most 10 authors, ranked over the 40 most recent posts
  rather than every page viewed. Word statistics covers every page viewed.
