package models;

import java.time.Instant;
import java.time.format.DateTimeParseException;

import org.jsoup.Jsoup;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * A public Mastodon post
 *
 * @param id         the post's id on its Mastodon server
 * @param author     the account that wrote the post
 * @param createdAt  when the post was published, or null if Mastodon gave no
 *                   valid date
 * @param language   the language code of the post (for example "en"), or an
 *                   empty string if unknown
 * @param content    the post's text, as plain text without HTML
 * @param url        the link to the post on Mastodon
 * @param visibility the visibility of the post (for example "public")
 * @author Tahereh Bijani
 * @author Amr Abdalla
 */
public record Post(String id, Account author, Instant createdAt,
		String language, String content, String url, String visibility) {

	/**
	 * Creates a post from the JSON returned by the Mastodon API.
	 *
	 * @param json the post JSON object
	 * @return the post
	 */
	public static Post fromJson(JsonNode json) {
		return new Post(json.path("id").asText(""),
				Account.fromJson(json.path("account")),
				parseDate(json.path("created_at").asText("")),
				json.path("language").asText(""),
				Jsoup.parse(json.path("content").asText("")).text(),
				json.path("url").asText(""),
				json.path("visibility").asText(""));
	}

	/**
	 * Parses an ISO-8601 date such as "2026-11-01T12:00:00Z".
	 *
	 * @param isoDate the date text
	 * @return the date, or null if the text is not a valid date
	 */
	private static Instant parseDate(String isoDate) {
		try {
			return Instant.parse(isoDate);
		} catch (DateTimeParseException e) {
			return null;
		}
	}

	/**
	 * Returns a readable description of the post.
	 *
	 * @return the post's fields as text
	 */
	@Override
	public String toString() {
		return "Post {\n" + "id='" + id + '\'' + "\n" + "author= " + author
				+ "\n" + "created At= " + createdAt + "\n" + "language= '"
				+ language + '\'' + "\n" + "visibility= '" + visibility + '\''
				+ "\n" + "url= '" + url + '\'' + "\n" + "content= '" + content
				+ '\'' + "\n" + '}' + "\n";
	}
}