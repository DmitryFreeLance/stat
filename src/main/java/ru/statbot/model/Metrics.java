package ru.statbot.model;

public record Metrics(long posts, long views, long likes, long comments, long shares, int partialPosts) {
    public Metrics add(Metrics other) {
        return new Metrics(posts + other.posts, views + other.views, likes + other.likes,
                comments + other.comments, shares + other.shares, partialPosts + other.partialPosts);
    }

    public static Metrics empty() {
        return new Metrics(0, 0, 0, 0, 0, 0);
    }
}
