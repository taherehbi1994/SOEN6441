package services;

import com.google.inject.ImplementedBy;
import models.Post;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/**
 * The Mastodon Client from the MAWA architecture: the only place that knows
 * where posts come from.
 * @author Tahereh Bijani
 */
@ImplementedBy(RestMastodonClient.class)
public interface MastodonClient {

    CompletionStage<List<Post>> fetchPostsByHashtag(String hashtag, Optional<String> olderThanId);
}