package com.example.dsfinal.scoring;

import org.springframework.stereotype.Component;

import com.example.dsfinal.model.SearchResult;

/** 依搜尋來源排名與跨來源命中共識計分，不分析頁面內容。 */
@Component("consensus")
public class ConsensusScorer implements ResultScorer {

    private static final int RANK_OFFSET = 60;
    private static final double SOURCE_CONSENSUS_WEIGHT = 0.5;

    @Override
    public double score(ScoringContext ctx, SearchResult result) {
        int rank = Math.max(1, result.rank());
        int sourceCount = result.sources() == null ? 0 : result.sources().size();
        double consensusMultiplier = 1.0
                + SOURCE_CONSENSUS_WEIGHT * Math.log1p(Math.max(0, sourceCount - 1));
        return consensusMultiplier / (RANK_OFFSET + rank);
    }

    @Override
    public String displayName() {
        return "多來源共識";
    }

    @Override
    public String description() {
        return "依搜尋來源最佳排名計分，並對多個來源共同命中的結果加分";
    }
}