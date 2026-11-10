package models;

import java.util.List;
import java.util.Optional;

/**
 * One page of posts for a hashtag, with the cursors needed to load the pages
 * next to it.
 *
 * @param posts       the posts on this page, newest first
 * @param olderCursor the id to send as {@code max_id} to get the next (older)
 *                    page, or empty if there are no older posts
 * @param newerCursor the id to send as {@code min_id} to get the previous
 *                    (newer) page, or empty if this page is the newest
 * @author Amr Abdalla
 */
public record PostPage(List<Post> posts, Optional<String> olderCursor,
		Optional<String> newerCursor) {
}