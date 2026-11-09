package services;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import javax.inject.Singleton;

import models.Account;
import models.Post;

/**
 * Author analysis: finds which authors contributed the most posts to a page of
 * search results, using the Java Streams API.
 * <p>
 * Authors are grouped by {@link Account#equals(Object)}, which compares account
 * ids, because display names are not unique and can change. The analysis works
 * only on the posts it is given (the current page), so it never calls Mastodon
 * itself.
 *
 * @author Amr Abdalla
 */
@Singleton
public class AuthorAnalyzer {

	/**
	 * Ranking order: most posts first; ties broken alphabetically by
	 * {@code acct} (ignoring case). Mastodon handles are unique ignoring case,
	 * so this gives one fixed order for the same posts.
	 */
	private static final Comparator<Map.Entry<Account, Long>> RANKING = Map.Entry
			.<Account, Long>comparingByValue().reversed()
			.thenComparing(entry -> entry.getKey().getAcct(),
					String.CASE_INSENSITIVE_ORDER);

	/**
	 * Ranks the authors of the given posts by how many of the posts each one
	 * wrote. Every author appears once, so ties are kept rather than cut off.
	 * Null posts and posts without an author are ignored.
	 * <p>
	 * Works in two steps: first the posts are counted per author into an
	 * unordered map, then its entries are sorted with {@link #RANKING} and
	 * collected into a {@link LinkedHashMap}. A LinkedHashMap keeps insertion
	 * order, so iterating the result gives the authors in ranking order (a
	 * plain HashMap would lose that order).
	 *
	 * @param posts the posts of one page of results; may be null
	 * @return an unmodifiable map from each author (as given on their first
	 *         post) to their number of posts, iterating most posts first; empty
	 *         if {@code posts} is null or has no usable posts
	 * @author Amr Abdalla
	 */
	public Map<Account, Long> rankAuthors(List<Post> posts) {

		if (posts == null) {
			return Collections.emptyMap();
		}

		Map<Account, Long> unsortedAuthorsToPostCount = posts.stream()
				.filter(post -> post != null && post.getAuthor() != null)
				.collect(Collectors.groupingBy(Post::getAuthor,
						Collectors.counting()));

		return unsortedAuthorsToPostCount.entrySet().stream().sorted(RANKING)
				.collect(Collectors.collectingAndThen(
						Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
								Long::sum, LinkedHashMap::new),
						Collections::unmodifiableMap));
	}
}
