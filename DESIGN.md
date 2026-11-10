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
| `HomeController` | The only controller. Validates and cleans the hashtag, asks `SearchService` for a page, passes the posts to the analysis components and renders a view, or an error page with the right HTTP status. |
| `SearchService` | The single entry point for getting posts. Caches each page under its hashtag and cursors so Mastodon is asked for each page only once, decides whether a "Previous" page exists, and finds a single post among the cached pages. |
| `MastodonClient` / `RestMastodonClient` | Fetch one page of posts for a hashtag from Mastodon (see section 3). |
| `SentimentAnalyzer` | Classifies a post as happy, sad or neutral from lists of words, and works out the overall sentiment of a page. |
| `Readability` | Computes the Flesch Reading Ease and Flesch-Kincaid Grade Level of each post, and their averages over a page. |
| `AuthorAnalyzer` | Counts the posts of each author on a page and ranks the authors, most posts first. |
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
function of its input, which is easy to read and test.

## 5. How the design can evolve toward Delivery 2
Since only `RestMastodonClient` depends on the Mastodon REST API, moving to the
streaming API mainly affects the client side: `MastodonClient` will need a
streaming method (or a new interface) that delivers posts as they arrive, with a
new implementation for the streaming API.

The `Post` and `Account` records and the analysis components
(`SentimentAnalyzer`, `Readability`, `AuthorAnalyzer`) can be reused unchanged.

The rest of the work is new: Pekko actors to receive and analyse posts per
search, a WebSocket action in `HomeController` with its route, and JavaScript in
the results page to show updates. `SearchService`'s cache will likely be
replaced by the actors' state.
