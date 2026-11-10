# MAWA design document

A short description of the design of MAWA, Delivery 1. The component diagram
is in [ARCHITECTURE.md](ARCHITECTURE.md), and how to install, configure and
use the application is in [README.md](README.md).

## 1. Domain model

The domain model is a small set of immutable types in `app/models`. They hold
data only and have no knowledge of HTTP, Play or how the posts were fetched.

| Type | Kind | What it represents |
|---|---|---|
| `Account` | record | The author of a post: `id`, `username`, `acct` (the handle used to mention them), `displayName`, `locked`, `bot`. Two accounts are equal when their **id** is equal, so posts by the same person are grouped together even if their display name changes. |
| `Post` | record | One public post: `id`, `author` (an `Account`), `createdAt`, `language`, `content` (plain text, HTML removed), `url`, `visibility`. |
| `PostPage` | record | One page of results: the `posts` (newest first) and the two pagination cursors, `olderCursor` and `newerCursor`, each empty when there is no page in that direction. |
| `Sentiment` | enum | The result of sentiment analysis: `HAPPY` `:-)`, `SAD` `:-(` or `NEUTRAL` `:-|`, with the rule that decides between them (more than 70% happy or sad). |

Records were chosen because the data never changes once read: they are
thread-safe, have no setters to misuse, and give `equals`, `hashCode` and
accessors for free.

`Post.fromJson` and `Account.fromJson` turn Mastodon's JSON *status* and
*account* objects into these records. The Mastodon streaming API sends the same
status objects, so these factories work for both delivery mechanisms.

## 2. Responsibility of each major component

| Component | Responsibility |
|---|---|
| `HomeController` | The only controller. Validates and cleans the hashtag, asks `SearchService` for a page, passes the posts to the analysis components and renders a view, or an error page with the right HTTP status. Contains no business logic. |
| `SearchService` | The single entry point for getting posts. Caches each page under its hashtag and cursors so Mastodon is asked for each page only once, decides whether a "Previous" page exists, and finds a single post among the cached pages. |
| `MastodonClient` / `RestMastodonClient` | Fetch one page of posts for a hashtag from Mastodon (see section 3). |
| `SentimentAnalyzer` | Classifies a post as happy, sad or neutral from lists of words, emojis and emoticons, and works out the overall sentiment of a page. |
| `Readability` | Computes the Flesch Reading Ease and Flesch-Kincaid Grade Level of a post, and their averages over a page. |
| `AuthorAnalyzer` | Counts the posts of each author on a page and ranks the authors, most posts first, ties ordered by handle. |
| Twirl views | Turn the results into HTML: search page, results, post details, author ranking, errors. |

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
- **Swappable by dependency injection.** `@ImplementedBy(RestMastodonClient.class)`
  tells Guice which implementation to use. Tests replace the client with a
  Mockito mock, so no test ever calls Mastodon; another implementation (for
  example a streaming one) can be injected the same way.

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

Overall, streams keep the processing declarative (*what* is computed rather
than *how* to loop), avoid mutable counters, and make each analysis a pure
function of its input, which is easy to test.

## 5. How the design can evolve toward Delivery 2

Delivery 2 replaces the request/response flow with the Mastodon streaming API,
Pekko actors and WebSockets. The current design prepares for this as follows:

- **A new client, same model.** A streaming client can read
  `/api/v1/streaming` and turn each incoming status into the same `Post`
  record with `Post.fromJson`. Only the code that *receives* posts changes; the
  `Post`, `Account` and `PostPage` types stay as they are.
- **Analysis code is reused unchanged.** `SentimentAnalyzer`, `Readability` and
  `AuthorAnalyzer` work on a list of posts and keep no state, so an actor can
  call them each time new posts arrive, on whatever posts it currently holds.
- **Immutable messages for actors.** Records are immutable and thread-safe, so
  `Post`s can be passed between actors as messages without copying.
- **Already asynchronous.** Controller actions and the Mastodon client already
  use `CompletionStage` and never block, which fits the actor and stream model.
- **The cache becomes actor state.** The role of `SearchService` (one source of
  posts per hashtag, shared by every analysis) maps onto an actor per search
  that holds the latest posts, instead of a map of cached pages.
- **The controller gains a WebSocket endpoint.** `HomeController` remains the
  single controller; a WebSocket action connects the browser to the actor of
  its search, which pushes updated posts and analysis results as they change.
