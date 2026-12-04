# MAWA architecture

How the main components of MAWA fit together. Arrows point from the component
that calls (or sends a message) to the component being called.

# Disclaimer
The following diagrams were written by Claude Opus 5.5. We reviewed them and found no reasons to change them.

## Diagram

```mermaid
flowchart TD
    Browser["Browser<br/>main.js"]
    Router["Router<br/>conf/routes"]
    Controller["Play Controller<br/>HomeController"]
    ActorFlow["Play ActorFlow<br/>(one per WebSocket)"]

    subgraph Actors["Pekko actors, one tree per WebSocket connection"]
        direction TB
        User["UserActor<br/>search history, current search"]
        Fetcher["HashtagFetcherActor<br/>10 latest, then new posts every 10 s<br/>(supervised: restart with backoff)"]
        ReadabilityA["ReadabilityActor"]
        SentimentA["SentimentActor"]
        AuthorsA["AuthorAnalyzerActor"]
    end

    Search["Service<br/>SearchService<br/>cache of pages (Delivery 1 pages)"]

    subgraph Client["Mastodon Client"]
        direction TB
        ClientApi["MastodonClient<br/>(interface)"]
        RestClient["RestMastodonClient<br/>(Play WSClient)"]
    end

    Mastodon["Mastodon REST API<br/>GET /api/v1/timelines/tag/{hashtag}"]

    subgraph Analysis["Analysis components (Delivery 1)"]
        Sentiment["SentimentAnalyzer"]
        Readability["Readability"]
        Authors["AuthorAnalyzer"]
    end

    Views["Twirl views<br/>index (live page), liveAuthors,<br/>results, postDetails, authors, error"]

    Browser -- "HTTP GET (pages)" --> Router
    Browser <-->|"WebSocket /ws: searches in,<br/>posts and analyses out (JSON)"| ActorFlow
    Router --> Controller
    Controller -- "ws(): one per connection" --> ActorFlow
    ActorFlow -- "creates, forwards Search" --> User
    User -- "spawns, stops, watches" --> Fetcher
    Fetcher -- "NewPosts" --> User
    User -- "ask: ComputeAverage" --> ReadabilityA
    User -- "ask: AnalyzePostsRequest" --> SentimentA
    User -- "ask: RankAuthors" --> AuthorsA
    Fetcher -- "fetchNewerPosts" --> Search
    Controller -- "searchPosts / findPost" --> Search
    Search -- "fetchPostsByHashtag" --> ClientApi
    ClientApi -- "implemented by" --> RestClient
    RestClient -- "HTTPS + access token" --> Mastodon

    ReadabilityA --> Readability
    SentimentA --> Sentiment
    AuthorsA --> Authors
    Controller -- "Delivery 1 pages" --> Analysis
    Controller -- "renders" --> Views
    Views -- "HTML" --> Browser
```

The same diagram as plain text, for viewers that do not render Mermaid:

```
                      Browser (main.js)
          HTTP GET |  ^ HTML            ^ | WebSocket /ws (JSON)
                   v  |                 | v
          Router (conf/routes)       Play ActorFlow (one per connection)
                   |                     |  creates, forwards searches
                   v                     v
          Play Controller -----------> UserActor (one per connection)
          (HomeController)              |  spawns + supervises + watches
             |        |                 |-----> HashtagFetcherActor (current search)
             |        |                 |          | every 10 s: fetchNewerPosts
             |        |                 |          v
             |        |                 |        SearchService
             |        |                 |  ask after each update:
             |        |                 |-----> ReadabilityActor  ---> Readability
             |        |                 |-----> SentimentActor    ---> SentimentAnalyzer
             |        |                 '-----> AuthorAnalyzerActor --> AuthorAnalyzer
             |        |
             |        '--> Twirl views (live page, live authors, Delivery 1 pages)
             v
          SearchService (cache of pages, Delivery 1 pages)
             |
             v
          Mastodon Client (MastodonClient interface, RestMastodonClient)
             |  HTTPS + access token
             v
          Mastodon REST API  GET /api/v1/timelines/tag/{hashtag}

   Domain model shared by every layer: Post, Account, PostPage, Sentiment
```

## Actor tree

Each browser tab that opens the WebSocket gets its own tree:

```
Play's ActorSystem
└── ActorFlow's actor                  (created by Play for the connection)
    └── UserActor                      (search history, current search)
        ├── fetcher-<hashtag>-<n>      HashtagFetcherActor, supervised (restart with backoff, at most 5)
        ├── readability                ReadabilityActor, supervised
        ├── sentiment                  SentimentActor, supervised
        └── authors                    AuthorAnalyzerActor, supervised
```

When the WebSocket closes, Play stops the `UserActor`, which stops all of its
children (and the fetcher's timer).

## Components

| Component | Responsibility |
|---|---|
| **Browser** (`main.js`) | Sends the search over the WebSocket and shows what the server pushes: posts, readability, sentiment (live page) or the author ranking (live authors page). Reconnects by itself if the connection is lost. |
| **Router** (`conf/routes`) | Maps each URL (`/`, `/ws`, `/live/authors`, `/hashtag`, `/post`, `/authors`) to a controller action. |
| **HomeController** | The single controller. Renders the pages, validates hashtags, and in `ws()` creates one `UserActor` per WebSocket connection with Play's `ActorFlow`, turning each browser message into a `Search`. |
| **UserActor** | One per connection. Keeps the search history; for each search stops the previous fetcher and spawns a supervised one; sends new posts to the browser without duplicates or results of older searches; asks the three analysis actors after each update and sends their results; tells the user when live updates stop. |
| **HashtagFetcherActor** | Follows one hashtag: sends the 10 latest posts, then every 10 seconds the posts newer than the newest one seen. Fails when Mastodon fails, so that its supervisor restarts it. |
| **SupervisorActor** | Defines the restart strategy used for the children of the `UserActor` (`superviseChild`: restart with exponential backoff, at most 5 restarts). |
| **ReadabilityActor** / **SentimentActor** / **AuthorAnalyzerActor** | One individual task each: average readability, overall and per-post sentiment, author ranking. Stateless; each answers the actor given in the request. |
| **Twirl views** (`app/views`) | The live page (`index`), the live author ranking (`liveAuthors`), and the Delivery 1 pages: results, post details, author ranking, errors. |
| **SearchService** | The single entry point for getting posts. Caches the pages of the Delivery 1 pages, and gets the newest posts without the cache for the live updates. |
| **MastodonClient** / **RestMastodonClient** | The only place that knows the Mastodon REST API (see DESIGN.md, section 3). |
| **SentimentAnalyzer**, **Readability**, **AuthorAnalyzer** | The Delivery 1 analyses, used by the analysis actors and by the Delivery 1 pages. |
| **Post, Account, PostPage, Sentiment** | Immutable records (and an enum) shared by every layer. |

## Flow of a live search

1. The browser opens the WebSocket `/ws`. `HomeController.ws()` lets Play's
   `ActorFlow` create a `UserActor` for this connection.
2. The user searches `java`: the page sends `{"hashtag":"java"}`, which the
   controller turns into a `Search("java")` for the `UserActor`.
3. The `UserActor` validates the hashtag, adds it to the history, stops the
   fetcher of the previous search, and spawns a supervised
   `HashtagFetcherActor` for `java`, which it watches.
4. The fetcher asks `SearchService` for the latest posts (without the cache);
   `RestMastodonClient` calls `GET /api/v1/timelines/tag/java`. The answer comes
   back to the fetcher as a message, and it sends the 10 latest posts to the
   `UserActor`.
5. The `UserActor` sends them to the browser as `{"type":"posts",...}`, then
   asks the three analysis actors to analyse the posts of the search and sends
   each result (`readability`, `sentiment`, `authors`) as it arrives.
6. Every 10 seconds the fetcher asks for posts newer than the newest one seen;
   new posts go through steps 5 again, and the page adds them at the top.
7. If Mastodon fails, the fetcher fails and is restarted with backoff. After 5
   failed restarts it stops; the `UserActor` sees it through death watch and
   the page shows that live updates stopped.
8. When the tab is closed, the WebSocket closes and Play stops the `UserActor`
   and its children.

The Delivery 1 pages still work as before: `/hashtag`, `/post` and `/authors`
ask `SearchService` for a page (from its cache when possible) and render it.
