package com.fundadvisor.advice.service;

import com.fundadvisor.market.dto.SnapshotItem;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class AdviceRuleEngineTest {

    @Test
    void buildCandidatesShouldOnlyUseCnFundsForChinaRecommendations() {
        AdviceRuleEngine engine = new AdviceRuleEngine();

        List<Map<String, Object>> candidates = engine.buildCandidates(new ArrayList<SnapshotItem>());

        Set<String> cnCodes = new LinkedHashSet<String>();
        Set<String> cnAssetTypes = new LinkedHashSet<String>();
        Set<String> allCodes = new LinkedHashSet<String>();
        for (Map<String, Object> candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            String code = String.valueOf(candidate.get("code"));
            String market = String.valueOf(candidate.get("market"));
            String assetType = String.valueOf(candidate.get("asset_type"));
            allCodes.add(code);
            if ("CN".equalsIgnoreCase(market)) {
                cnCodes.add(code);
                cnAssetTypes.add(assetType);
            }
        }

        assertThat(cnCodes).containsExactlyInAnyOrder("008926", "110026", "021399", "000402", "000218");
        assertThat(cnAssetTypes).containsOnly("cn_fund");
        assertThat(allCodes).doesNotContain("511010", "510300", "159915", "510880", "518880");
    }
}
