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
 * 
 * Every page (search results and the individual analysis pages) asks this
 * service for posts instead of calling Mastodon directly. The first time a
 * hashtag is requested, the posts are fetched through the MastodonClient and
 * remembered; later requests for the same hashtag reuse the remembered posts,
 * so Mastodon is never queried twice for the same hashtag (section 5.3.7). If a
 * request to Mastodon fails, it is not remembered, so the user can simply try
 * again later.
 * 
 * Some of the part have been asked from Cursor
 *
 * @author Tahereh Bijani
 */
@Singleton
public class SearchService {

	/** Client used to fetch posts that are not cached yet. */
	private final MastodonClient mastodonClient;

	/** Posts already requested, by hashtag and page. */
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
	 * Returns the posts for a hashtag, from the cache when possible.
	 *
	 * @param hashtag     the hashtag, without the # sign
	 * @param olderThanId if present, the page of posts older than this id
	 *                    ("Load more"); empty for the first page
	 * @return the posts, newest first, once they are available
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

	private CompletionStage<PostPage> fetchCached(String hashtag,
			Optional<String> maxId, Optional<String> minId) {
		String key = cacheKey(hashtag, maxId, minId);
		CompletionStage<PostPage> cached = cache.get(key);
		if (cached != null) {
			return cached;
		}
		CompletionStage<PostPage> request = mastodonClient
				.fetchPostsByHashtag(hashtag, maxId, minId);
		cache.put(key, request);
		request.whenComplete((posts, error) -> {
			if (error != null) {
				cache.remove(key, request);
			}
		});
		return request;
	}

	/** True if this page includes the newest post of the cached first page. */
	private static boolean reachesTop(PostPage current, PostPage first) {
		if (first.posts().isEmpty()) {
			return true;
		}
		String topId = first.posts().get(0).getId();
		return current.posts().stream()
				.anyMatch(post -> post.getId().equals(topId));
	}

	private static PostPage withoutNewer(PostPage page) {
		return new PostPage(page.posts(), page.olderCursor(), Optional.empty());
	}

	private String cacheKey(String hashtag, Optional<String> maxId,
			Optional<String> minId) {
		return hashtag.toLowerCase(Locale.ROOT) + "|max=" + maxId.orElse("")
				+ "|min=" + minId.orElse("");
	}
}