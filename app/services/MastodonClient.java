package services;

import java.util.Optional;
import java.util.concurrent.CompletionStage;

import com.google.inject.ImplementedBy;

import models.PostPage;

/**
 * The Mastodon Client from the MAWA architecture: the only place that knows
 * where posts come from.
 * 
 * @author Tahereh Bijani
 */
@ImplementedBy(RestMastodonClient.class)
public interface MastodonClient {

	CompletionStage<PostPage> fetchPostsByHashtag(String hashtag,
			Optional<String> olderThanId, Optional<String> newerThanId);
}