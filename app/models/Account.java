package models;

import com.fasterxml.jackson.databind.JsonNode;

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

    @Override
    public String toString() {
	return "Account {" + "id='" + id + '\'' + ", username='" + username + '\'' + ", acct='" + acct + '\''
			+ ", displayName='" + displayName + '\'' + ", locked=" + locked
			+ ", bot=" + bot + '}';
}
}