# MAWA design document

A short description of the design of MAWA.

## 1. Domain model

The domain model is a small set of immutable types in `app/models`. They hold
data only and have no knowledge of HTTP, Play or how the posts were fetched.

| Type | Kind | What it represents |
|---|---|---|
| `Account` | record | The author of a post: `id`, `username`, `acct` (the handle used to mention them), `displayName`, `locked`, `bot`. Two accounts are equal when their **id** is equal. |
| `Post` | record | A public post: `id`, `author` (an `Account`), `createdAt` (publication date/time), `language`, `content` (as plain text), `url` (link to original Mastodon post), `visibility`. |
| `PostPage` | record | A page of results: the `posts` and their two pagination cursors, `olderCursor` and `newerCursor`, each empty when there is no page in that direction. |
| `Sentiment` | enum | The result of sentiment analysis: `HAPPY` `:-)`, `SAD` `:-(` or `NEUTRAL` `:-|`, with the rule that decides between them. |

Records were chosen because the data never changes once read: they are
thread-safe and give accessors for free.

## 2. Responsibility of each major component

| Component | Responsibility |
|---|---|
| `HomeController` | The only controller. Validates and cleans the hashtag, asks `SearchService` for a page, passes the posts to the analysis components and renders a view, or an error page with the right HTTP status. Opens the WebSocket of the live search, with one `UserActor` per connection. |
| `SearchService` | The single entry point for getting posts. Caches each page under its hashtag and cursors so Mastodon is asked for each page only once, decides whether a "Previous" page exists, and finds a single post among the cached pages. |
| `MastodonClient` / `RestMastodonClient` | Fetch one page of posts for a hashtag from Mastodon (see section 3). |
| `SentimentAnalyzer` | Classifies a post as happy, sad or neutral from lists of words, and works out the overall sentiment of a page. |
| `Readability` | Computes the Flesch Reading Ease and Flesch-Kincaid Grade Level of each post, and their averages over a page. |
| `AuthorAnalyzer` | Counts the posts of each author on a page and ranks the authors, most posts first. |
| `HashtagValidator` | Cleans a hashtag (spaces, leading `#`) and checks its format. Shared by `HomeController` and `UserActor`. |
| Actors (`app/actors`) | The live search of Delivery 2: `UserActor`, `HashtagFetcherActor`, `SupervisorActor` and one actor per analysis (see section 5). |
| Twirl views | Turn the results into HTML: the live page, the live author ranking, and the Delivery 1 pages (results, post details, author ranking, errors). |

The analysis components are independent of each other and of Mastodon: each
takes posts (or text) and returns a value, with no shared state.

## 3. How Mastodon is isolated from the rest of the application

- **One interface.** `MastodonClient` has a single method,
  `fetchPostsByHashtag(hashtag, olderThanId, newerThanId)`, which returns a
  `CompletionStage<PostPage>`. The rest of the application only ever sees this
  interface and the domain records.
- **One implementation knows the API.** `RestMastodonClient` is the only class
  that knows the instance address, the access token, the endpoint
  `GET /api/v1/timelines/tag/{hashtag}`, the `limit`, `max_id` and `min_id`
  parameters, the JSON format, and that pagination cursors arrive in the `Link`
  header. It uses Play's `WSClient` directly; no Mastodon library is used.
- **Mastodon errors become an application exception.** A non-200 answer is
  turned into a `MastodonApiException` carrying the status code. The controller
  maps it to a user-friendly message and status (for example 401 for a wrong
  token) without knowing anything about HTTP calls to Mastodon.
- **Configuration is external.** The instance and token come from the
  `MASTODON_INSTANCE` and `MASTODON_ACCESS_TOKEN` environment variables through
  `conf/application.conf`; no secret is in the code.

## 4. Where Java Streams are used, and why

| Where | What the stream does | Why a stream |
|---|---|---|
| `RestMastodonClient.toPostPage` | Turns the JSON array of statuses into a list of `Post`s (`map(Post::fromJson)`). | A one-to-one transformation of every element, written as a single pipeline. |
| `SentimentAnalyzer.analyzeSinglePost` | Splits a post into tokens, cleans them (`map(trim)`, `map(toLowerCase)`, `filter`), and counts happy and sad tokens (`filter(set::contains).count()`). | Filtering and counting are what streams express most directly; required by the spec. |
| `SentimentAnalyzer.analyzeTimeline` / `analyzePosts` | Maps each post to its sentiment and counts the happy and sad ones. | Aggregates a page into one result without loops or counters. |
| `SentimentAnalyzer.readWords` | Reads a word-list file line by line (`lines()`), trims, lowercases and skips blank lines into a `Set`. | Processes the file lazily, one line at a time. |
| `AuthorAnalyzer.rankAuthors` | `groupingBy(Post::author, counting())` counts posts per author, then the entries are `sorted` by the ranking and collected into a `LinkedHashMap`. | Grouping and counting is one collector; sorting and collecting keep the ranking order in one pipeline. |
| `Readability` | Extracts words (`Matcher.results()`), counts sentences and syllables, and averages scores over a page (`mapToDouble(...).average()`). | Numeric streams give the average and the empty-page case (`orElse(0)`) directly. |
| `SearchService.findPost` / `reachesTop` | Searches the cached pages of a hashtag for a post (`filter`, `flatMap`, `findFirst`), and checks whether a page contains the newest post (`anyMatch`). | Short-circuiting operations stop as soon as the post is found. |
| `HashtagFetcherActor.onFetchDone` | Keeps the posts not seen yet (`filter`), orders them newest first (`sorted`), keeps at most 10 on the first load (`limit`), and finds the newest id (`max`). | Removing duplicates, ordering and limiting is one pipeline. |
| `UserActor.onNewPosts` / `toJson` | Keeps the posts not already sent to the browser (`filter`), and finds the highest post count of the ranking (`mapToLong(...).max()`) to mark the top contributors. | Filtering and finding a maximum without loops or counters. |

Overall, streams keep the processing declarative (*what* is computed rather
than *how* to loop), avoid mutable counters, and make each analysis a pure
function of its input, which is easy to read and test.

## 5. Delivery 2: live updates with actors

Delivery 2 turns the static search into a live one: the 10 latest posts are
shown at once, then new posts are pushed to the page as they are published. As
planned in Delivery 1, the domain model and the analyses did not change; the new
parts are the actors, a WebSocket endpoint and the JavaScript of the live page.

### 5.1 Actors and their messages

All actors use Pekko Typed: each one has its own `Command` interface listing the
messages it accepts, so a wrong message is a compile error. Messages are
immutable records, nested in the actor that receives them.

| Actor | One per | Receives | Sends |
|---|---|---|---|
| `UserActor` | WebSocket connection (browser tab) | `Search(hashtag)` from the browser; `WrappedNewPosts` from its fetcher (through a message adapter); `AnalysisResult` from the analysis actors (through the ask pattern); `FetcherStopped` (death watch) | JSON to the browser: `posts`, `readability`, `sentiment`, `authors`, `error` |
| `HashtagFetcherActor` | search | `Tick` (its own timer), `FetchDone` / `FetchFailed` (its own requests, with `pipeToSelf`) | `NewPosts(hashtag, posts)` to the actor given at creation |
| `ReadabilityActor` | user | `ComputePost`, `ComputeAverage` | `PostScores`, `AverageScores` |
| `SentimentActor` | user | `AnalyzePostsRequest` | `SentimentResult` (overall and per post) |
| `AuthorAnalyzerActor` | user | `RankAuthors(requestId, posts, replyTo)` | `AuthorRanking(requestId, ranking)` |
| `SupervisorActor` | – | (see 5.4) | – |

The three analysis actors are stateless: each request carries the posts and the
actor to answer, and each actor calls the Delivery 1 analysis (`Readability`,
`SentimentAnalyzer`, `AuthorAnalyzer`), so the operations are exactly those of
Delivery 1.

### 5.2 Why one `UserActor` per connection

The `UserActor` holds what belongs to one user: the search history, the current
hashtag and fetcher, and the posts of the current search. Since only its own
message handlers touch this state, one message at a time, no locks are needed
and no state is shared between users. Its lifetime is that of the connection:
when the tab closes, Play stops the `UserActor`, and stopping it stops all its
children, including the fetcher's timer, so nothing keeps polling Mastodon for a
closed tab. The `UserActor` coordinates but does no work itself: fetching and
analysing are delegated to its children.

### 5.3 Flow of a live search

1. The page opens the WebSocket `/ws`. `HomeController.ws()` accepts it with
   `WebSocket.Json.accept` and Play's `ActorFlow`, which creates the
   `UserActor` and gives it `out`, the reference whose messages go to the
   browser. `ActorFlow` creates classic actors, so the typed `UserActor` is
   wrapped with Pekko's `Adapter.props`, and `out` is turned into a typed
   reference with `Adapter.toTyped`. Each JSON message from the browser is
   turned into a `Search` before it reaches the actor.
2. On a `Search`, the `UserActor` validates the hashtag (`HashtagValidator`,
   shared with the controller), adds it to the history, stops the fetcher of
   the previous search, and spawns a new fetcher, supervised (5.4) and watched.
   Each fetcher gets a unique name (`fetcher-<hashtag>-<n>`), because a stopped
   child keeps its name until it has fully stopped.
3. The fetcher asks `SearchService.fetchNewerPosts` for the latest posts
   (without the Delivery 1 cache, so new posts are always found). The answer
   comes back as a message (`pipeToSelf`), so the actor never blocks. On the
   first answer it sends the 10 latest posts; then, every 10 seconds, only the
   posts newer than the newest one seen, newest first. A tick that arrives while
   a request is still running is ignored, so requests never overlap.
4. The fetcher replies to an `ActorRef<NewPosts>`. The `UserActor` cannot
   receive a `NewPosts` (it is not one of its commands), so it gives the fetcher
   a message adapter, which wraps each `NewPosts` into a `WrappedNewPosts`.
5. The `UserActor` sends the new posts to the browser, then asks the three
   analysis actors to analyse all the posts of the search (ask pattern, 5
   second timeout). Each answer becomes an `AnalysisResult` tagged with the
   number of the search, and is sent to the browser as soon as it arrives.

### 5.4 Supervision and fault tolerance

The fetcher follows the "let it crash" principle: it has no error-handling code.
When a request to Mastodon fails (Mastodon down, network error, wrong token,
timeout), it throws an exception.

- **Strategy.** The `UserActor` spawns the fetcher wrapped with
  `SupervisorActor.superviseChild`: on an exception, the fetcher is restarted
  with an exponential backoff (0.2 s, then doubling up to 5 s, with random
  jitter), at most 5 times. A restart creates a fresh fetcher, which loads the
  latest posts again, so live updates resume by themselves when Mastodon comes
  back. The backoff avoids hammering Mastodon while it is down. The analysis
  actors are spawned with the same strategy.
- **Giving up.** After 5 failed restarts the fetcher stops. The `UserActor`
  watches its fetchers (`watchWith`), so it receives a `FetcherStopped`; if that
  fetcher is the current one, it sends the browser an error and the page shows
  "Live updates stopped". Fetchers stopped by a new search are ignored.
- **Failures stay contained.** Only the failing fetcher is restarted: the
  `UserActor`, with the user's history and connection, and the actors of other
  users are not affected.
- **Detecting failures quickly.** Requests to Mastodon time out after 5 seconds
  without a connection and 10 seconds without an answer
  (`play.ws.timeout.*`), so a lost network is noticed in seconds rather than
  minutes.
- **`SupervisorActor`** also offers `create` and `CreateUserSession`, a
  top-level supervisor that spawns supervised `UserActor`s. The WebSocket path
  does not use it, because Play's `ActorFlow` creates the `UserActor` itself
  for each connection; the application uses its strategy through
  `superviseChild`.

### 5.5 No duplicates and no stale results

- The fetcher remembers the ids of the posts it sent and sends only new ones.
- A restarted fetcher starts again from the latest posts, so the `UserActor`
  also keeps the posts of the current search by id and sends only posts not
  already sent. The first answer of a search is always sent, even when empty,
  so the page can say that nothing was found.
- After a new search, an answer may still arrive from the previous fetcher or
  from an analysis of the previous search. The `UserActor` drops posts whose
  hashtag is not the current one, and analysis results whose search number is
  not the current one. The page also ignores messages for another hashtag, and
  skips posts it already shows.

### 5.6 The pages

- **The live page** (`index.scala.html`, `main.js`) opens the WebSocket, sends
  the search without reloading the page, replaces the list with the first
  answer and adds later posts at the top. It shows the average readability, the
  overall sentiment and the sentiment of each post. All text from Mastodon is
  inserted as text, never as HTML. If the connection is lost it reconnects with
  a growing delay and starts the search again.
- **The live author ranking** (`/live/authors`, `liveAuthors.scala.html`) opens
  its own WebSocket, so it has its own `UserActor`, and shows the ranking of the
  `AuthorAnalyzerActor`, updated after every new post, with the same layout as
  the Delivery 1 author page.
- **Keep-alive.** Play pings quiet WebSockets every 10 seconds, so a search on a
  quiet hashtag is not closed as idle.
- **The Delivery 1 pages** (`/hashtag`, `/post`, `/authors`) are unchanged and
  are used when JavaScript is disabled.

### 5.7 Testing

- **Actors** are tested with the Pekko Typed TestKit: a `TestKitJunitResource`
  runs one actor system per test class, and `TestProbe`s play the browser
  (`out`) or the actor waiting for an answer. Asynchronous results are awaited
  with `receiveMessage` / `expectNoMessage`, never with `sleep`.
- **Mastodon is mocked** with Mockito (`SearchService` and the HTTP client), so
  the tests need no network or token. Failures are simulated with failed
  futures, which also tests the supervision (restart, then giving up).
- **The WebSocket endpoint** is tested end to end: the test opens the flow of
  `ws()` with Pekko Streams, sends a search as JSON and checks the posts that
  come back, through the controller, `ActorFlow`, the `UserActor` and the
  fetcher.
