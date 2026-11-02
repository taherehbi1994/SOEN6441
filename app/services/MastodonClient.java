package services;

import com.google.inject.ImplementedBy;
import models.Post;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/**
 * The Mastodon Client from the MAWA architecture: the only place that knows
 * where posts come from.
 ***********************************
 * The rest of the application only asks "give me the posts for this hashtag"
 * and never sees URLs, tokens or JSON. Today the posts come from the Mastodon
 * REST API; in Delivery 2 a streaming implementation of this same interface
 * can be added without changing the code that uses it. It also lets the unit
 * tests use a fake client instead of calling the real Mastodon server.
 * Some parts was new so I ask chaGPT to explain the logic and give me some resources to learn
 *****************************************************
 * @author Tahereh Bijani
 */
@ImplementedBy(RestMastodonClient.class)
public interface MastodonClient {

    /**
     * Returns the most recent public posts tagged with the given hashtag.
     *
     * @param hashtag     the hashtag, without the # sign
     * @param olderThanId if present, only posts published before the post with
     *                    this id are returned (used by "Load more");
     *                    empty for the first page of results
     * @return the posts, newest first, once they have been received
     */
    CompletionStage<List<Post>> fetchPostsByHashtag(String hashtag, Optional<String> olderThanId);
}