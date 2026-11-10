package models;

import java.util.Objects;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * A Mastodon account, as returned by the Mastodon API with each post.
 *
 * @param id          the account's id on its Mastodon server
 * @param username    the username, without the server domain
 * @param acct        the username used to mention the account: just the
 *                    username for local accounts, or {@code username@domain}
 *                    for accounts on other servers
 * @param displayName the name shown on the account's profile
 * @param locked      whether the account must approve new followers
 * @param bot         whether the account is marked as automated
 * @author Amr Abdalla
 */
public record Account(String id, String username, String acct,
		String displayName, boolean locked, boolean bot) {

	/**
	 * Creates an account from the JSON returned by the Mastodon API. Missing
	 * text fields become empty strings, and missing flags become false.
	 *
	 * @param json the account JSON object
	 * @return the account
	 */
	public static Account fromJson(JsonNode json) {
		return new Account(json.path("id").asText(""),
				json.path("username").asText(""), json.path("acct").asText(""),
				json.path("display_name").asText(""),
				json.path("locked").asBoolean(false),
				json.path("bot").asBoolean(false));
	}

	/**
	 * Two accounts are equal when they have the same account id
	 *
	 * @param other the object to compare with
	 * @return true if {@code other} is an Account with the same id
	 */
	@Override
	public boolean equals(Object other) {
		return other instanceof Account account && this.id.equals(account.id);
	}

	/**
	 * Returns a hash code based on the account id, consistent with
	 * {@link #equals(Object)}.
	 *
	 * @return the hash code
	 */
	@Override
	public int hashCode() {
		return Objects.hashCode(id);
	}

	/**
	 * Returns a readable description of the account listing every field.
	 *
	 * @return the account's fields as text
	 */
	@Override
	public String toString() {
		return "Account {" + "id='" + id + '\'' + ", username='" + username
				+ '\'' + ", acct='" + acct + '\'' + ", displayName='"
				+ displayName + '\'' + ", locked=" + locked + ", bot=" + bot
				+ '}';
	}
}
