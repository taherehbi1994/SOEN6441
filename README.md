# MAWA: Mastodon Analysis Web App

A Play Framework (Java) web application that analyzes public Mastodon posts for
an input hashtag. It shows the posts of a hashtag **live**: the 10 latest posts
appear as soon as you search, and new posts are pushed to the page as they are
published, over a WebSocket, by Pekko actors. For the posts of a search it shows
their average readability, the overall and per-post sentiment, and the
contribution of each author.

This application is made for SOEN 6441, Delivery 1 and Delivery 2.

**Delivery 1**

Feature | Team member |
---|---|
Play setup | All members |
Post display | Tahereh Bijani |
Caching | Tahereh Bijani |
Post readability (Flesch Reading Ease and Flesch-Kincaid Grade Level) | Tahereh Bijani |
Error handling | Maliheh Sharafi |
Sentiment analysis (happy, sad or neutral) | Maliheh Sharafi |
Hashtag search | Amr Abdalla |
Pagination | Amr Abdalla |
Author analysis (authors with the most posts) | Amr Abdalla |

**Delivery 2**

Feature | Team member |
---|---|
Live updates from Mastodon: `HashtagFetcherActor` (10 latest posts, then new posts, without duplicates) | Tahereh Bijani |
Live search over a WebSocket: `UserActor` (one per connection), `/ws` endpoint, live page | Amr Abdalla |
Supervision: `SupervisorActor` and its restart strategy | Maliheh Sharafi |
Supervision of the fetchers in `UserActor` (death watch, error shown to the user) | Amr Abdalla |
Per-post sentiment | Maliheh Sharafi |
Individual actor: `ReadabilityActor` | Tahereh Bijani |
Individual actor: `SentimentActor` | Maliheh Sharafi |
Individual actor: `AuthorAnalyzerActor`, live author ranking page | Amr Abdalla |

The architecture diagram is in [ARCHITECTURE.md](ARCHITECTURE.md), and the
design document is in [DESIGN.md](DESIGN.md).

## Install and run

**Requirements**

- A JDK, version 17 or newer.
- [sbt](https://www.scala-sbt.org/download/). The project pins sbt 1.13.0 in
  `project/build.properties`, and sbt downloads it and every library
  automatically on the first run.

**Run**

1. Set the Mastodon instance and access token (see the next two sections).
2. From the project folder, run:

   ```
   sbt run
   ```

3. Open <http://localhost:9000> in a browser.

That's it, you have the app running!

## Configure the Mastodon instance

MAWA reads the instance from the `MASTODON_INSTANCE` environment variable.
If it is not set, it uses `https://mastodon.social`.

The following table shows how to set it in your terminal:

| Shell | Command |
|---|---|
| Windows Command Prompt | `set MASTODON_INSTANCE=https://mastodon.social` |
| Windows PowerShell | `$env:MASTODON_INSTANCE = "https://mastodon.social"` |
| macOS / Linux | `export MASTODON_INSTANCE=https://mastodon.social` |

The mapping from environment variable to setting is in `conf/application.conf`
(`mastodon.instance`).

## Configure the access token

MAWA sends a user access token with every request. It reads the token from the
`MASTODON_ACCESS_TOKEN` environment variable.

**Getting a token**

1. Sign in to the team's Mastodon account on your instance.
2. Go to **Preferences → Development → New application**.
3. Give the application a name and select only the **`read:statuses`** scope.
4. Save, open the application and copy **Your access token**.

**Setting it**

Same as setting the MASTODON_INSTANCE:
| Shell | Command |
|---|---|
| Windows Command Prompt | `set MASTODON_ACCESS_TOKEN=your-token` |
| Windows PowerShell | `$env:MASTODON_ACCESS_TOKEN = "your-token"` |
| macOS / Linux | `export MASTODON_ACCESS_TOKEN=your-token` |

If the token is missing or wrong, Mastodon rejects the requests. On the live
page, the search is retried a few times and then MAWA shows "Mastodon is
unavailable, so live updates stopped"; on the static pages it shows "Mastodon
authentication failed. Please verify access token."

## Using the application

1. **Search.** On the home page, type a hashtag without the `#` (for example
   `java`) and press **Search**. Hashtags may contain only letters, digits and
   underscores. The page does not reload: the search is sent to the server over
   a WebSocket.
2. **Live posts.** The 10 latest posts of the hashtag appear right away. While
   the page is open, new posts are added at the top as they are published
   (highlighted for a few seconds), without refreshing the page. The status line
   shows **Live** and the number of posts. Each post shows its author,
   publication date and time, language, content as plain text, visibility, its
   sentiment, and a **View on Mastodon** link to the original post.
3. **Analysis of the search.** Above the posts, updated after every new post:
   - the **average readability** of the posts: Flesch Reading Ease and Grade
     Level;
   - the overall **sentiment** of the posts: happy `:-)`, sad `:-(` or neutral
     `:-|`.
4. **Top authors.** The **Top authors, live →** link opens the author ranking of
   the hashtag on its own page: every author, ranked by number of posts, with
   the authors tied for the most posts marked as **Top contributor**. The
   ranking is also live: it is updated as new posts arrive.
5. **Post readability.** The **Readability** button on a post opens its details
   page, with that post's Flesch Reading Ease and Flesch-Kincaid Grade Level.
6. **Older posts.** The **Older posts →** link under the list opens the posts
   published before the oldest one shown, 40 per page, on the Delivery 1 results
   page; from there, **Next →** goes to older posts and **← Previous** to newer
   ones, and **← Back to the live posts** returns to the live page.
7. **Another search.** Search another hashtag at any time: the page switches to
   it. The address of the page (for example `/?hashtag=java`) can be refreshed,
   bookmarked or shared to restart that search.

If something goes wrong, MAWA shows a message instead of a stack trace:
an invalid hashtag is rejected with a message under the search box; if the
connection to the server is lost, the page says so and reconnects by itself;
if Mastodon cannot be reached, the server retries several times (see
[DESIGN.md](DESIGN.md), supervision) and then the page shows **Live updates
stopped** and an error.

**The Delivery 1 pages** are still available: `/hashtag?hashtag=java` shows a
static page of 40 results with **Next →** / **← Previous** pagination, and its
own author analysis page. They are reached through **Older posts →**, and the
home page falls back to them when JavaScript is disabled. A search typed on
these pages starts a live search.

## Run the tests

| Task | Command | Output |
|---|---|---|
| Unit tests | `sbt test` | Results in the terminal |
| Test coverage (JaCoCo) | `sbt clean jacoco` | Results in the terminal and is stored in `target/scala-2.13/jacoco/report/html/index.html` |

The tests never call the real Mastodon API: the HTTP client, the Mastodon client
and the search service are replaced by Mockito mocks, so the tests need no
network or token. The actors are tested with the Pekko Typed TestKit
(`TestKitJunitResource`, `TestProbe`), and the WebSocket endpoint is tested end
to end with Pekko Streams.

Use `sbt clean jacoco` rather than `sbt jacoco` for the coverage report, so that
every test class is compiled and run again.

**Note:** The `doc/` folder contains the generated Javadoc HTML for the submission, with
private methods and the tests included.

**Using the project with Eclipse.** You will need to run `sbt eclipse` in order
to set up the environment in your Eclipse IDE, and to run it again whenever the
dependencies in `build.sbt` change (for example, Delivery 2 added the Pekko
TestKit). Eclipse and sbt compile into the same folders, so turn off Eclipse's
**Build Automatically** while using sbt. JaCoCo coverage can also be run from
within the IDE.

## Main architectural decisions

- **MVC with a single controller.** `HomeController` only validates input, calls
  the services and picks a view, or opens the WebSocket. All logic lives in the
  services and actors, and all data lives in the models. The pages are Twirl
  templates in `app/views`; the live page is updated by
  `public/javascripts/main.js`.
- **Mastodon is isolated behind an interface.** `MastodonClient` is the only
  place that knows where posts come from. `RestMastodonClient` implements it
  with Play's asynchronous `WSClient`, and Guice injects it through
  `@ImplementedBy`. No Mastodon wrapper library is used.
- **A source-independent domain model.** `Post`, `Account` and `PostPage` are
  immutable records that do not depend on the REST API. The live updates use the
  same `Post`s, and the analysis code is the same as in Delivery 1.
- **Server push over a WebSocket, with one actor per user.** Each WebSocket
  connection (each browser tab) gets its own `UserActor`, which keeps that
  user's search history. Play's `ActorFlow` creates it and gives it the
  connection; Pekko's `Adapter` lets it be a typed actor. When the tab closes,
  the `UserActor` and all its children are stopped.
- **One actor per task.** The `UserActor` coordinates; a `HashtagFetcherActor`
  follows the hashtag of the current search; `ReadabilityActor`,
  `SentimentActor` and `AuthorAnalyzerActor` each do one analysis. The analysis
  actors reuse the Delivery 1 analyses (`Readability`, `SentimentAnalyzer`,
  `AuthorAnalyzer`), so the operations are the same as in Delivery 1.
- **Let it crash, with supervision.** The fetcher does not handle Mastodon
  errors: it fails, and it is restarted with an exponential backoff (the
  strategy of `SupervisorActor`), at most five times. The `UserActor` watches it
  and tells the user when live updates stop.
- **Asynchronous, non-blocking actions.** Every action that uses Mastodon
  returns a `CompletionStage<Result>`. No actor ever waits: Mastodon answers come
  back to the fetcher with `pipeToSelf`, and analysis results come back to the
  `UserActor` with the ask pattern.
- **Caching in the service layer (Delivery 1 pages).** `SearchService` caches
  each page under its hashtag (case-insensitive) and pagination cursors, so a
  hashtag page is requested from Mastodon only once. Live updates do not use
  this cache, so new posts are always found.
- **Pagination with Mastodon's cursors.** Each request asks for at most 40 posts
  (`limit=40`). The older and newer cursors come from Mastodon's `Link` header
  and are sent back as `max_id` and `min_id`. The live updates use `min_id` to
  ask only for posts newer than the newest one already seen.
- **Keeping connections healthy.** Play pings quiet WebSockets every 10 seconds
  so they are not closed as idle (`application.conf`, and `build.sbt` for
  `sbt run`), and requests to Mastodon time out after 5 to 10 seconds so that
  failures are detected quickly.

## Assumptions and limitations

- **Live updates poll Mastodon.** The fetcher asks the Mastodon REST API for
  new posts every 10 seconds; Mastodon's streaming API is not used (it is out of
  the scope of the project). New posts therefore appear up to 10 seconds after
  they are published.
- **Analyses cover the posts of the search.** On the live pages, readability,
  sentiment and the author ranking are computed for all the posts received since
  the search started. On the Delivery 1 pages they cover the up-to-40 posts of
  the page being viewed.
- **Each page has its own connection.** The live posts page and the live author
  ranking page each open their own WebSocket, so each has its own `UserActor`
  and its own posts: the ranking page starts from the 10 latest posts, not from
  the posts already collected on the posts page. The search history is kept per
  connection and is lost when the page is closed or refreshed (it is written to
  the log when the `UserActor` stops).
- **Live updates stop after repeated failures.** If Mastodon cannot be reached
  for the five restarts of the fetcher (about half a minute to a minute), live
  updates stop and the user has to search again. If more than 10 posts were
  published while Mastodon was unreachable, only the 10 latest are shown.
- **The list of posts keeps growing.** A page left open keeps every post it
  received.
- **Post readability of new posts.** The **Readability** page finds posts
  through the Delivery 1 cache, so a post published after the hashtag was first
  loaded may not be found ("Post not found").
- **The Delivery 1 cache never expires.** A page already loaded is not fetched
  again until the application restarts. The cache is held in memory.
- **Hashtag format.** Only letters `A–Z`, digits and underscores are accepted,
  so hashtags in non-Latin scripts are rejected.
- **Sentiment.** Based on our own lists of happy and sad words, emojis and
  emoticons (mainly English). A post is happy or sad when more than 70% of its
  sentiment words are happy or sad; context such as negation ("not good") is
  not understood.
- **Readability.** Syllables are estimated from vowel groups, which is an
  approximation designed for English. Links, hashtags and mentions are ignored,
  and a post with no words scores 0.
- **Author ranking.** Authors are identified by account id. Authors with the
  same number of posts are listed alphabetically by their handle.
