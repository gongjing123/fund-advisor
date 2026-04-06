package com.fundadvisor.review.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fundadvisor.market.dto.SnapshotItem;
import com.fundadvisor.market.service.MarketSnapshotService;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.entity.PositionTradeEntity;
import com.fundadvisor.position.mapper.PositionTradeMapper;
import com.fundadvisor.review.dto.YesterdayTradeReviewItem;
import com.fundadvisor.review.dto.YesterdayTradeReviewResponse;
import com.fundadvisor.review.dto.YesterdayTradeReviewSummary;
import com.fundadvisor.sim.entity.SimAccountEntity;
import com.fundadvisor.sim.entity.SimTradeEntity;
import com.fundadvisor.sim.mapper.SimAccountMapper;
import com.fundadvisor.sim.mapper.SimTradeMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class TradeReviewService {
    private final PositionTradeMapper positionTradeMapper;
    private final SimTradeMapper simTradeMapper;
    private final SimAccountMapper simAccountMapper;
    private final MarketSnapshotService marketSnapshotService;

    public TradeReviewService(PositionTradeMapper positionTradeMapper,
                              SimTradeMapper simTradeMapper,
                              SimAccountMapper simAccountMapper,
                              MarketSnapshotService marketSnapshotService) {
        this.positionTradeMapper = positionTradeMapper;
        this.simTradeMapper = simTradeMapper;
        this.simAccountMapper = simAccountMapper;
        this.marketSnapshotService = marketSnapshotService;
    }

    public YesterdayTradeReviewResponse reviewYesterday(UserEntity user) {
        LocalDate reviewDate = LocalDate.now().minusDays(1);
        YesterdayTradeReviewResponse response = new YesterdayTradeReviewResponse();
        response.setReviewDate(reviewDate);

        List<PositionTradeEntity> humanTrades = positionTradeMapper.selectList(new LambdaQueryWrapper<PositionTradeEntity>()
                .eq(PositionTradeEntity::getUserId, user.getId())
                .eq(PositionTradeEntity::getTradeDate, reviewDate)
                .orderByAsc(PositionTradeEntity::getCreatedAt));

        SimAccountEntity account = simAccountMapper.selectOne(new LambdaQueryWrapper<SimAccountEntity>()
                .eq(SimAccountEntity::getUserId, user.getId())
                .last("limit 1"));
        List<SimTradeEntity> aiTrades = account == null
                ? new ArrayList<SimTradeEntity>()
                : simTradeMapper.selectList(new LambdaQueryWrapper<SimTradeEntity>()
                .eq(SimTradeEntity::getAccountId, account.getId())
                .eq(SimTradeEntity::getTradeDate, reviewDate)
                .orderByAsc(SimTradeEntity::getCreatedAt));

        Map<String, ReviewTradeCandidate> humanByCode = aggregateHumanTrades(humanTrades);
        Map<String, ReviewTradeCandidate> aiByCode = aggregateAiTrades(aiTrades);

        int humanBetter = 0;
        int aiBetter = 0;
        int flat = 0;
        double humanScoreSum = 0d;
        double aiScoreSum = 0d;
        int humanScoreCount = 0;
        int aiScoreCount = 0;

        for (Map.Entry<String, ReviewTradeCandidate> entry : humanByCode.entrySet()) {
            String code = entry.getKey();
            ReviewTradeCandidate humanTrade = entry.getValue();
            ReviewTradeCandidate aiTrade = aiByCode.remove(code);
            if (aiTrade != null) {
                ReviewScore humanScore = computeScore(humanTrade);
                ReviewScore aiScore = computeScore(aiTrade);
                YesterdayTradeReviewItem item = buildCompareItem(humanTrade, aiTrade, humanScore, aiScore);
                boolean comparable = humanScore.comparable && aiScore.comparable;
                if (comparable) {
                    int compare = Double.compare(nullSafe(aiScore.scorePct), nullSafe(humanScore.scorePct));
                    if (compare > 0) {
                        item.setWinner("ai");
                        item.setComment("AI 昨日动作次日表现更优");
                        aiBetter++;
                    } else if (compare < 0) {
                        item.setWinner("human");
                        item.setComment("你的昨日动作次日表现更优");
                        humanBetter++;
                    } else {
                        item.setWinner("tie");
                        item.setComment("双方昨日动作次日表现接近");
                        flat++;
                    }
                    humanScoreSum += nullSafe(humanScore.scorePct);
                    aiScoreSum += nullSafe(aiScore.scorePct);
                    humanScoreCount++;
                    aiScoreCount++;
                }
                response.getItemComparisons().add(item);
            } else {
                ReviewScore humanScore = computeScore(humanTrade);
                response.getHumanOnlyItems().add(buildSingleSideItem(humanTrade, humanScore, true));
                if (humanScore.comparable) {
                    humanScoreSum += nullSafe(humanScore.scorePct);
                    humanScoreCount++;
                }
            }
        }

        for (ReviewTradeCandidate aiTrade : aiByCode.values()) {
            ReviewScore aiScore = computeScore(aiTrade);
            response.getAiOnlyItems().add(buildSingleSideItem(aiTrade, aiScore, false));
            if (aiScore.comparable) {
                aiScoreSum += nullSafe(aiScore.scorePct);
                aiScoreCount++;
            }
        }

        YesterdayTradeReviewSummary humanSummary = new YesterdayTradeReviewSummary();
        humanSummary.setTradeCount(humanTrades.size());
        humanSummary.setComparableCount(humanScoreCount);
        humanSummary.setBetterCount(humanBetter);
        humanSummary.setWorseCount(aiBetter);
        humanSummary.setFlatCount(flat);
        humanSummary.setScore(humanScoreCount <= 0 ? null : round2(humanScoreSum / humanScoreCount));
        response.setHumanSummary(humanSummary);

        YesterdayTradeReviewSummary aiSummary = new YesterdayTradeReviewSummary();
        aiSummary.setTradeCount(aiTrades.size());
        aiSummary.setComparableCount(aiScoreCount);
        aiSummary.setBetterCount(aiBetter);
        aiSummary.setWorseCount(humanBetter);
        aiSummary.setFlatCount(flat);
        aiSummary.setScore(aiScoreCount <= 0 ? null : round2(aiScoreSum / aiScoreCount));
        response.setAiSummary(aiSummary);

        double humanAvg = humanSummary.getScore() == null ? Double.NEGATIVE_INFINITY : humanSummary.getScore();
        double aiAvg = aiSummary.getScore() == null ? Double.NEGATIVE_INFINITY : aiSummary.getScore();
        if (humanAvg == Double.NEGATIVE_INFINITY && aiAvg == Double.NEGATIVE_INFINITY) {
            response.setWinner("none");
            response.setSummaryText("昨天没有足够的可比较操作，暂时无法判断谁更正确。");
        } else if (aiAvg > humanAvg) {
            response.setWinner("ai");
            response.setSummaryText("按次日收益看，AI 昨日动作整体更优。AI 平均动作正确收益为 " + round2(aiAvg) + "% ，你的为 " + round2(humanAvg) + "% 。");
        } else if (aiAvg < humanAvg) {
            response.setWinner("human");
            response.setSummaryText("按次日收益看，你昨日动作整体更优。你的平均动作正确收益为 " + round2(humanAvg) + "% ，AI 为 " + round2(aiAvg) + "% 。");
        } else {
            response.setWinner("tie");
            response.setSummaryText("按次日收益看，昨天你和 AI 的动作整体表现接近。");
        }
        return response;
    }

    private Map<String, ReviewTradeCandidate> aggregateHumanTrades(List<PositionTradeEntity> trades) {
        Map<String, ReviewTradeCandidate> byCode = new LinkedHashMap<String, ReviewTradeCandidate>();
        for (PositionTradeEntity trade : trades) {
            String code = normalizeCode(trade.getCode());
            ReviewTradeCandidate existing = byCode.get(code);
            if (existing == null) {
                existing = new ReviewTradeCandidate();
                existing.code = trade.getCode();
                existing.name = trade.getName();
                existing.market = trade.getMarket();
                existing.assetType = trade.getAssetType();
                existing.currency = trade.getCurrency();
                existing.action = trade.getAction();
                existing.tradePrice = trade.getPrice();
                existing.tradeCount = 0;
                byCode.put(code, existing);
            }
            existing.tradeCount++;
            existing.action = trade.getAction();
            existing.tradePrice = trade.getPrice();
        }
        return byCode;
    }

    private Map<String, ReviewTradeCandidate> aggregateAiTrades(List<SimTradeEntity> trades) {
        Map<String, ReviewTradeCandidate> byCode = new LinkedHashMap<String, ReviewTradeCandidate>();
        for (SimTradeEntity trade : trades) {
            String code = normalizeCode(trade.getCode());
            ReviewTradeCandidate existing = byCode.get(code);
            if (existing == null) {
                existing = new ReviewTradeCandidate();
                existing.code = trade.getCode();
                existing.name = trade.getName();
                existing.market = trade.getMarket();
                existing.assetType = trade.getAssetType();
                existing.currency = trade.getCurrency();
                existing.action = trade.getAction();
                existing.tradePrice = trade.getPrice();
                existing.tradeCount = 0;
                byCode.put(code, existing);
            }
            existing.tradeCount++;
            existing.action = trade.getAction();
            existing.tradePrice = trade.getPrice();
        }
        return byCode;
    }

    private YesterdayTradeReviewItem buildCompareItem(ReviewTradeCandidate humanTrade,
                                                      ReviewTradeCandidate aiTrade,
                                                      ReviewScore humanScore,
                                                      ReviewScore aiScore) {
        YesterdayTradeReviewItem item = new YesterdayTradeReviewItem();
        item.setCode(humanTrade.code);
        item.setName(firstNonBlank(humanTrade.name, aiTrade.name, humanTrade.code));
        item.setMarket(firstNonBlank(humanTrade.market, aiTrade.market, "-"));
        item.setAssetType(firstNonBlank(humanTrade.assetType, aiTrade.assetType, "-"));
        item.setHumanAction(labelActionWithCount(humanTrade.action, humanTrade.tradeCount));
        item.setHumanTradePrice(humanTrade.tradePrice);
        item.setHumanScorePct(humanScore.scorePct);
        item.setAiAction(labelActionWithCount(aiTrade.action, aiTrade.tradeCount));
        item.setAiTradePrice(aiTrade.tradePrice);
        item.setAiScorePct(aiScore.scorePct);
        boolean comparable = humanScore.comparable && aiScore.comparable;
        item.setComparable(comparable);
        if (!comparable) {
            item.setWinner("not_comparable");
            item.setComment(firstNonBlank(humanScore.comment, aiScore.comment, "暂无可比较价格"));
        }
        return item;
    }

    private YesterdayTradeReviewItem buildSingleSideItem(ReviewTradeCandidate trade, ReviewScore score, boolean human) {
        YesterdayTradeReviewItem item = new YesterdayTradeReviewItem();
        item.setCode(trade.code);
        item.setName(trade.name);
        item.setMarket(trade.market);
        item.setAssetType(trade.assetType);
        item.setComparable(score.comparable);
        item.setWinner(human ? "human_only" : "ai_only");
        item.setComment(score.comment);
        if (human) {
            item.setHumanAction(labelActionWithCount(trade.action, trade.tradeCount));
            item.setHumanTradePrice(trade.tradePrice);
            item.setHumanScorePct(score.scorePct);
        } else {
            item.setAiAction(labelActionWithCount(trade.action, trade.tradeCount));
            item.setAiTradePrice(trade.tradePrice);
            item.setAiScorePct(score.scorePct);
        }
        return item;
    }

    private ReviewScore computeScore(ReviewTradeCandidate trade) {
        ReviewScore score = new ReviewScore();
        if (trade.tradePrice == null || trade.tradePrice <= 0d) {
            score.comparable = false;
            score.comment = "缺少有效成交价，暂无法比较";
            return score;
        }
        PositionEntity position = new PositionEntity();
        position.setAssetType(trade.assetType);
        position.setMarket(trade.market);
        position.setCode(trade.code);
        position.setName(trade.name);
        position.setCurrency(trade.currency);
        position.setAvgCost(trade.tradePrice);
        position.setUnits(1d);
        SnapshotItem snapshot = marketSnapshotService.buildSnapshotForPosition(position);
        Double latest = snapshot == null ? null : snapshot.getLatestPriceOrNav();
        if (latest == null || latest <= 0d) {
            score.comparable = false;
            score.comment = "暂无可用次日价格，暂无法比较";
            return score;
        }
        String normalizedAction = trade.action == null ? "" : trade.action.trim().toUpperCase(Locale.US);
        double pct;
        if ("SELL".equals(normalizedAction) || "CLOSE".equals(normalizedAction)) {
            pct = (trade.tradePrice / latest - 1d) * 100d;
        } else {
            pct = (latest / trade.tradePrice - 1d) * 100d;
        }
        score.comparable = true;
        score.scorePct = round2(pct);
        score.comment = labelActionWithCount(normalizedAction, trade.tradeCount) + " 次日正确收益为 " + round2(pct) + "%";
        return score;
    }

    private String labelActionWithCount(String action, int tradeCount) {
        String normalized = action == null ? "-" : action.trim().toUpperCase(Locale.US);
        return tradeCount > 1 ? normalized + " ×" + tradeCount : normalized;
    }

    private String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.US);
    }

    private String firstNonBlank(String first, String second, String fallback) {
        if (first != null && !first.trim().isEmpty()) return first;
        if (second != null && !second.trim().isEmpty()) return second;
        return fallback;
    }

    private double nullSafe(Double value) {
        return value == null ? 0d : value.doubleValue();
    }

    private double round2(double value) {
        return Math.round(value * 100.0d) / 100.0d;
    }

    private static class ReviewTradeCandidate {
        private String code;
        private String name;
        private String market;
        private String assetType;
        private String currency;
        private String action;
        private Double tradePrice;
        private int tradeCount;
    }

    private static class ReviewScore {
        private boolean comparable;
        private Double scorePct;
        private String comment;
    }
}
