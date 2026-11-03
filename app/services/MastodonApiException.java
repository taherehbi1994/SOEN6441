package services;

/**
 * Thrown when Mastodon answers with an error status, for example 401 when
 * the access token is invalid or 503 when the server is down, so that the
 * caller can show a meaningful message instead of a stack trace.
 * @author
 */
public class MastodonApiException extends RuntimeException {

    /** HTTP status code returned by Mastodon. */
    private final int status;

    public MastodonApiException(int status) {
        super("Mastodon returned HTTP status " + status);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}