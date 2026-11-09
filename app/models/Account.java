package models;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;

public class Account {

    private final String id;
    private final String username;
    private final String acct;
    private final String displayName;
    private final boolean locked;
    private final boolean bot;

    public Account(String id, String username, String acct, String displayName, boolean locked, boolean bot) {
	this.id = id;
	this.username = username;
	this.acct = acct;
	this.displayName = displayName;
	this.locked = locked;
	this.bot = bot;
    }

    public static Account fromJson(JsonNode json) {
	return new Account(json.path("id").asText(""), json.path("username").asText(""), json.path("acct").asText(""),
		json.path("display_name").asText(""), json.path("locked").asBoolean(false),
		json.path("bot").asBoolean(false));
    }

    public String getId() {
	return id;
    }

    public String getUsername() {
	return username;
    }

    public String getAcct() {
	return acct;
    }

    public String getDisplayName() {
	return displayName;
    }

    public boolean isLocked() {
	return locked;
    }

    public boolean isBot() {
	return bot;
    }

    /**
     * Two accounts are equal when they have the same account id, even if
     * other details (such as the display name) differ between posts.
     *
     * @param other the object to compare with
     * @return true if {@code other} is an Account with the same id
     * @author Amr Abdalla
     */
    @Override
    public boolean equals(Object other) {
	return other instanceof Account account && this.id.equals(account.id);
    }
    
    @Override
    public int hashCode() {
    	return Objects.hashCode(id);
    }

    @Override
    public String toString() {
	return "Account {" + "id='" + id + '\'' + ", username='" + username + '\'' + ", acct='" + acct + '\''
			+ ", displayName='" + displayName + '\'' + ", locked=" + locked
			+ ", bot=" + bot + '}';
}
}