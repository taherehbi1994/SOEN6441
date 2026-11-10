# MAWA: Mastodon Analysis Web App

A Play Framework (Java) web application that analyzes public Mastodon posts for a an input hashtag. 
It features the overall post readability of the given posts, a sentiment analysis of them and
shows the contribution of each author to the hashtag.
This application is made for SOEN 6441, Delivery 1.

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

If the token is missing or wrong, Mastodon rejects the request and MAWA shows
"Mastodon authentication failed. Please verify access token."

## Using the application

1. **Search.** On the home page, type a hashtag without the `#` (for example
   `java`) and press **Search**. Hashtags may contain only letters, digits and underscores.
2. **Read the results.** Each post shows its author, publication date and time,
   language, content as plain text, visibility, and a **View on Mastodon** link
   to the original post.
3. **See the analysis of the page.** At the top of the results:
   - the overall **sentiment** of the posts on the page: happy `:-)`, sad `:-(`
     or neutral `:-|`;
   - the page's **average readability**: Flesch Reading Ease and Grade Level;
   - a **Top authors on this page →** link to the author analysis.
4. **Post readability.** The **Readability** button on a post opens its details
   page, with that post's Flesch Reading Ease and Flesch-Kincaid Grade Level.
5. **Author analysis.** The top authors page lists every author on the current
   page, ranked by number of posts, with the authors tied for the most posts
   marked as **Top contributor**.
6. **More results.** Use **Next →** for older posts and **← Previous** to go back
   to newer ones.

If something goes wrong (empty or invalid hashtag, no posts, Mastodon
unavailable, an HTTP error, a rejected token), MAWA shows a message and an
appropriate HTTP status code instead of a stack trace.

## Run the tests

| Task | Command | Output |
|---|---|---|
| Unit tests | `sbt test` | Results in the terminal |
| Test coverage (JaCoCo) | `sbt jacoco` | Results in the terminal and is stored in `target/scala-2.13/jacoco/report/html/index.html` |

The tests never call the real Mastodon API: the HTTP client, the Mastodon client
and the search service are replaced by Mockito mocks, so the tests need no
network or token.

**Note:** The `doc/` folder contains the generated Javadoc HTML for the submission, with
private methods and the tests included.

**Using the project with Eclipse.** you will need to run `sbt eclipse` in order to setup the environment in your Eclipse IDE. Jacoco coverage can also be run from within the IDE.

## Main architectural decisions

- **MVC with a single controller.** `HomeController` only validates input, calls
  the services and picks a view. All logic lives in the services, and all data lives in the models.
  The pages are Twirl templates in `app/views`.
- **Mastodon is isolated behind an interface.** `MastodonClient` is the only
  place that knows where posts come from. `RestMastodonClient` implements it
  with Play's asynchronous `WSClient`, and Guice injects it through
  `@ImplementedBy`. No Mastodon wrapper library is used.
- **A source-independent domain model.** `Post`, `Account` and `PostPage` are
  immutable records that do not depend on the REST API. The streaming API in
  Delivery 2 can produce the same `Post`s, and the analysis code stays the same.
- **Caching in the service layer.** `SearchService` caches each page under its
  hashtag (case-insensitive) and pagination cursors, so a hashtag page is
  requested from Mastodon only once. The cache stores the pending request
  itself, so simultaneous requests for the same page share one API call. Failed
  requests are removed so they can be retried. Every analysis page (sentiment,
  readability, authors) reads its posts from this cache.
- **Asynchronous, non-blocking actions.** Every action that uses Mastodon
  returns a `CompletionStage<Result>`. Nothing blocks waiting for a result.
- **Analysis as separate, stateless components.** `SentimentAnalyzer`,
  `Readability` and `AuthorAnalyzer` each take a list of posts and return a
  result, using Java Streams for the processing. They know nothing about HTTP
  or Mastodon, so they can be reused unchanged for streamed posts in Delivery 2.
- **Pagination with Mastodon's cursors.** Each request asks for at most 40 posts
  (`limit=40`). The older and newer cursors come from Mastodon's `Link` header
  and are sent back as `max_id` and `min_id`.

## Assumptions and limitations

- **Analyses cover the current page only.** Sentiment, average readability and
  the author ranking are computed for the up-to-40 posts on the page being
  viewed, not for every post ever made with the hashtag.
- **The cache never expires.** A page already loaded is not fetched again until
  the application restarts, so new posts appear only after a restart. The cache
  is held in memory and is lost on restart.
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
- **No real-time updates.** Pages are static until
  the user searches again or changes page.
