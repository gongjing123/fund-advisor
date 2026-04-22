package com.fundadvisor.market.service;

import com.fundadvisor.config.AppProperties;
import com.fundadvisor.integration.llm.LlmService;
import com.fundadvisor.market.dto.BottomCandidateItem;
import com.fundadvisor.market.dto.BottomCandidatesResponse;
import com.fundadvisor.market.dto.DailyLeaderItem;
import com.fundadvisor.market.dto.DailyValuePoint;
import com.fundadvisor.news.dto.NewsItem;
import com.fundadvisor.news.service.NewsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class BottomFishingService {
    private static final Logger log = LoggerFactory.getLogger(BottomFishingService.class);
    private static final int PRESELECT_LIMIT = 36;
    private static final int FINAL_LIMIT = 8;
    private static final int AI_EVAL_LIMIT = 5;
    private static final int MAX_MATCHED_NEWS = 4;

    private final CnMarketService cnMarketService;
    private final NewsService newsService;
    private final LlmService llmService;
    private final AppProperties appProperties;

    private static final class DownMetrics {
        private final int consecutiveDownDays;
        private final Double drop5d;
        private final Double drop10d;
        private final Double drop20d;
        private final double downScore;

        private DownMetrics(int consecutiveDownDays, Double drop5d, Double drop10d, Double drop20d, double downScore) {
            this.consecutiveDownDays = consecutiveDownDays;
            this.drop5d = drop5d;
            this.drop10d = drop10d;
            this.drop20d = drop20d;
            this.downScore = downScore;
        }
    }

    private static final class AiEvaluation {
        private Double score;
        private String verdict;
        private String reason;
        private String riskNote;
        private String timingNote;
        private String newsSummary;
    }

    public BottomFishingService(CnMarketService cnMarketService,
                                NewsService newsService,
                                LlmService llmService,
                                AppProperties appProperties) {
        this.cnMarketService = cnMarketService;
        this.newsService = newsService;
        this.llmService = llmService;
        this.appProperties = appProperties;
    }

    public BottomCandidatesResponse listBottomCandidates() {
        BottomCandidatesResponse response = new BottomCandidatesResponse();
        response.setUpdatedAt(LocalDateTime.now());
        response.setAiEnabled(isLlmConfigured());

        List<DailyLeaderItem> universe = cnMarketService.listOpenFundUniverse();
        if (universe == null || universe.isEmpty()) {
            response.setRulesOnly(true);
            response.setMessage("当前未获取到可筛选的场外基金列表");
            return response;
        }

        List<NewsItem> marketSupportiveNews = listSupportiveMarketNews();
        List<BottomCandidateItem> items = new ArrayList<BottomCandidateItem>();
        for (DailyLeaderItem leader : preselectUniverse(universe)) {
            BottomCandidateItem candidate = buildRuleCandidate(leader, marketSupportiveNews);
            if (candidate != null) {
                items.add(candidate);
            }
        }

        sortByRules(items);
        if (items.size() > FINAL_LIMIT) {
            items = new ArrayList<BottomCandidateItem>(items.subList(0, FINAL_LIMIT));
        }
        fillRanks(items);
        response.setItems(items);

        if (items.isEmpty()) {
            response.setRulesOnly(true);
            response.setMessage("当前未筛到同时满足明显回撤且有利好/政策支撑的场外基金");
            return response;
        }

        applyAiEvaluation(response);
        return response;
    }

    private List<DailyLeaderItem> preselectUniverse(List<DailyLeaderItem> universe) {
        List<DailyLeaderItem> sorted = new ArrayList<DailyLeaderItem>(universe);
        Collections.sort(sorted, new Comparator<DailyLeaderItem>() {
            @Override
            public int compare(DailyLeaderItem a, DailyLeaderItem b) {
                return Double.compare(safeDouble(a == null ? null : a.getChangePct()), safeDouble(b == null ? null : b.getChangePct()));
            }
        });
        if (sorted.size() > PRESELECT_LIMIT) {
            return new ArrayList<DailyLeaderItem>(sorted.subList(0, PRESELECT_LIMIT));
        }
        return sorted;
    }

    private BottomCandidateItem buildRuleCandidate(DailyLeaderItem leader, List<NewsItem> marketSupportiveNews) {
        if (leader == null || isBlank(leader.getCode())) {
            return null;
        }
        List<DailyValuePoint> series = cnMarketService.getCnFundDailyValueSeries(leader.getCode());
        DownMetrics metrics = computeDownMetrics(series);
        if (!passesDropGate(metrics)) {
            return null;
        }

        List<NewsItem> topicNews = newsService.getTopicNews(leader.getName(), leader.getCode());
        List<NewsItem> supportiveTopicNews = filterSupportiveTopicNews(topicNews);
        List<NewsItem> supportiveNews = mergeSupportiveNews(supportiveTopicNews, marketSupportiveNews);
        int bullishNewsCount = countBullish(supportiveNews);
        int policyNewsCount = countPolicySupportive(supportiveNews);

        if (supportiveTopicNews.isEmpty() && (!isStrongDrop(metrics) || policyNewsCount <= 0)) {
            return null;
        }
        if (supportiveNews.isEmpty()) {
            return null;
        }

        BottomCandidateItem item = new BottomCandidateItem();
        item.setCode(safeTrim(leader.getCode()));
        item.setName(safeTrim(leader.getName()));
        item.setMarket("CN");
        item.setAssetType("cn_fund");
        item.setAssetTag(safeTrim(leader.getAssetTag()));
        item.setLatestPrice(round4Nullable(leader.getLatestPrice()));
        item.setEstimateTime(safeTrim(leader.getTradeDate()));
        item.setConsecutiveDownDays(metrics.consecutiveDownDays);
        item.setDrop5d(round2Nullable(metrics.drop5d));
        item.setDrop10d(round2Nullable(metrics.drop10d));
        item.setDrop20d(round2Nullable(metrics.drop20d));
        item.setDownScore(round2(metrics.downScore));
        item.setBullishNewsCount(bullishNewsCount);
        item.setPolicyNewsCount(policyNewsCount);
        item.setMatchedNews(supportiveNews);
        item.setRulesOnly(true);
        item.setNewsSummary(buildRuleNewsSummary(supportiveTopicNews.size(), bullishNewsCount, policyNewsCount));
        return item;
    }

    private void applyAiEvaluation(BottomCandidatesResponse response) {
        List<BottomCandidateItem> items = response.getItems();
        if (items == null || items.isEmpty()) {
            response.setRulesOnly(true);
            response.setMessage("当前暂无可评估候选");
            return;
        }
        if (!isLlmConfigured()) {
            response.setRulesOnly(true);
            response.setMessage("已按近期跌幅、连跌和利好新闻筛出候选，但当前未配置 AI；界面仅展示 AI 结论，因此不显示规则筛选候选");
            return;
        }

        List<BottomCandidateItem> aiTargets = new ArrayList<BottomCandidateItem>(items.subList(0, Math.min(AI_EVAL_LIMIT, items.size())));
        try {
            Map<String, AiEvaluation> evaluations = evaluateWithAi(aiTargets);
            boolean applied = false;
            for (BottomCandidateItem item : items) {
                AiEvaluation evaluation = evaluations.get(item.getCode());
                if (evaluation == null) {
                    continue;
                }
                item.setAiScore(round2Nullable(evaluation.score));
                item.setAiVerdict(safeTrim(evaluation.verdict));
                item.setAiReason(safeTrim(evaluation.reason));
                item.setRiskNote(safeTrim(evaluation.riskNote));
                item.setTimingNote(safeTrim(evaluation.timingNote));
                if (!isBlank(evaluation.newsSummary)) {
                    item.setNewsSummary(safeTrim(evaluation.newsSummary));
                }
                item.setRulesOnly(false);
                applied = true;
            }

            if (!applied) {
                response.setRulesOnly(true);
                response.setMessage("已完成规则筛选，但 AI 未返回有效评估；界面仅展示 AI 结论，因此不显示规则筛选候选");
                return;
            }

            sortByAi(items);
            fillRanks(items);
            response.setRulesOnly(false);
            if (items.size() > AI_EVAL_LIMIT) {
                response.setMessage("已完成规则筛选，前" + AI_EVAL_LIMIT + "名补充 AI 二次判断，其余候选保留规则结果");
            } else {
                response.setMessage("已按近期跌幅、利好新闻和 AI 二次判断筛出抄底候选");
            }
        } catch (Exception e) {
            log.warn("Failed to evaluate bottom candidates with AI", e);
            response.setRulesOnly(true);
            response.setMessage("已完成规则筛选，AI 评估暂时不可用；界面仅展示 AI 结论，因此不显示规则筛选候选");
        }
    }

    private Map<String, AiEvaluation> evaluateWithAi(List<BottomCandidateItem> items) {
        String prompt = buildAiPrompt(items);
        Map<String, Object> raw = llmService.generateJson(prompt, new LlmService.LlmStreamListener() {
            @Override
            public void onVisibleText(String textDelta) {
                // keep OpenAI-compatible providers on the streaming path for better stability
            }

            @Override
            public void onRetry(int attempt, int maxAttempts, String message) {
                log.info("Retrying bottom-candidate AI evaluation: attempt={}/{}, message={}", attempt, maxAttempts, safeTrim(message));
            }
        });
        return parseAiEvaluations(raw);
    }

    private String buildAiPrompt(List<BottomCandidateItem> items) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一个偏短线的基金抄底研判助手。请只根据我提供的候选数据，判断这些场外公募基金是否值得尝试抄底。\n\n");
        sb.append("判断原则：\n");
        sb.append("1. 优先看连续下跌天数、近10日/20日跌幅是否已经较大。\n");
        sb.append("2. 同时看近期新闻是否存在利好或政策支撑；没有支撑时，不要因为跌得多就给出乐观结论。\n");
        sb.append("3. 明确识别继续下跌、接飞刀、主题退潮、短期波动过大的风险。\n");
        sb.append("4. 结论只允许使用：可抄底、观察、不建议。\n");
        sb.append("5. 输出必须是 JSON，不要输出 markdown 代码块，不要添加 JSON 以外的解释。\n\n");
        sb.append("输出格式：\n");
        sb.append("{\"items\":[{\"code\":\"基金代码\",\"score\":0到100的分数,\"verdict\":\"可抄底/观察/不建议\",\"reason\":\"简短原因\",\"risk_note\":\"主要风险\",\"timing_note\":\"短线节奏建议\",\"news_summary\":\"对新闻支撑的简短总结\"}]}\n\n");
        sb.append("候选数据：\n");
        for (BottomCandidateItem item : items) {
            sb.append("- code=").append(safeTrim(item.getCode()))
                    .append(", name=").append(safeTrim(item.getName()))
                    .append(", consecutive_down_days=").append(item.getConsecutiveDownDays() == null ? 0 : item.getConsecutiveDownDays())
                    .append(", drop5d=").append(nullableNumberText(item.getDrop5d()))
                    .append("%")
                    .append(", drop10d=").append(nullableNumberText(item.getDrop10d()))
                    .append("%")
                    .append(", drop20d=").append(nullableNumberText(item.getDrop20d()))
                    .append("%")
                    .append(", down_score=").append(nullableNumberText(item.getDownScore()))
                    .append(", bullish_news_count=").append(item.getBullishNewsCount() == null ? 0 : item.getBullishNewsCount())
                    .append(", policy_news_count=").append(item.getPolicyNewsCount() == null ? 0 : item.getPolicyNewsCount())
                    .append(", latest_price=").append(nullableNumberText(item.getLatestPrice()))
                    .append(", estimate_time=").append(safeTrim(item.getEstimateTime()))
                    .append("\n");
            if (item.getMatchedNews() != null) {
                int count = 0;
                for (NewsItem news : item.getMatchedNews()) {
                    if (news == null) {
                        continue;
                    }
                    sb.append("  news: title=").append(safeTrim(news.getTitle()))
                            .append(", sentiment=").append(safeTrim(news.getSentiment()))
                            .append(", summary=").append(safeTrim(news.getSummary()))
                            .append("\n");
                    count++;
                    if (count >= MAX_MATCHED_NEWS) {
                        break;
                    }
                }
            }
        }
        return sb.toString();
    }

    private Map<String, AiEvaluation> parseAiEvaluations(Map<String, Object> raw) {
        Map<String, AiEvaluation> results = new LinkedHashMap<String, AiEvaluation>();
        if (raw == null) {
            return results;
        }
        Object itemsObject = raw.get("items");
        if (!(itemsObject instanceof List)) {
            return results;
        }
        List items = (List) itemsObject;
        for (Object itemObject : items) {
            if (!(itemObject instanceof Map)) {
                continue;
            }
            Map itemMap = (Map) itemObject;
            String code = safeTrim(readString(itemMap, "code", "fund_code"));
            if (code.isEmpty()) {
                continue;
            }
            AiEvaluation evaluation = new AiEvaluation();
            evaluation.score = readDouble(itemMap, "score", "ai_score");
            evaluation.verdict = readString(itemMap, "verdict", "ai_verdict");
            evaluation.reason = readString(itemMap, "reason", "ai_reason");
            evaluation.riskNote = readString(itemMap, "risk_note", "riskNote");
            evaluation.timingNote = readString(itemMap, "timing_note", "timingNote");
            evaluation.newsSummary = readString(itemMap, "news_summary", "newsSummary");
            results.put(code, evaluation);
        }
        return results;
    }

    private List<NewsItem> listSupportiveMarketNews() {
        List<NewsItem> results = new ArrayList<NewsItem>();
        for (NewsItem item : newsService.getMarketNews()) {
            if (newsService.isPolicySupportive(item)) {
                results.add(item);
            }
            if (results.size() >= 2) {
                break;
            }
        }
        return results;
    }

    private List<NewsItem> filterSupportiveTopicNews(List<NewsItem> items) {
        List<NewsItem> results = new ArrayList<NewsItem>();
        if (items == null) {
            return results;
        }
        for (NewsItem item : items) {
            if (item == null) {
                continue;
            }
            if (newsService.isBullish(item) || newsService.isPolicySupportive(item)) {
                results.add(item);
            }
        }
        return results;
    }

    private List<NewsItem> mergeSupportiveNews(List<NewsItem> topicNews, List<NewsItem> marketNews) {
        Map<String, NewsItem> unique = new LinkedHashMap<String, NewsItem>();
        appendNews(unique, topicNews);
        appendNews(unique, marketNews);
        List<NewsItem> results = new ArrayList<NewsItem>(unique.values());
        if (results.size() > MAX_MATCHED_NEWS) {
            return new ArrayList<NewsItem>(results.subList(0, MAX_MATCHED_NEWS));
        }
        return results;
    }

    private void appendNews(Map<String, NewsItem> target, List<NewsItem> source) {
        if (source == null) {
            return;
        }
        for (NewsItem item : source) {
            if (item == null) {
                continue;
            }
            String key = safeTrim(item.getTitle());
            if (key.isEmpty()) {
                key = safeTrim(item.getSummary());
            }
            if (key.isEmpty() || target.containsKey(key)) {
                continue;
            }
            target.put(key, item);
            if (target.size() >= MAX_MATCHED_NEWS) {
                return;
            }
        }
    }

    private int countBullish(List<NewsItem> items) {
        int count = 0;
        if (items == null) {
            return count;
        }
        for (NewsItem item : items) {
            if (newsService.isBullish(item)) {
                count++;
            }
        }
        return count;
    }

    private int countPolicySupportive(List<NewsItem> items) {
        int count = 0;
        if (items == null) {
            return count;
        }
        for (NewsItem item : items) {
            if (newsService.isPolicySupportive(item)) {
                count++;
            }
        }
        return count;
    }

    private String buildRuleNewsSummary(int supportiveTopicCount, int bullishNewsCount, int policyNewsCount) {
        StringBuilder sb = new StringBuilder();
        if (supportiveTopicCount > 0) {
            sb.append("标的相关新闻支撑").append(supportiveTopicCount).append("条");
        }
        if (bullishNewsCount > 0) {
            if (sb.length() > 0) {
                sb.append("，");
            }
            sb.append("偏利好").append(bullishNewsCount).append("条");
        }
        if (policyNewsCount > 0) {
            if (sb.length() > 0) {
                sb.append("，");
            }
            sb.append("政策支撑").append(policyNewsCount).append("条");
        }
        return sb.toString();
    }

    private DownMetrics computeDownMetrics(List<DailyValuePoint> series) {
        List<DailyValuePoint> cleaned = new ArrayList<DailyValuePoint>();
        if (series != null) {
            for (DailyValuePoint point : series) {
                if (point == null || point.getDate() == null || point.getValue() == null) {
                    continue;
                }
                cleaned.add(point);
            }
        }
        if (cleaned.size() < 2) {
            return new DownMetrics(0, null, null, null, 0d);
        }
        Collections.sort(cleaned, new Comparator<DailyValuePoint>() {
            @Override
            public int compare(DailyValuePoint a, DailyValuePoint b) {
                return a.getDate().compareTo(b.getDate());
            }
        });

        int lastIndex = cleaned.size() - 1;
        int consecutiveDownDays = 0;
        for (int i = lastIndex; i > 0; i--) {
            Double current = cleaned.get(i).getValue();
            Double previous = cleaned.get(i - 1).getValue();
            if (current != null && previous != null && current.doubleValue() < previous.doubleValue()) {
                consecutiveDownDays++;
            } else {
                break;
            }
        }

        Double drop5d = computeDrop(cleaned, 5);
        Double drop10d = computeDrop(cleaned, 10);
        Double drop20d = computeDrop(cleaned, 20);
        double downScore = consecutiveDownDays * 1.6d
                + positiveDrop(drop5d) * 0.8d
                + positiveDrop(drop10d) * 0.6d
                + positiveDrop(drop20d) * 0.4d;
        return new DownMetrics(consecutiveDownDays, drop5d, drop10d, drop20d, downScore);
    }

    private Double computeDrop(List<DailyValuePoint> series, int lookbackDays) {
        if (series == null || series.size() <= lookbackDays) {
            return null;
        }
        int lastIndex = series.size() - 1;
        Double latest = series.get(lastIndex).getValue();
        Double base = series.get(lastIndex - lookbackDays).getValue();
        if (latest == null || base == null || base.doubleValue() == 0d) {
            return null;
        }
        return ((latest / base) - 1d) * 100d;
    }

    private boolean passesDropGate(DownMetrics metrics) {
        return metrics != null && (metrics.consecutiveDownDays >= 3
                || positiveDrop(metrics.drop10d) >= 4d
                || positiveDrop(metrics.drop20d) >= 6d
                || metrics.downScore >= 6d);
    }

    private boolean isStrongDrop(DownMetrics metrics) {
        return metrics != null && (metrics.consecutiveDownDays >= 4
                || positiveDrop(metrics.drop10d) >= 6d
                || positiveDrop(metrics.drop20d) >= 10d
                || metrics.downScore >= 9d);
    }

    private double positiveDrop(Double dropPct) {
        if (dropPct == null) {
            return 0d;
        }
        return Math.max(0d, -dropPct.doubleValue());
    }

    private void sortByRules(List<BottomCandidateItem> items) {
        Collections.sort(items, new Comparator<BottomCandidateItem>() {
            @Override
            public int compare(BottomCandidateItem a, BottomCandidateItem b) {
                int policyCompare = Integer.compare(safeInt(b.getPolicyNewsCount()), safeInt(a.getPolicyNewsCount()));
                if (policyCompare != 0) {
                    return policyCompare;
                }
                int bullishCompare = Integer.compare(safeInt(b.getBullishNewsCount()), safeInt(a.getBullishNewsCount()));
                if (bullishCompare != 0) {
                    return bullishCompare;
                }
                return Double.compare(safeDouble(b.getDownScore()), safeDouble(a.getDownScore()));
            }
        });
    }

    private void sortByAi(List<BottomCandidateItem> items) {
        Collections.sort(items, new Comparator<BottomCandidateItem>() {
            @Override
            public int compare(BottomCandidateItem a, BottomCandidateItem b) {
                int aiCompare = Double.compare(safeAiScore(b), safeAiScore(a));
                if (aiCompare != 0) {
                    return aiCompare;
                }
                return Double.compare(safeDouble(b.getDownScore()), safeDouble(a.getDownScore()));
            }
        });
    }

    private double safeAiScore(BottomCandidateItem item) {
        if (item == null || item.getAiScore() == null) {
            return -1d;
        }
        return item.getAiScore().doubleValue();
    }

    private void fillRanks(List<BottomCandidateItem> items) {
        for (int i = 0; i < items.size(); i++) {
            items.get(i).setRank(i + 1);
        }
    }

    private boolean isLlmConfigured() {
        String provider = appProperties.getLlmProvider() == null ? "openai" : appProperties.getLlmProvider().toLowerCase(Locale.ROOT);
        if ("anthropic".equals(provider) && !isBlank(appProperties.getAnthropicApiKey())) {
            return true;
        }
        return !isBlank(appProperties.getOpenaiApiKey());
    }

    private String readString(Map itemMap, String... keys) {
        for (String key : keys) {
            Object value = itemMap.get(key);
            if (value instanceof String) {
                return (String) value;
            }
            if (value != null) {
                return String.valueOf(value);
            }
        }
        return "";
    }

    private Double readDouble(Map itemMap, String... keys) {
        for (String key : keys) {
            Object value = itemMap.get(key);
            if (value instanceof Number) {
                return ((Number) value).doubleValue();
            }
            if (value instanceof String) {
                try {
                    return Double.valueOf(((String) value).trim());
                } catch (Exception ignore) {
                    // ignore invalid numeric text
                }
            }
        }
        return null;
    }

    private int safeInt(Integer value) {
        return value == null ? 0 : value.intValue();
    }

    private double safeDouble(Double value) {
        return value == null ? 0d : value.doubleValue();
    }

    private String nullableNumberText(Double value) {
        return value == null ? "null" : String.valueOf(round2Nullable(value));
    }

    private Double round2Nullable(Double value) {
        if (value == null) {
            return null;
        }
        return round2(value.doubleValue());
    }

    private Double round4Nullable(Double value) {
        if (value == null) {
            return null;
        }
        return Math.round(value.doubleValue() * 10000d) / 10000d;
    }

    private double round2(double value) {
        return Math.round(value * 100d) / 100d;
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
