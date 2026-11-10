# MAWA architecture

How the main components of MAWA fit together. Arrows point from the component
that calls to the component being called.

# Disclaimer
The following diagram was written by Claude Opus 5.5. We reviewed it and found no reasons to change it.

## Diagram

```mermaid
flowchart TD
    Browser["Browser"]
    Router["Router<br/>conf/routes"]
    Controller["Play Controller<br/>HomeController"]
    Search["Service<br/>SearchService<br/>cache of pages per hashtag + cursors"]

    subgraph Client["Mastodon Client"]
        direction TB
        ClientApi["MastodonClient<br/>(interface)"]
        RestClient["RestMastodonClient<br/>(Play WSClient)"]
    end

    Mastodon["Mastodon REST API<br/>GET /api/v1/timelines/tag/{hashtag}"]

    subgraph Analysis["Analysis components"]
        Sentiment["SentimentAnalyzer<br/>happy / sad / neutral"]
        Readability["Readability<br/>Flesch Reading Ease,<br/>Flesch-Kincaid Grade Level"]
        Authors["AuthorAnalyzer<br/>authors ranked by posts"]
    end

    Views["Twirl views<br/>index, results, postDetails,<br/>authors, error"]
    Models["Domain model, used by every layer:<br/>Post, Account, PostPage"]

    Browser -- "HTTP GET" --> Router
    Router --> Controller
    Controller -- "searchPosts / findPost" --> Search
    Search -- "fetchPostsByHashtag" --> ClientApi
    ClientApi -- "implemented by" --> RestClient
    RestClient -- "HTTPS + access token" --> Mastodon

    Controller -- "posts of a page" --> Sentiment
    Controller -- "one post" --> Readability
    Controller -- "posts of a page" --> Authors

    Controller -- "renders" --> Views
    Views -- "page averages" --> Readability
    Views -- "HTML" --> Browser

    Mastodon ~~~ Models
```

The same diagram as plain text, for viewers that do not render Mermaid:

```
                        Browser
                           |  HTTP GET          ^ HTML
                           v                    |
                 Router (conf/routes)           |
                           |                    |
                           v                    |
                  Play Controller  ---------> Twirl views
                  (HomeController)              |  (page averages)
                     |         |                v
                     |         +-----------> Analysis components
                     |                        - SentimentAnalyzer
                     v                        - Readability
                      Service                 - AuthorAnalyzer
                  (SearchService, cache)
                           |
                           v
                    Mastodon Client
        (MastodonClient interface, RestMastodonClient)
                           |  HTTPS + access token
                           v
                   Mastodon REST API
          GET /api/v1/timelines/tag/{hashtag}

   Domain model shared by every layer: Post, Account, PostPage
```

## Components

| Component | Responsibility |
|---|---|
| **Browser** | Sends the search, pagination and analysis requests and shows the HTML pages. |
| **Router** (`conf/routes`) | Maps each URL (`/`, `/hashtag`, `/post`, `/authors`) to a controller action. |
| **HomeController** | The single controller. Validates the hashtag, asks `SearchService` for posts, passes them to the analysis components, and renders a view or an error page with the right HTTP status. Every action that uses Mastodon is asynchronous. |
| **Twirl views** (`app/views`) | Render the search page, the results, a post's details, the author ranking and errors. The results view also asks `Readability` for the page's average scores. |
| **SearchService** | The single entry point for getting posts. Caches each page under its hashtag and cursors, so the same page is never requested twice; finds a single post in the cached pages. |
| **MastodonClient** | Interface that hides where posts come from. |
| **RestMastodonClient** | Implements `MastodonClient` with the Mastodon REST API, using Play's `WSClient`. Sends `limit=40`, `max_id` / `min_id` and the access token, turns the JSON into `Post`s and reads the pagination cursors from the `Link` header. |
| **SentimentAnalyzer** | Classifies each post as happy, sad or neutral from word, emoji and emoticon lists, and works out the overall sentiment of a page (more than 70% happy or sad posts). |
| **Readability** | Computes the Flesch Reading Ease and Flesch-Kincaid Grade Level of a post, and their averages over a page. |
| **AuthorAnalyzer** | Counts the posts of each author on a page and ranks the authors, most posts first. |
| **Post, Account, PostPage** | Immutable records shared by every layer. They do not depend on the REST API, so posts from the streaming API in Delivery 2 can use the same model. |

## Flow of a search

1. The browser requests `/hashtag?hashtag=java`.
2. The router calls `HomeController.fetchHashtagTimeline`, which checks the
   hashtag.
3. `SearchService` returns the page from its cache, or asks the Mastodon client
   for it and caches the request.
4. `RestMastodonClient` calls `GET /api/v1/timelines/tag/java?limit=40` and
   turns the answer into a `PostPage`.
5. The controller passes the posts to `SentimentAnalyzer` and renders the
   results view, which also shows the page's average readability.
6. Clicking **Readability** or **Top authors on this page** calls `/post` or
   `/authors` with the same hashtag and cursors, so `SearchService` answers from
   the cache instead of calling Mastodon again.
