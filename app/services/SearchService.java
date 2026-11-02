package services;

import models.Post;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Service layer of MAWA: the single entry point for getting posts.
 * 
 * Every page (search results and the individual analysis pages) asks this
 * service for posts instead of calling Mastodon directly. The first time a
 * hashtag is requested, the posts are fetched through the MastodonClient and
 * remembered; later requests for the same hashtag reuse the remembered posts,
 * so Mastodon is never queried twice for the same hashtag (section 5.3.7).
 * If a request to Mastodon fails, it is not remembered, so the user can
 * simply try again later.

 * Some of the part have been asked from Cursor
 *
 * @author Tahereh Bijani
 */
@Singleton
public class SearchService {

    /** Client used to fetch posts that are not cached yet. */
    private final MastodonClient mastodonClient;

    /** Posts already requested, by hashtag and page. */
    private final Map<String, CompletionStage<List<Post>>> cache = new ConcurrentHashMap<>();

    /**
     * Creates the service. Play provides the MastodonClient implementation.
     *
     * @param mastodonClient the client used to fetch posts from Mastodon
     */
    @Inject
    public SearchService(MastodonClient mastodonClient) {
        this.mastodonClient = mastodonClient;
    }

    /**
     * Returns the posts for a hashtag, from the cache when possible.
     *
     * @param hashtag     the hashtag, without the # sign
     * @param olderThanId if present, the page of posts older than this id
     *                    ("Load more"); empty for the first page
     * @return the posts, newest first, once they are available
     */
    public CompletionStage<List<Post>> searchPosts(String hashtag, Optional<String> olderThanId) {
        String key = cacheKey(hashtag, olderThanId);
        CompletionStage<List<Post>> cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        CompletionStage<List<Post>> request = mastodonClient.fetchPostsByHashtag(hashtag, olderThanId);
        cache.put(key, request);
        request.whenComplete((posts, error) -> {
            if (error != null) {
                cache.remove(key, request);
            }
        });
        return request;
    }

   
    private String cacheKey(String hashtag, Optional<String> olderThanId) {
        return hashtag.toLowerCase(Locale.ROOT) + "|" + olderThanId.orElse("");
    }
}