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

    @Inject
    public SearchService(MastodonClient mastodonClient) {
        this.mastodonClient = mastodonClient;
    }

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