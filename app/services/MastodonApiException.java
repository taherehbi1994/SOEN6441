package services;

/**
 * Thrown when Mastodon answers with an error status, for example 401 when
 * the access token is invalid or 503 when the server is down, so that the
 * caller can show a meaningful message instead of a stack trace.
 * <p>
 * GenAI disclosure: drafted with Claude and reviewed by the author.
 *
 * @author Tahereh Bijani
 */
public class MastodonApiException extends RuntimeException {

    /** HTTP status code returned by Mastodon. */
    private final int status;

    /**
     * Creates the exception.
     *
     * @param status HTTP status code returned by Mastodon
     */
    public MastodonApiException(int status) {
        super("Mastodon returned HTTP status " + status);
        this.status = status;
    }

    /**
     * Returns the HTTP status code returned by Mastodon.
     *
     * @return the status code
     */
    public int getStatus() {
        return status;
    }
}