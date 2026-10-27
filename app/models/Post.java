package models;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import org.jsoup.Jsoup;

public class Post {

    private final String id;
    private final Account author;
    private final Instant createdAt;
    private final String language;
    private final String content;
    private final String url;
    private final String visibility;

    public Post(String id, Account author, Instant createdAt, String language, String content, String url,
	    String visibility) {
	this.id = id;
	this.author = author;
	this.createdAt = createdAt;
	this.language = language;
	this.content = content;
	this.url = url;
	this.visibility = visibility;
    }

    public static Post fromJson(JsonNode json) {
    	 return new Post(json.path("id").asText(""), Account.fromJson(json.path("account")),
    	            parseDate(json.path("created_at").asText("")), json.path("language").asText(""),
    	            Jsoup.parse(json.path("content").asText("")).text(), json.path("url").asText(""),
    	            json.path("visibility").asText(""));
    }

    private static Instant parseDate(String isoDate) {
	try {
	    return Instant.parse(isoDate);
	} catch (DateTimeParseException e) {
	    return null;
	}
    }

    public String getId() {
	return id;
    }

    public Account getAuthor() {
	return author;
    }

    public Instant getCreatedAt() {
	return createdAt;
    }

    public String getLanguage() {
	return language;
    }

    public String getContent() {
	return content;
    }

    public String getUrl() {
	return url;
    }

    public String getVisibility() {
	return visibility;
    }
    
    @Override
    public String toString() {
        return "Post {\n" +
                "id='" + id + '\'' + "\n" +
                "author= " + author + "\n" +
                "created At= " + createdAt + "\n" +
                "language= '" + language + '\'' + "\n" +
                "visibility= '" + visibility + '\'' + "\n" +
                "url= '" + url + '\'' + "\n" +
                "content= '" + content + '\'' + "\n" +
                '}' + "\n";
    }
}