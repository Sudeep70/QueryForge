package dev.queryforge.service;

public class ChallengeNotFoundException extends RuntimeException {
    public ChallengeNotFoundException(String id) {
        super("No curated challenge exists with id: " + id);
    }
}
