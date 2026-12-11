package dev.queryforge.service;

import dev.queryforge.domain.QueryChallenge;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class ChallengeCatalogTest {
    private final ChallengeCatalog catalog = new ChallengeCatalog();

    @Test
    void exposesOriginalChallengesAndAdditionalCuratedReadOnlyChallenges() {
        assertTrue(catalog.findAll().size() >= 6);
        assertTrue(catalog.findAll().stream().map(QueryChallenge::id).collect(java.util.stream.Collectors.toSet())
                .containsAll(Set.of("customer-orders", "review-queue", "date-window", "failed-payments", "product-range", "email-lookup")));
        Set<String> ids = new HashSet<>();
        Pattern selectOnly = Pattern.compile("(?is)^\\s*SELECT\\b.*");

        for (QueryChallenge challenge : catalog.findAll()) {
            assertTrue(ids.add(challenge.id()), "challenge IDs must be unique");
            assertTrue(selectOnly.matcher(challenge.querySql()).matches(), challenge.id());
            assertFalse(challenge.querySql().contains(";"), "one statement per curated query");
            assertEquals(challenge.parameters().size(),
                    challenge.querySql().chars().filter(character -> character == '?').count(),
                    "every placeholder needs one server-owned parameter");
            assertTrue(challenge.tableName().matches("[a-z_]+"));
            assertTrue(challenge.indexName().matches("idx_[a-z_]+"));
            assertTrue(challenge.createIndexSql().matches("(?is)^CREATE INDEX "
                    + Pattern.quote(challenge.indexName()) + " ON "
                    + Pattern.quote(challenge.tableName()) + " \\(.+\\)( INCLUDE \\(.+\\))?( WHERE .+)?$"));
            assertTrue(challenge.tableNames().stream().allMatch(name -> name.matches("[a-z_]+")));
            assertTrue(challenge.dropIndexSql().equals("DROP INDEX IF EXISTS " + challenge.indexName()));
        }
    }

    @Test
    void unknownChallengeCannotReachTheBenchmarkPath() {
        assertThrows(ChallengeNotFoundException.class, () -> catalog.getRequired("select-something"));
    }
}
