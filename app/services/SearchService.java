package services;

import models.Post;
import models.PostPage;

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

	/** Client used to fetch pages that are not cached yet. */
	private final MastodonClient mastodonClient;

	/** Pages already requested, keyed by hashtag and cursors. */
	private final Map<String, CompletionStage<PostPage>> cache = new ConcurrentHashMap<>();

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
	 * Returns one page of posts for a hashtag, from the cache when possible.
	 * <p>
	 * At most one of the two cursors is normally present: {@code maxId} for the
	 * next (older) page, {@code minId} for the previous (newer) page, and
	 * neither for the first page. If the returned page reaches the top of the
	 * timeline (the newest post of the cached first page), its newer cursor is
	 * removed so no "Previous" link is offered.
	 *
	 * @param hashtag the hashtag, without the # sign
	 * @param maxId   if present, return the posts older than this id
	 * @param minId   if present, return the posts newer than this id
	 * @return the page of posts, newest first, with its pagination cursors,
	 *         once it is available
	 */
	public CompletionStage<PostPage> searchPosts(String hashtag,
			Optional<String> maxId, Optional<String> minId) {
		
		CompletionStage<PostPage> page = fetchCached(hashtag, maxId, minId);
		CompletionStage<PostPage> firstPage = fetchCached(hashtag,
				Optional.empty(), Optional.empty());
		return page.thenCombine(firstPage,
				(current, first) -> reachesTop(current, first)
						? withoutNewer(current)
						: current);
	}

	/**
	 * Returns the cached request for a page, or starts and caches a new one.
	 * A request that fails is removed from the cache so it can be retried.
	 *
	 * @param hashtag the hashtag, without the # sign
	 * @param maxId   if present, fetch the posts older than this id
	 * @param minId   if present, fetch the posts newer than this id
	 * @return the page of posts once it is available
	 */
	private CompletionStage<PostPage> fetchCached(String hashtag,
			Optional<String> maxId, Optional<String> minId) {
		String key = cacheKey(hashtag, maxId, minId);
		CompletionStage<PostPage> request = cache.computeIfAbsent(key,
				k -> mastodonClient.fetchPostsByHashtag(hashtag, maxId, minId));
		request.whenComplete((page, error) -> {
			if (error != null) {
				cache.remove(key, request);
			}
		});
		return request;
	}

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