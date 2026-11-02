package models;

import java.util.List;
import java.util.Optional;

public record PostPage(List<Post> posts, Optional<String> olderCursor, Optional<String> newerCursor) {}