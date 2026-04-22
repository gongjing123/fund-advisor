package com.fundadvisor.advice.service;

import com.fundadvisor.advice.dto.DailyAdviceResult;
import com.fundadvisor.advice.dto.HoldingAdviceItem;
import com.fundadvisor.advice.dto.NewPositionAdviceItem;
import com.fundadvisor.market.dto.DailyLeaderItem;
import com.fundadvisor.market.dto.DailyLeadersResponse;
import com.fundadvisor.market.dto.SnapshotItem;
import com.fundadvisor.news.dto.NewsItem;
import com.fundadvisor.news.dto.NewsResponse;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class AdviceRuleEngine {

    public DailyAdviceResult buildResult(List<SnapshotItem> snapshots, NewsResponse news, List<Map<String, Object>> candidates) {
        Map<String, Integer> sentiment = summarizeNewsSentiment(news);
        DailyAdviceResult result = new DailyAdviceResult();
        result.setHoldingAdvice(buildHoldingAdvice(snapshots, sentiment));
        result.setNewPositionAdvice(buildCandidateAdvice(candidates));
        result.setPriorityActions(buildPriorityActions(snapshots, candidates, sentiment));
        result.setPortfolioDiagnosis(buildPortfolioDiagnosis(snapshots, candidates));
        result.setWatchItems(buildWatchItems(news, snapshots));
        result.setDecisionBasis(buildDecisionBasis(snapshots, candidates, sentiment));
        result.setDataQualityNotes(buildDataQualityNotes(snapshots, news));
        result.setOverallMarketView(buildMarketView(snapshots, sentiment));
        result.setRiskWarning("本结果为规则兜底生成，仅供参考，不构成投资承诺。优先控制回撤、集中度和单一主题暴露。");
        result.setGeneratedAt(LocalDateTime.now());
        result.setProvider("rules");
        result.setProviderDetail("规则引擎根据持仓权重、走势强弱、新闻情绪和数据质量生成结构化建议。");
        return result;
    }

    private List<HoldingAdviceItem> buildHoldingAdvice(List<SnapshotItem> snapshots, Map<String, Integer> sentiment) {
        List<HoldingAdviceItem> items = new ArrayList<HoldingAdviceItem>();
        String topSector = findMostCommonSector(snapshots);
        int topSectorCount = countSectorOccurrences(snapshots, topSector);
        double totalAmount = computeTotalAmount(snapshots);
        SnapshotItem heaviest = findHeaviestSnapshot(snapshots);

        for (SnapshotItem snapshot : snapshots) {
            Double dayChange = snapshot.getDayChangePct();
            Double return1m = snapshot.getReturn1m();
            Double return3m = snapshot.getReturn3m();
            Double positionReturnPct = snapshot.getPositionReturnPct();
            Double latestPrice = snapshot.getLatestPriceOrNav();
            Double dayProfit = snapshot.getDayProfit();
            Double weightPct = weightPct(snapshot, totalAmount);
            String sector = normalizeText(snapshot.getSectorBoard(), inferSectorFromAssetType(snapshot));

            String action = "继续观察";
            String status = "等待更清晰信号";
            List<String> reasons = new ArrayList<String>();
            List<String> riskParts = new ArrayList<String>();

            if (!"-".equals(sector)) {
                reasons.add("所属主题为" + sector);
            }
            if (weightPct != null) {
                reasons.add(String.format(Locale.US, "当前仓位约占组合 %.2f%%", weightPct));
            }
            if (dayChange != null) {
                if (dayChange >= 1.5d) {
                    reasons.add(String.format(Locale.US, "当日表现偏强（%.2f%%）", dayChange));
                } else if (dayChange <= -1.5d) {
                    reasons.add(String.format(Locale.US, "当日回撤偏大（%.2f%%）", dayChange));
                } else {
                    reasons.add(String.format(Locale.US, "当日波动中性（%.2f%%）", dayChange));
                }
            }
            if (return1m != null) {
                reasons.add(String.format(Locale.US, "近1月收益 %.2f%%", return1m));
            }
            if (return3m != null) {
                reasons.add(String.format(Locale.US, "近3月收益 %.2f%%", return3m));
            }
            if (positionReturnPct != null) {
                reasons.add(String.format(Locale.US, "持仓收益 %.2f%%", positionReturnPct));
            }
            if (dayProfit != null) {
                reasons.add(String.format(Locale.US, "今日预估盈亏 %.2f", dayProfit));
            }
            if (latestPrice != null) {
                reasons.add(String.format(Locale.US, "最新价/净值 %.4f", latestPrice));
            }

            if (dayChange != null && return1m != null) {
                if (positionReturnPct != null && positionReturnPct <= -20d && return3m != null && return3m <= -15d) {
                    action = "清仓";
                    status = "趋势明显走坏";
                } else if (dayChange >= 1.2d && return1m >= 2d && (positionReturnPct == null || positionReturnPct >= -3d)) {
                    action = "继续持有";
                    status = "趋势仍在";
                } else if (dayChange <= -2d || return1m <= -5d || (return3m != null && return3m <= -8d)) {
                    action = "控制仓位";
                    status = "回撤风险";
                } else if (positionReturnPct != null && positionReturnPct >= 12d && dayChange != null && dayChange < 0d) {
                    action = "逢高减仓";
                    status = "浮盈保护";
                } else if (dayChange > 0d || return1m > 0d) {
                    action = "继续观察";
                    status = "温和修复";
                } else {
                    action = "暂不操作";
                    status = "区间震荡";
                }
            }

            if (!topSector.isEmpty() && topSector.equals(sector) && topSectorCount >= 2) {
                reasons.add("该主题在当前组合中暴露较高");
                if ("继续持有".equals(action)) {
                    action = "继续观察";
                    status = "主题集中";
                }
                riskParts.add("当前组合对该主题集中度偏高，避免继续同方向加码");
            }

            if (weightPct != null && weightPct >= 28d) {
                reasons.add("属于组合内重仓标的");
                if ("继续持有".equals(action)) {
                    action = "继续观察";
                    status = "重仓跟踪";
                }
                riskParts.add("仓位偏重，若后续走弱应优先考虑减小单一标的影响");
            }

            if (heaviest != null && snapshot.getCode() != null && snapshot.getCode().equalsIgnoreCase(heaviest.getCode())) {
                riskParts.add("该标的是当前组合中权重较高的仓位，需优先盯住回撤与节奏");
            }

            if (sentiment.get("bearish") > sentiment.get("bullish") + 1) {
                if ("继续持有".equals(action)) {
                    action = "继续观察";
                    status = "消息面分歧";
                }
                riskParts.add("近期新闻情绪偏谨慎，短线波动可能放大");
            } else if (sentiment.get("bullish") > sentiment.get("bearish") + 1) {
                reasons.add("近期新闻情绪较前期改善");
            }

            if (positionReturnPct != null && positionReturnPct > 15d) {
                riskParts.add("已有浮盈较大，注意分批止盈节奏");
            } else if (positionReturnPct != null && positionReturnPct < -8d) {
                riskParts.add("若继续走弱应优先控制回撤，避免情绪化补仓");
            } else {
                riskParts.add("单日行情变化不足以确认趋势反转，注意仓位和节奏");
            }

            HoldingAdviceItem item = new HoldingAdviceItem();
            item.setPositionId(snapshot.getPositionId());
            item.setCode(snapshot.getCode());
            item.setName(snapshot.getName());
            item.setAction(action);
            item.setStatus(status);
            item.setRationale(reasons.isEmpty() ? "结合近期走势、持仓表现和组合结构，建议先保持节奏。" : joinChinese(reasons));
            item.setRiskWarning(joinChinese(riskParts));
            item.setWeightPct(weightPct);
            item.setSectorBoard("-".equals(sector) ? null : sector);
            item.setDayChangePct(dayChange);
            item.setPositionReturnPct(positionReturnPct);
            item.setPositionAmount(snapshot.getPositionAmount());
            item.setEvidence(truncateList(reasons, 4));
            items.add(item);
        }
        return items;
    }

    private List<NewPositionAdviceItem> buildCandidateAdvice(List<Map<String, Object>> candidates) {
        List<Map<String, Object>> ranked = new ArrayList<Map<String, Object>>(candidates == null ? Collections.<Map<String, Object>>emptyList() : candidates);
        Collections.sort(ranked, new Comparator<Map<String, Object>>() {
            @Override
            public int compare(Map<String, Object> left, Map<String, Object> right) {
                return Double.compare(toDouble(right.get("score")), toDouble(left.get("score")));
            }
        });

        List<NewPositionAdviceItem> items = new ArrayList<NewPositionAdviceItem>();
        int limit = Math.min(ranked.size(), 3);
        for (int i = 0; i < limit; i++) {
            Map<String, Object> candidate = ranked.get(i);
            NewPositionAdviceItem item = new NewPositionAdviceItem();
            item.setCode((String) candidate.get("code"));
            item.setName((String) candidate.get("name"));
            item.setMarket((String) candidate.get("market"));
            item.setAssetType((String) candidate.get("asset_type"));
            item.setScore(Double.valueOf(toDouble(candidate.get("score"))));
            item.setRationale((String) candidate.get("rationale"));
            item.setSuggestedPosition((String) candidate.get("suggested_position"));
            item.setRiskWarning((String) candidate.get("risk_warning"));
            item.setFitTags(toStringList(candidate.get("fit_tags")));
            item.setEvidence(toStringList(candidate.get("evidence")));
            items.add(item);
        }
        return items;
    }

    private List<String> buildPriorityActions(List<SnapshotItem> snapshots, List<Map<String, Object>> candidates, Map<String, Integer> sentiment) {
        List<String> actions = new ArrayList<String>();
        SnapshotItem heaviest = findHeaviestSnapshot(snapshots);
        SnapshotItem weakest = findWeakestSnapshot(snapshots);
        String topSector = findMostCommonSector(snapshots);
        int topSectorCount = countSectorOccurrences(snapshots, topSector);

        if (heaviest != null && heaviest.getPositionAmount() != null) {
            actions.add("优先复核重仓“" + heaviest.getName() + "（" + heaviest.getCode() + "）”的仓位是否过高，避免单一标的放大波动。");
        }
        if (!topSector.isEmpty() && topSectorCount >= 3) {
            actions.add("当前“" + topSector + "”方向集中度偏高，短线新增仓位先避免继续加码同类资产。");
        }
        if (weakest != null && weakest.getDayChangePct() != null && weakest.getDayChangePct() <= -2d) {
            actions.add("优先观察回撤较大的“" + weakest.getName() + "（" + weakest.getCode() + "）”，必要时先控制仓位，再考虑是否补仓。");
        }
        if (sentiment.get("bearish") > sentiment.get("bullish")) {
            actions.add("今日消息面偏谨慎，若要操作更适合分批处理，不宜一次性追涨或重仓补跌。");
        }
        Map<String, Object> bestCandidate = findBestCandidate(candidates);
        if (bestCandidate != null) {
            actions.add("若要新增仓位，优先关注“" + bestCandidate.get("name") + "（" + bestCandidate.get("code") + "）”，它更适合补足当前组合缺口。");
        }
        if (actions.isEmpty()) {
            actions.add("当前更适合以持仓优化和仓位平衡为主，先观察再决定是否新增仓位。");
        }
        return truncateList(actions, 4);
    }

    private List<String> buildPortfolioDiagnosis(List<SnapshotItem> snapshots, List<Map<String, Object>> candidates) {
        List<String> diagnosis = new ArrayList<String>();
        String topSector = findMostCommonSector(snapshots);
        int topSectorCount = countSectorOccurrences(snapshots, topSector);
        int growthCount = 0;
        int defensiveCount = 0;
        double totalAmount = computeTotalAmount(snapshots);
        SnapshotItem heaviest = findHeaviestSnapshot(snapshots);

        for (SnapshotItem snapshot : snapshots) {
            String sector = normalizeText(snapshot.getSectorBoard(), inferSectorFromAssetType(snapshot));
            if (isGrowthSector(sector)) {
                growthCount++;
            }
            if (isDefensiveTheme(sector)) {
                defensiveCount++;
            }
        }
        if (!topSector.isEmpty() && topSectorCount >= 2) {
            diagnosis.add("当前组合在“" + topSector + "”方向暴露较高，需要留意单一主题回撤。 ");
        }
        if (heaviest != null) {
            Double weightPct = weightPct(heaviest, totalAmount);
            if (weightPct != null && weightPct >= 25d) {
                diagnosis.add("“" + heaviest.getName() + "（" + heaviest.getCode() + "）”已接近组合重仓，后续操作应优先考虑控制其权重。 ");
            }
        }
        if (!snapshots.isEmpty() && growthCount * 2 >= snapshots.size()) {
            diagnosis.add("当前组合偏成长风格，波动可能偏大，适合用红利/黄金/债券/宽基做平衡。 ");
        }
        if (defensiveCount == 0) {
            diagnosis.add("当前组合防守型资产偏少，缺少对冲和缓冲垫。 ");
        }
        if (findBestCandidate(candidates) != null) {
            diagnosis.add("候选池里已识别出更适合补短板的方向，新增仓位应优先服务于分散风险。 ");
        }
        if (diagnosis.isEmpty()) {
            diagnosis.add("当前组合结构相对均衡，但仍需结合新闻与短线波动控制节奏。 ");
        }
        return truncateList(diagnosis, 4);
    }

    private List<String> buildWatchItems(NewsResponse news, List<SnapshotItem> snapshots) {
        List<String> items = new ArrayList<String>();
        addWatchNews(items, news == null ? null : news.getMarketNews(), 2, "市场新闻");
        addWatchNews(items, news == null ? null : news.getPositionNews(), 3, "持仓新闻");
        for (SnapshotItem snapshot : snapshots) {
            if (items.size() >= 5) {
                break;
            }
            if (snapshot.getDayChangePct() != null && snapshot.getDayChangePct() <= -2d) {
                items.add(snapshot.getName() + "（" + snapshot.getCode() + "）当日回撤偏大，需观察是否持续走弱。 ");
            }
        }
        return truncateList(items, 5);
    }

    private void addWatchNews(List<String> items, List<NewsItem> newsItems, int limit, String prefix) {
        if (newsItems == null) {
            return;
        }
        int added = 0;
        for (NewsItem item : newsItems) {
            if (added >= limit || items.size() >= 5) {
                break;
            }
            if (item == null || item.getTitle() == null || item.getTitle().trim().isEmpty()) {
                continue;
            }
            String sentiment = normalizeText(item.getSentiment(), "neutral");
            if ("neutral".equals(sentiment) && (item.getSummary() == null || item.getSummary().trim().isEmpty())) {
                continue;
            }
            items.add(prefix + "：" + item.getTitle() + "（" + mapSentimentLabel(sentiment) + "）");
            added++;
        }
    }

    private List<String> buildDecisionBasis(List<SnapshotItem> snapshots,
                                            List<Map<String, Object>> candidates,
                                            Map<String, Integer> sentiment) {
        List<String> basis = new ArrayList<String>();
        SnapshotItem heaviest = findHeaviestSnapshot(snapshots);
        SnapshotItem weakest = findWeakestSnapshot(snapshots);
        String topSector = findMostCommonSector(snapshots);
        int topSectorCount = countSectorOccurrences(snapshots, topSector);
        double totalAmount = computeTotalAmount(snapshots);

        if (heaviest != null) {
            Double weight = weightPct(heaviest, totalAmount);
            basis.add("当前重仓标的是“" + heaviest.getName() + "（" + heaviest.getCode() + "）”，仓位约 "
                    + (weight == null ? "-" : String.format(Locale.US, "%.2f%%", weight)) + "。 ");
        }
        if (!topSector.isEmpty() && !"-".equals(topSector) && topSectorCount >= 2) {
            basis.add("组合在“" + topSector + "”方向存在集中暴露，因此建议优先分散而不是继续同方向加码。 ");
        }
        if (weakest != null && weakest.getDayChangePct() != null) {
            basis.add("短线最弱的持仓是“" + weakest.getName() + "（" + weakest.getCode() + "）”，当日涨跌幅约 "
                    + String.format(Locale.US, "%.2f%%", weakest.getDayChangePct()) + "。 ");
        }
        if (sentiment.get("bearish") > sentiment.get("bullish")) {
            basis.add("新闻情绪整体偏谨慎，因此建议更偏向控仓、观察和分批处理。 ");
        } else if (sentiment.get("bullish") > sentiment.get("bearish")) {
            basis.add("新闻情绪较前期改善，但仍以组合结构优先，不建议忽视集中度与回撤。 ");
        }
        Map<String, Object> bestCandidate = findBestCandidate(candidates);
        if (bestCandidate != null) {
            basis.add("候选池中优先级最高的是“" + bestCandidate.get("name") + "（" + bestCandidate.get("code") + "）”，适合作为补位方向。 ");
        }
        if (basis.isEmpty()) {
            basis.add("当前主要依据持仓收益、仓位权重、主题分布和新闻情绪综合生成建议。 ");
        }
        return truncateList(basis, 4);
    }

    private List<String> buildDataQualityNotes(List<SnapshotItem> snapshots, NewsResponse news) {
        List<String> notes = new ArrayList<String>();
        int fallbackCount = 0;
        int officialNavOnlyCount = 0;
        int delayedQuoteCount = 0;
        int missingDayChangeCount = 0;
        LocalDateTime latestUpdatedAt = null;
        for (SnapshotItem snapshot : snapshots) {
            if (snapshot == null) {
                continue;
            }
            String dataSource = normalizeText(snapshot.getDataSource(), "");
            String valueType = normalizeText(snapshot.getValueType(), "");
            if ("fallback".equalsIgnoreCase(dataSource) || "fallback_cost".equalsIgnoreCase(valueType)) {
                fallbackCount++;
            }
            if ("official_nav".equalsIgnoreCase(valueType)) {
                officialNavOnlyCount++;
            }
            if (Boolean.TRUE.equals(snapshot.getPossiblyDelayed())) {
                delayedQuoteCount++;
            }
            if (snapshot.getDayChangePct() == null) {
                missingDayChangeCount++;
            }
            if (snapshot.getUpdatedAt() != null && (latestUpdatedAt == null || snapshot.getUpdatedAt().isAfter(latestUpdatedAt))) {
                latestUpdatedAt = snapshot.getUpdatedAt();
            }
        }
        if (latestUpdatedAt != null) {
            notes.add("最新行情快照时间为 " + latestUpdatedAt + "。 ");
        }
        if (officialNavOnlyCount > 0) {
            notes.add("当前有 " + officialNavOnlyCount + " 个中国基金仅拿到上一净值，未获取到盘中估值，因此不展示今日涨跌参考。 ");
        }
        if (delayedQuoteCount > 0) {
            notes.add("当前有 " + delayedQuoteCount + " 个美股 ETF 使用最新报价口径，页面展示时可能存在延迟。 ");
        }
        if (fallbackCount > 0) {
            notes.add("当前有 " + fallbackCount + " 个持仓使用系统兜底值，相关建议会更偏保守。 ");
        }
        if (missingDayChangeCount > 0) {
            notes.add("当前有 " + missingDayChangeCount + " 个持仓缺少当日涨跌幅，因此当日收益判断会更保守。 ");
        }
        int marketNewsCount = news == null || news.getMarketNews() == null ? 0 : news.getMarketNews().size();
        int positionNewsCount = news == null || news.getPositionNews() == null ? 0 : news.getPositionNews().size();
        notes.add("本次共纳入市场新闻 " + marketNewsCount + " 条、持仓相关新闻 " + positionNewsCount + " 条。 ");
        return truncateList(notes, 4);
    }

    private Map<String, Object> findBestCandidate(List<Map<String, Object>> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        Map<String, Object> best = null;
        double score = Double.NEGATIVE_INFINITY;
        for (Map<String, Object> item : candidates) {
            double current = toDouble(item.get("score"));
            if (current > score) {
                score = current;
                best = item;
            }
        }
        return best;
    }

    private SnapshotItem findHeaviestSnapshot(List<SnapshotItem> snapshots) {
        SnapshotItem best = null;
        double amount = Double.NEGATIVE_INFINITY;
        for (SnapshotItem snapshot : snapshots) {
            double current = snapshot == null || snapshot.getPositionAmount() == null ? Double.NEGATIVE_INFINITY : snapshot.getPositionAmount().doubleValue();
            if (current > amount) {
                amount = current;
                best = snapshot;
            }
        }
        return best;
    }

    private SnapshotItem findWeakestSnapshot(List<SnapshotItem> snapshots) {
        SnapshotItem worst = null;
        double score = Double.POSITIVE_INFINITY;
        for (SnapshotItem snapshot : snapshots) {
            double current = scoreSnapshotStrength(snapshot);
            if (current < score) {
                score = current;
                worst = snapshot;
            }
        }
        return worst;
    }

    private List<String> truncateList(List<String> items, int limit) {
        if (items == null || items.size() <= limit) {
            return items;
        }
        return new ArrayList<String>(items.subList(0, limit));
    }

    private List<String> toStringList(Object value) {
        List<String> items = new ArrayList<String>();
        if (!(value instanceof List<?>)) {
            return items;
        }
        for (Object item : (List<?>) value) {
            String text = normalizeText(item == null ? null : item.toString(), "");
            if (!text.isEmpty()) {
                items.add(text);
            }
        }
        return items;
    }

    private String mapSentimentLabel(String sentiment) {
        if ("bullish".equalsIgnoreCase(sentiment)) {
            return "偏多";
        }
        if ("bearish".equalsIgnoreCase(sentiment)) {
            return "偏空";
        }
        return "中性";
    }

    private Map<String, Integer> summarizeNewsSentiment(NewsResponse news) {
        Map<String, Integer> summary = new LinkedHashMap<String, Integer>();
        summary.put("bullish", 0);
        summary.put("neutral", 0);
        summary.put("bearish", 0);
        addSentiment(summary, news == null ? null : news.getMarketNews());
        addSentiment(summary, news == null ? null : news.getPositionNews());
        return summary;
    }

    private void addSentiment(Map<String, Integer> summary, List<NewsItem> items) {
        if (items == null) {
            return;
        }
        for (NewsItem item : items) {
            String sentiment = item.getSentiment() == null ? "neutral" : item.getSentiment().toLowerCase(Locale.US);
            if (!summary.containsKey(sentiment)) {
                sentiment = "neutral";
            }
            summary.put(sentiment, summary.get(sentiment) + 1);
        }
    }

    private String buildMarketView(List<SnapshotItem> snapshots, Map<String, Integer> sentiment) {
        int positive = 0;
        int negative = 0;
        int flat = 0;
        double totalDayProfit = 0d;
        boolean hasDayProfit = false;
        String topSector = findMostCommonSector(snapshots);

        for (SnapshotItem item : snapshots) {
            if (item.getDayChangePct() != null) {
                if (item.getDayChangePct() > 0d) {
                    positive++;
                } else if (item.getDayChangePct() < 0d) {
                    negative++;
                } else {
                    flat++;
                }
            }
            if (item.getDayProfit() != null) {
                totalDayProfit += item.getDayProfit();
                hasDayProfit = true;
            }
        }

        String trend;
        if (positive > negative) {
            trend = "当前持仓整体偏强，短线以持有和分批观察为主。";
        } else if (negative > positive) {
            trend = "当前持仓短线承压，优先处理回撤和仓位集中问题。";
        } else {
            trend = "当前持仓表现分化，操作上更适合均衡和分批决策。";
        }

        String concentration = topSector.isEmpty() || "-".equals(topSector)
                ? ""
                : "当前组合主要集中在“" + topSector + "”方向，新增仓位宜优先考虑分散。";

        String pnlNote = "";
        if (hasDayProfit) {
            pnlNote = String.format(Locale.US, "按当前估算，组合今日盈亏约为 %.2f。", totalDayProfit);
        }

        String note;
        if (sentiment.get("bearish") > sentiment.get("bullish")) {
            note = "消息面偏谨慎，新增仓位宜小步试探，不宜追涨。";
        } else if (sentiment.get("bullish") > sentiment.get("bearish")) {
            note = "消息面有所改善，但仍应优先考虑估值和仓位结构。";
        } else {
            note = "消息面整体中性，应更多依赖持仓结构和趋势强弱做决策。";
        }
        return trend + concentration + pnlNote + note;
    }

    public List<Map<String, Object>> buildCandidates(List<SnapshotItem> snapshots) {
        return buildCandidates(snapshots, null);
    }

    public List<Map<String, Object>> buildCandidates(List<SnapshotItem> snapshots, DailyLeadersResponse dailyLeaders) {
        List<String> heldCodes = new ArrayList<String>();
        for (SnapshotItem snapshot : snapshots) {
            heldCodes.add(snapshot.getCode() == null ? "" : snapshot.getCode().toUpperCase(Locale.US));
        }

        List<Map<String, Object>> candidates = new ArrayList<Map<String, Object>>();
        addCandidate(candidates, heldCodes, "SPY", "SPDR S&P 500 ETF", "US", "us_etf", "美股宽基", "core");
        addCandidate(candidates, heldCodes, "QQQ", "Invesco QQQ Trust", "US", "us_etf", "科技成长", "growth");
        addCandidate(candidates, heldCodes, "GLD", "SPDR Gold Shares", "US", "us_etf", "黄金", "defense");
        addCandidate(candidates, heldCodes, "SCHD", "Schwab US Dividend Equity ETF", "US", "us_etf", "红利", "defense");
        addCandidate(candidates, heldCodes, "008926", "泰康沪深300ETF联接A", "CN", "cn_fund", "沪深300", "core");
        addCandidate(candidates, heldCodes, "110026", "易方达创业板ETF联接A", "CN", "cn_fund", "创业板", "growth");
        addCandidate(candidates, heldCodes, "021399", "广发中证红利ETF发起式联接A", "CN", "cn_fund", "红利", "defense");
        addCandidate(candidates, heldCodes, "000402", "工银纯债债券A", "CN", "cn_fund", "债券", "defense");
        addCandidate(candidates, heldCodes, "000218", "国泰黄金ETF联接A", "CN", "cn_fund", "黄金", "defense");
        addDynamicCnFundCandidates(candidates, heldCodes, dailyLeaders);
        return scoreCandidates(candidates, snapshots);
    }

    private void addDynamicCnFundCandidates(List<Map<String, Object>> candidates,
                                             List<String> heldCodes,
                                             DailyLeadersResponse dailyLeaders) {
        if (dailyLeaders == null || dailyLeaders.getGainers() == null) {
            return;
        }
        int added = 0;
        for (DailyLeaderItem leader : dailyLeaders.getGainers()) {
            if (leader == null || added >= 4) {
                break;
            }
            String market = normalizeText(leader.getMarket(), "CN");
            String assetTag = normalizeText(leader.getAssetTag(), "");
            String code = normalizeText(leader.getCode(), "");
            String name = normalizeText(leader.getName(), code);
            if (!"CN".equalsIgnoreCase(market) || code.isEmpty() || name.isEmpty()) {
                continue;
            }
            if (assetTag.toUpperCase(Locale.US).contains("ETF")) {
                continue;
            }
            if (heldCodes.contains(code.toUpperCase(Locale.US)) || containsCandidateCode(candidates, code)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("code", code);
            item.put("name", name);
            item.put("market", "CN");
            item.put("asset_type", "cn_fund");
            item.put("theme", inferThemeFromLeader(name, assetTag));
            item.put("style", "growth");
            item.put("leader_change_pct", leader.getChangePct());
            item.put("leader_trade_date", leader.getTradeDate());
            candidates.add(item);
            added++;
        }
    }

    private boolean containsCandidateCode(List<Map<String, Object>> candidates, String code) {
        if (candidates == null || code == null || code.trim().isEmpty()) {
            return false;
        }
        String upper = code.toUpperCase(Locale.US);
        for (Map<String, Object> candidate : candidates) {
            String existing = candidate == null ? "" : normalizeText((String) candidate.get("code"), "");
            if (upper.equals(existing.toUpperCase(Locale.US))) {
                return true;
            }
        }
        return false;
     }

    private void addCandidate(List<Map<String, Object>> candidates,
                              List<String> heldCodes,
                              String code,
                              String name,
                              String market,
                              String assetType,
                              String theme,
                              String style) {
        if (heldCodes.contains(code.toUpperCase(Locale.US))) {
            return;
        }
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        item.put("code", code);
        item.put("name", name);
        item.put("market", market);
        item.put("asset_type", assetType);
        item.put("theme", theme);
        item.put("style", style);
        candidates.add(item);
    }

    private List<Map<String, Object>> scoreCandidates(List<Map<String, Object>> candidates, List<SnapshotItem> snapshots) {
        String topSector = findMostCommonSector(snapshots);
        int growthCount = 0;
        int usCount = 0;
        int cnCount = 0;
        boolean hasGold = false;
        boolean hasDividend = false;
        boolean hasBond = false;
        boolean hasBroad = false;
        boolean hasDefensive = false;

        for (SnapshotItem snapshot : snapshots) {
            String sector = normalizeText(snapshot.getSectorBoard(), inferSectorFromAssetType(snapshot));
            if (isGrowthSector(sector)) {
                growthCount++;
            }
            if ("US".equalsIgnoreCase(snapshot.getMarket())) {
                usCount++;
            } else if ("CN".equalsIgnoreCase(snapshot.getMarket())) {
                cnCount++;
            }
            if (isGoldTheme(sector)) {
                hasGold = true;
            }
            if (isDividendTheme(sector)) {
                hasDividend = true;
            }
            if (isBondTheme(sector)) {
                hasBond = true;
            }
            if (isBroadTheme(sector)) {
                hasBroad = true;
            }
            if (isDefensiveTheme(sector)) {
                hasDefensive = true;
            }
        }

        boolean growthHeavy = !snapshots.isEmpty() && growthCount * 2 >= snapshots.size();
        boolean noUsExposure = usCount == 0;
        boolean noCnExposure = cnCount == 0;

        List<Map<String, Object>> ranked = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> candidate : candidates) {
            double score = 70.0d;
            List<String> rationaleParts = new ArrayList<String>();
            List<String> fitTags = new ArrayList<String>();
            List<String> evidence = new ArrayList<String>();
            String theme = normalizeText((String) candidate.get("theme"), "均衡配置");
            String style = normalizeText((String) candidate.get("style"), "balanced");
            String market = normalizeText((String) candidate.get("market"), "CN");
            Double leaderChangePct = candidate.get("leader_change_pct") instanceof Number ? ((Number) candidate.get("leader_change_pct")).doubleValue() : null;
            String leaderTradeDate = normalizeText((String) candidate.get("leader_trade_date"), "");
            String suggestedPosition = "建议小仓位试探（5%-8%），确认趋势后再决定是否加仓";
            String riskWarning = "需继续观察市场节奏、估值位置和与现有持仓的相关性。";

            rationaleParts.add("适合作为当前组合的补充观察标的");
            evidence.add("当前候选主题为" + theme);
            if (leaderChangePct != null) {
                score += Math.min(leaderChangePct, 8d) * 1.2d;
                rationaleParts.add(String.format(Locale.US, "近期表现偏强，最新涨跌约 %.2f%%", leaderChangePct));
                evidence.add(String.format(Locale.US, "候选在榜单中的最新涨跌约 %.2f%%", leaderChangePct));
                if (!leaderTradeDate.isEmpty()) {
                    evidence.add("强势表现日期为" + leaderTradeDate);
                }
                suggestedPosition = "建议轻仓试错（3%-6%），若强势延续再考虑分批加仓";
                riskWarning = "短线强势标的波动会更大，若次日不能延续强势应严格控制仓位和止损节奏。";
            }

            if ("core".equals(style)) {
                score += 4d;
                rationaleParts.add("更适合做基础仓位，帮助降低单一主题波动");
                suggestedPosition = "建议分批配置（5%-10%），优先作为基础仓位补充";
                fitTags.add("宽基底仓");
            } else if ("defense".equals(style)) {
                score += 5d;
                rationaleParts.add("具备一定防守和分散属性");
                suggestedPosition = "建议分批配置（5%-10%），用于平衡组合波动";
                riskWarning = "防守资产也会受利率、美元和风险偏好变化影响，不宜一次性重仓。";
                fitTags.add("防守补位");
            } else if ("growth".equals(style)) {
                score += 2d;
                rationaleParts.add("进攻性更强，更适合轻仓参与");
                suggestedPosition = "建议轻仓观察（3%-5%），避免与现有热点主题重复加码";
                riskWarning = "成长主题波动较大，若与现有重仓方向重合，则更应控制仓位。";
                fitTags.add("成长观察");
            }

            if (growthHeavy && ("defense".equals(style) || isBroadTheme(theme))) {
                score += 8d;
                rationaleParts.add("可对冲当前组合偏成长的风格暴露");
                fitTags.add("平衡成长波动");
                evidence.add("当前组合偏成长，适合补充防守或宽基资产");
            }
            if (growthHeavy && "growth".equals(style)) {
                if (leaderChangePct != null && leaderChangePct >= 2d) {
                    score -= 1d;
                    rationaleParts.add("虽然与现有成长方向存在重合，但短线强度仍然突出，可作为快进快出的观察仓位");
                    evidence.add("候选自身短线涨幅较强，因此保留一定优先级");
                } else {
                    score -= 6d;
                    rationaleParts.add("与现有成长主题重合偏高，不宜重仓追入");
                    evidence.add("当前组合已偏成长，继续加同类主题的性价比不高");
                }
            }
            if (!hasDefensive && "defense".equals(style)) {
                score += 6d;
                rationaleParts.add("当前组合防守型资产偏少");
                fitTags.add("补防守仓位");
                evidence.add("当前组合缺少明显防守资产");
            }
            if (!hasGold && isGoldTheme(theme)) {
                score += 8d;
                rationaleParts.add("可补充贵金属对冲属性");
                fitTags.add("黄金对冲");
                evidence.add("当前组合缺少黄金/贵金属敞口");
            }
            if (!hasDividend && isDividendTheme(theme)) {
                score += 6d;
                rationaleParts.add("可补充红利稳健因子");
                fitTags.add("红利补位");
                evidence.add("当前组合缺少红利类稳健资产");
            }
            if (!hasBond && isBondTheme(theme)) {
                score += 6d;
                rationaleParts.add("可补充低波动债券仓位");
                fitTags.add("债券缓冲");
                evidence.add("当前组合缺少债券类缓冲仓位");
            }
            if (!hasBroad && isBroadTheme(theme)) {
                score += 5d;
                rationaleParts.add("可增加宽基底仓，降低组合偏科");
                fitTags.add("分散主题暴露");
                evidence.add("当前组合宽基底仓不足");
            }
            if (noUsExposure && "US".equalsIgnoreCase(market)) {
                score += 4d;
                rationaleParts.add("可增加海外市场分散");
                fitTags.add("补海外配置");
                evidence.add("当前组合缺少美股市场暴露");
            }
            if (noCnExposure && "CN".equalsIgnoreCase(market)) {
                score += 4d;
                rationaleParts.add("可补充本地市场配置");
                fitTags.add("补本地配置");
                evidence.add("当前组合缺少中国市场暴露");
            }
            if (isSameTheme(theme, topSector)) {
                score -= 10d;
                rationaleParts.add("与当前重仓主题相似度较高，仓位应更谨慎");
                evidence.add("当前组合在“" + topSector + "”方向已较集中");
            }

            Map<String, Object> scored = new LinkedHashMap<String, Object>(candidate);
            scored.put("score", Math.max(55.0d, Math.min(Math.round(score * 10.0d) / 10.0d, 95.0d)));
            scored.put("rationale", joinChinese(rationaleParts));
            scored.put("suggested_position", suggestedPosition);
            scored.put("risk_warning", riskWarning);
            scored.put("fit_tags", truncateList(fitTags, 4));
            scored.put("evidence", truncateList(evidence, 4));
            ranked.add(scored);
        }
        return ranked;
    }

    private String findMostCommonSector(List<SnapshotItem> snapshots) {
        Map<String, Integer> counter = new LinkedHashMap<String, Integer>();
        for (SnapshotItem snapshot : snapshots) {
            String sector = normalizeText(snapshot.getSectorBoard(), inferSectorFromAssetType(snapshot));
            counter.put(sector, counter.containsKey(sector) ? counter.get(sector) + 1 : 1);
        }
        String topSector = "";
        int max = 0;
        for (Map.Entry<String, Integer> entry : counter.entrySet()) {
            if (entry.getValue() > max) {
                max = entry.getValue();
                topSector = entry.getKey();
            }
        }
        return topSector;
    }

    private int countSectorOccurrences(List<SnapshotItem> snapshots, String sector) {
        if (sector == null || sector.trim().isEmpty()) {
            return 0;
        }
        int count = 0;
        for (SnapshotItem snapshot : snapshots) {
            String current = normalizeText(snapshot.getSectorBoard(), inferSectorFromAssetType(snapshot));
            if (sector.equals(current)) {
                count++;
            }
        }
        return count;
    }

    private double computeTotalAmount(List<SnapshotItem> snapshots) {
        double total = 0d;
        for (SnapshotItem snapshot : snapshots) {
            if (snapshot.getPositionAmount() != null) {
                total += snapshot.getPositionAmount();
            }
        }
        return total;
    }

    private Double weightPct(SnapshotItem snapshot, double totalAmount) {
        if (snapshot == null || snapshot.getPositionAmount() == null || totalAmount <= 0d) {
            return null;
        }
        return Math.round(snapshot.getPositionAmount() * 10000.0d / totalAmount) / 100.0d;
    }

    private boolean isSameTheme(String candidateTheme, String sector) {
        String left = normalizeText(candidateTheme, "");
        String right = normalizeText(sector, "");
        if (left.isEmpty() || right.isEmpty()) {
            return false;
        }
        return left.equals(right)
                || right.contains(left)
                || left.contains(right)
                || (isGoldTheme(left) && isGoldTheme(right))
                || (isDividendTheme(left) && isDividendTheme(right))
                || (isBroadTheme(left) && isBroadTheme(right));
    }

    private String inferThemeFromLeader(String name, String assetTag) {
        String value = normalizeText(name, "") + " " + normalizeText(assetTag, "");
        if (value.contains("黄金") || value.contains("贵金属")) {
            return "黄金";
        }
        if (value.contains("红利") || value.contains("股息")) {
            return "红利";
        }
        if (value.contains("债")) {
            return "债券";
        }
        if (value.contains("人工智能") || value.contains("AI")) {
            return "人工智能";
        }
        if (value.contains("半导体") || value.contains("芯片")) {
            return "半导体";
        }
        if (value.contains("机器人")) {
            return "机器人";
        }
        if (value.contains("医药") || value.contains("医疗")) {
            return "医药";
        }
        if (value.contains("港股") && value.contains("科技")) {
            return "港股科技";
        }
        if (value.contains("科技")) {
            return "科技成长";
        }
        if (value.contains("创业板")) {
            return "创业板";
        }
        if (value.contains("科创")) {
            return "科创";
        }
        if (value.contains("新能源")) {
            return "新能源";
        }
        if (value.contains("军工")) {
            return "军工";
        }
        if (value.contains("沪深300")) {
            return "沪深300";
        }
        if (value.contains("中证500")) {
            return "中证500";
        }
        return "短线强势";
    }

    private String inferSectorFromAssetType(SnapshotItem snapshot) {
        if (snapshot == null) {
            return "-";
        }
        if ("us_etf".equals(snapshot.getAssetType())) {
            return "美股ETF";
        }
        if ("cn_etf".equals(snapshot.getAssetType())) {
            return "ETF";
        }
        if ("cn_fund".equals(snapshot.getAssetType())) {
            return "公募基金";
        }
        return "-";
    }

    private boolean isGrowthSector(String sector) {
        String value = normalizeText(sector, "");
        return value.contains("成长")
                || value.contains("科技")
                || value.contains("人工智能")
                || value.contains("半导体")
                || value.contains("创业板")
                || value.contains("科创")
                || value.contains("港股科技")
                || value.contains("新能源")
                || value.contains("军工");
    }

    private boolean isDefensiveTheme(String sector) {
        return isGoldTheme(sector) || isDividendTheme(sector) || isBondTheme(sector);
    }

    private boolean isGoldTheme(String sector) {
        String value = normalizeText(sector, "");
        return value.contains("黄金") || value.contains("贵金属");
    }

    private boolean isDividendTheme(String sector) {
        String value = normalizeText(sector, "");
        return value.contains("红利") || value.contains("高股息");
    }

    private boolean isBondTheme(String sector) {
        String value = normalizeText(sector, "");
        return value.contains("债");
    }

    private boolean isBroadTheme(String sector) {
        String value = normalizeText(sector, "");
        return value.contains("宽基")
                || value.contains("沪深300")
                || value.contains("中证500")
                || value.contains("上证50")
                || value.contains("标普500")
                || value.contains("美股宽基");
    }

    private double scoreSnapshotStrength(SnapshotItem snapshot) {
        double score = 0d;
        if (snapshot == null) {
            return score;
        }
        if (snapshot.getDayChangePct() != null) {
            score += snapshot.getDayChangePct() * 0.8d;
        }
        if (snapshot.getReturn1m() != null) {
            score += snapshot.getReturn1m() * 0.6d;
        }
        if (snapshot.getReturn3m() != null) {
            score += snapshot.getReturn3m() * 0.4d;
        }
        if (snapshot.getPositionReturnPct() != null) {
            score += snapshot.getPositionReturnPct() * 0.3d;
        }
        return score;
    }

    private double toDouble(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value == null) {
            return 0d;
        }
        try {
            return Double.parseDouble(value.toString());
        } catch (Exception ignored) {
            return 0d;
        }
    }

    private String normalizeText(String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    private String joinChinese(List<String> items) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                builder.append("；");
            }
            builder.append(items.get(i));
        }
        return builder.toString();
    }
}
