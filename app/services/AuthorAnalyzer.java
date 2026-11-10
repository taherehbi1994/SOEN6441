package services;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.inject.Singleton;

import models.Account;
import models.Post;

/**
 * Author analysis: finds which authors contributed the most posts to a page of
 * search results.
 * <p>
 * Authors are grouped by {@link Account#equals(Object)}, which compares account
 * ids. The analysis works only on the posts it is given (the current page), so
 * it never calls Mastodon itself.
 *
 * @author Amr Abdalla
 */
@Singleton
public class AuthorAnalyzer {

	/**
	 * Ranking order: most posts first; ties broken alphabetically by
	 * {@code acct} (ignoring case).
	 */
	private static final Comparator<Map.Entry<Account, Long>> RANKING = Map.Entry
			.<Account, Long>comparingByValue().reversed()
			.thenComparing(entry -> entry.getKey().acct(),
					String.CASE_INSENSITIVE_ORDER);

	/**
	 * Ranks the authors of the given posts by how many of the posts each one
	 * wrote. Every author appears once. Null posts and posts without an author
	 * are ignored.
	 *
	 * @param posts the posts of one page of results; may be null
	 * @return an unmodifiable map from each author to their number of posts in
	 *         descending order
	 */
	public Map<Account, Long> rankAuthors(List<Post> posts) {

		if (posts == null) {
			return Collections.emptyMap();
		}

		Map<Account, Long> unsortedAuthorsToPostCount = posts.stream()
				.filter(post -> post != null && post.author() != null)
				.collect(Collectors.groupingBy(Post::author,
						Collectors.counting()));

		return unsortedAuthorsToPostCount.entrySet().stream().sorted(RANKING)
				.collect(Collectors.collectingAndThen(
						Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
								Long::sum, LinkedHashMap::new),
						Collections::unmodifiableMap));
	}
}
