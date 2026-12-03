package services;

/**
 * Cleans and checks the hashtags typed by users. Used both by the HTTP search
 * ({@code HomeController}) and by the live search over the WebSocket
 * ({@code UserActor}), so the rule lives in one place.
 *
 * @author Amr Abdalla
 */
public final class HashtagValidator {

	/** Letters A-Z (any case), digits and underscores, at least one. */
	private static final String VALID_HASHTAG = "^[a-zA-Z0-9_]+$";

	/**
	 * Static helper: not meant to be instantiated.
	 */
	private HashtagValidator() {
	}

	/**
	 * Strips leading and trailing whitespace and an optional leading '#'.
	 *
	 * @param raw the hashtag as typed by the user, may be {@code null}
	 * @return the cleaned hashtag, or an empty string if {@code raw} is
	 *         {@code null}
	 * @author Amr Abdalla
	 */
	public static String sanitize(String raw) {
		if (raw == null) {
			return "";
		}
		String trimmed = raw.trim();
		return trimmed.startsWith("#") ? trimmed.substring(1) : trimmed;
	}

	/**
	 * Checks whether a sanitized hashtag has a valid format: only letters,
	 * digits and underscores, and not empty.
	 *
	 * @param tag a hashtag already passed through {@link #sanitize(String)}
	 * @return true if the hashtag can be searched
	 * @author Amr Abdalla
	 */
	public static boolean isValid(String tag) {
		return tag != null && tag.matches(VALID_HASHTAG);
	}
}
