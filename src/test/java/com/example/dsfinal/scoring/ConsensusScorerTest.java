package com.example.dsfinal.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.model.SearchResult;

class ConsensusScorerTest {

    private final ConsensusScorer scorer = new ConsensusScorer();

    @Test
    void additionalSourcesIncreaseTheConsensusScore() {
        double oneSource = scorer.score(null, result(1, "google"));
        double twoSources = scorer.score(null, result(1, "google", "brave"));

        assertTrue(twoSources > oneSource);
        assertEquals(1.0 / 61, oneSource, 1e-12);
    }

    @Test
    void betterOriginalRankReceivesAHigherScore() {
        double firstPlace = scorer.score(null, result(1, "google"));
        double fifthPlace = scorer.score(null, result(5, "google"));

        assertTrue(firstPlace > fifthPlace);
    }

    private static SearchResult result(int rank, String... sources) {
        return new SearchResult("", "", "", List.of(sources), rank, 0, null, "", null);
    }
}