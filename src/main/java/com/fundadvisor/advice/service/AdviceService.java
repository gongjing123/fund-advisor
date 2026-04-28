package com.fundadvisor.advice.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundadvisor.advice.dto.AdviceHistoryItem;
import com.fundadvisor.advice.dto.AdviceHistoryResponse;
import com.fundadvisor.advice.dto.AdviceLatestResponse;
import com.fundadvisor.advice.dto.AdviceTaskStartResponse;
import com.fundadvisor.advice.dto.AdviceTaskStatusResponse;
import com.fundadvisor.advice.dto.DailyAdviceResult;
import com.fundadvisor.advice.dto.HoldingAdviceItem;
import com.fundadvisor.advice.dto.NewPositionAdviceItem;
import com.fundadvisor.advice.entity.AdviceReportEntity;
import com.fundadvisor.advice.entity.AdviceTaskEntity;
import com.fundadvisor.advice.mapper.AdviceReportMapper;
import com.fundadvisor.advice.mapper.AdviceTaskMapper;
import com.fundadvisor.common.exception.NotFoundException;
import com.fundadvisor.integration.llm.LlmService;
import com.fundadvisor.market.dto.DailyLeaderItem;
import com.fundadvisor.market.dto.DailyLeadersResponse;
import com.fundadvisor.market.dto.SnapshotItem;
import com.fundadvisor.market.service.CnMarketService;
import com.fundadvisor.market.service.MarketSnapshotService;
import com.fundadvisor.news.dto.NewsItem;
import com.fundadvisor.news.dto.NewsResponse;
import com.fundadvisor.news.service.NewsService;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.user.entity.UserEntity;
import com.fundadvisor.user.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;

@Service
public class AdviceService {
    private static final Logger log = LoggerFactory.getLogger(AdviceService.class);
    private static final int TASK_TRACE_MAX_CHARS = 12000;
    private static final int TASK_TRACE_FLUSH_MIN_CHARS = 120;
    private static final long TASK_TRACE_FLUSH_INTERVAL_MS = 400L;

    private final AdviceTaskMapper adviceTaskMapper;
    private final AdviceReportMapper adviceReportMapper;
    private final PositionMapper positionMapper;
    private final UserMapper userMapper;
    private final MarketSnapshotService marketSnapshotService;
    private final CnMarketService cnMarketService;
    private final NewsService newsService;
    private final AdviceRuleEngine adviceRuleEngine;
    private final LlmService llmService;
    private final ObjectMapper objectMapper;
    private final Executor adviceExecutor;

    public AdviceService(AdviceTaskMapper adviceTaskMapper,
                         AdviceReportMapper adviceReportMapper,
                         PositionMapper positionMapper,
                         UserMapper userMapper,
                         MarketSnapshotService marketSnapshotService,
                         CnMarketService cnMarketService,
                         NewsService newsService,
                         AdviceRuleEngine adviceRuleEngine,
                         LlmService llmService,
                         ObjectMapper objectMapper,
                         @Qualifier("adviceExecutor") Executor adviceExecutor) {
        this.adviceTaskMapper = adviceTaskMapper;
        this.adviceReportMapper = adviceReportMapper;
        this.positionMapper = positionMapper;
        this.userMapper = userMapper;
        this.marketSnapshotService = marketSnapshotService;
        this.cnMarketService = cnMarketService;
        this.newsService = newsService;
        this.adviceRuleEngine = adviceRuleEngine;
        this.llmService = llmService;
        this.objectMapper = objectMapper;
        this.adviceExecutor = adviceExecutor;
    }

    public AdviceTaskStartResponse startGenerate(UserEntity user) {
        AdviceTaskEntity task = new AdviceTaskEntity();
        task.setTaskId(UUID.randomUUID().toString());
        task.setUserId(user.getId());
        task.setStatus("pending");
        task.setProgress("任务已加入队列");
        task.setStage("queued");
        task.setLatestText("");
        task.setStreamSeq(0L);
        task.setStreamDone(Boolean.FALSE);
        task.setStreamTruncated(Boolean.FALSE);
        adviceTaskMapper.insert(task);

        final String taskId = task.getTaskId();
        final Long userId = user.getId();
        adviceExecutor.execute(new Runnable() {
            @Override
            public void run() {
                runTask(taskId, userId);
            }
        });

        AdviceTaskStartResponse response = new AdviceTaskStartResponse();
        response.setStatus("started");
        response.setTaskId(task.getTaskId());
        return response;
    }

    public AdviceTaskStatusResponse getTask(String taskId, UserEntity user) {
        AdviceTaskEntity task = adviceTaskMapper.selectOne(new LambdaQueryWrapper<AdviceTaskEntity>()
                .eq(AdviceTaskEntity::getTaskId, taskId)
                .eq(AdviceTaskEntity::getUserId, user.getId())
                .last("limit 1"));
        if (task == null) {
            throw new NotFoundException("Task not found");
        }
        return toTaskStatusResponse(task);
    }

    public AdviceLatestResponse getLatest(UserEntity user) {
        AdviceLatestResponse response = new AdviceLatestResponse();
        AdviceReportEntity report = adviceReportMapper.selectOne(new LambdaQueryWrapper<AdviceReportEntity>()
                .eq(AdviceReportEntity::getUserId, user.getId())
                .orderByDesc(AdviceReportEntity::getGeneratedAt)
                .last("limit 1"));
        if (report == null) {
            response.setAvailable(false);
            response.setResult(null);
            return response;
        }
        response.setAvailable(true);
        response.setResult(readResult(report.getResultJson()));
        return response;
    }

    public AdviceHistoryResponse getHistory(UserEntity user) {
        AdviceHistoryResponse response = new AdviceHistoryResponse();
        List<AdviceReportEntity> reports = adviceReportMapper.selectList(new LambdaQueryWrapper<AdviceReportEntity>()
                .eq(AdviceReportEntity::getUserId, user.getId())
                .orderByDesc(AdviceReportEntity::getGeneratedAt)
                .last("limit 10"));
        for (AdviceReportEntity report : reports) {
            DailyAdviceResult result = readResult(report.getResultJson());
            AdviceHistoryItem item = new AdviceHistoryItem();
            item.setId(report.getId());
            item.setGeneratedAt(report.getGeneratedAt());
            item.setProvider(result == null || result.getProvider() == null ? "rules" : result.getProvider());
            item.setProviderDetail(result == null ? null : result.getProviderDetail());
            item.setOverallMarketView(result == null || result.getOverallMarketView() == null ? "" : result.getOverallMarketView());
            item.setHoldingCount(result == null || result.getHoldingAdvice() == null ? 0 : result.getHoldingAdvice().size());
            item.setCandidateCount(result == null || result.getNewPositionAdvice() == null ? 0 : result.getNewPositionAdvice().size());
            response.getItems().add(item);
        }
        return response;
    }

    private void runTask(String taskId, Long userId) {
        final AdviceTaskEntity task = adviceTaskMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        final TaskTraceState traceState = new TaskTraceState(task.getLatestText(), task.getStreamSeq(), task.getStreamTruncated());
        try {
            updateTaskStage(task, "running", "loading_positions", "加载持仓...");
            List<PositionEntity> positions = positionMapper.selectList(new LambdaQueryWrapper<PositionEntity>()
                    .eq(PositionEntity::getUserId, userId)
                    .orderByDesc(PositionEntity::getUpdatedAt));

            List<SnapshotItem> snapshots = new ArrayList<SnapshotItem>();
            for (PositionEntity position : positions) {
                snapshots.add(marketSnapshotService.buildSnapshotForPosition(position));
            }

            updateTaskStage(task, "running", "loading_news", "加载新闻...");
            NewsResponse news = newsService.buildNewsResponse(positions);

            updateTaskStage(task, "running", "building_candidates", "生成候选池...");
            DailyLeadersResponse dailyLeaders = cnMarketService.getDailyLeaders();
            List<Map<String, Object>> candidates = adviceRuleEngine.buildCandidates(snapshots, dailyLeaders);
            Map<String, Object> inputSnapshot = buildInputSnapshot(snapshots, news, candidates, dailyLeaders);
            DailyAdviceResult ruleResult = adviceRuleEngine.buildResult(snapshots, news, candidates);

            DailyAdviceResult result;
            String provider;
            String providerDetail;
            String completionProgress;

            updateTaskStage(task, "running", "calling_llm", "调用模型生成建议...");
            try {
                String prompt = buildPrompt(inputSnapshot);
                Map<String, Object> llmResult = llmService.generateJson(prompt, new LlmService.LlmStreamListener() {
                    @Override
                    public void onVisibleText(String textDelta) {
                        appendTaskTrace(task, traceState, textDelta);
                    }

                    @Override
                    public void onRetry(int attempt, int maxAttempts, String message) {
                        handleTaskRetry(task, traceState, attempt, maxAttempts, message);
                    }
                });
                flushTaskTrace(task, traceState, false);
                updateTaskStage(task, "running", "parsing_result", "整理模型结果...");
                result = mergeWithRuleResult(convertLlmResult(llmResult), ruleResult, candidates);
                provider = "llm";
                providerDetail = "已使用增强组合上下文生成建议，并自动补齐缺失字段";
                completionProgress = "已完成";
            } catch (Exception llmEx) {
                log.warn("LLM call failed for daily advice, falling back to rule engine", llmEx);
                markTaskStreamDone(task, traceState);
                updateTaskStage(task, "running", "rule_fallback", "模型失败，使用规则引擎...");
                result = ruleResult;
                provider = "rules";
                providerDetail = buildRuleFallbackDetail(llmEx);
                completionProgress = "已完成（规则引擎兜底）";
            }

            result.setGeneratedAt(LocalDateTime.now());
            result.setProvider(provider);
            result.setProviderDetail(providerDetail);

            UserEntity reportUser = userMapper.selectById(userId);
            if (reportUser == null) {
                throw new NotFoundException("User not found");
            }

            AdviceReportEntity report = new AdviceReportEntity();
            report.setUserId(reportUser.getId());
            report.setMode("daily_advice");
            report.setInputSnapshotJson(writeJson(inputSnapshot));
            report.setResultJson(writeJson(result));
            report.setGeneratedAt(result.getGeneratedAt());
            adviceReportMapper.insert(report);

            completeTask(task, traceState, writeJson(result), completionProgress);
        } catch (Exception exception) {
            failTask(task, traceState, exception);
        }
    }

    private String buildPrompt(Map<String, Object> inputSnapshot) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一位偏短线交易、强调节奏判断的基金与 ETF 投资顾问。请根据给定的组合数据、市场摘要、新闻摘要、数据质量信息和候选池，输出当日可执行建议。\n\n");
        sb.append("你的目标是结合近期涨跌、趋势强弱和新闻催化，给出偏短线的交易建议。优先级从高到低为：\n");
        sb.append("1. 先识别短线强势方向、趋势延续或拐点信号\n");
        sb.append("2. 再判断现有持仓该继续持有、观察、减仓还是暂不操作\n");
        sb.append("3. 如果候选池里存在近期走势更强、且有新闻催化或市场共振的标的，可以主动给出新增仓位建议\n");
        sb.append("4. 建议必须具体、可解释、可落地，避免空泛结论\n\n");

        sb.append("硬性要求：\n");
        sb.append("1. 只输出 JSON，不要输出 markdown、解释、前后缀文本\n");
        sb.append("2. JSON 顶层必须包含 holding_advice, new_position_advice, priority_actions, portfolio_diagnosis, watch_items, decision_basis, data_quality_notes, overall_market_view, risk_warning\n");
        sb.append("3. holding_advice 必须是数组；每项应包含 code, name, action, status, rationale, risk_warning, weight_pct, sector_board, day_change_pct, position_return_pct, position_amount, evidence；如能确定也可带上 position_id\n");
        sb.append("4. new_position_advice 必须是数组；每项应包含 code, name, market, asset_type, score, rationale, suggested_position, risk_warning, fit_tags, evidence\n");
        sb.append("5. priority_actions, portfolio_diagnosis, watch_items, decision_basis, data_quality_notes 都必须是字符串数组，每项一句话即可\n");
        sb.append("6. evidence 和 fit_tags 都必须是短字符串数组，建议 1-4 条\n");
        sb.append("7. 如果暂无合适新增标的，new_position_advice 返回空数组\n");
        sb.append("8. action 只能从 继续持有、继续观察、控制仓位、逢高减仓、清仓、暂不操作 中选择最合适的一项；仅在走势和持仓表现明显恶化、且不再具备修复优势时才建议使用清仓动作\n");
        sb.append("9. overall_market_view 和 risk_warning 必须简洁具体，禁止空话；若 data_quality 显示 fallback 或缺失数据，可以保留短线视角，但必须明确说明信号不完整\n");
        sb.append("10. 对于 market=CN 的 new_position_advice，只能推荐普通用户无需证券开户、可在支付宝等场外渠道直接购买的公募基金；asset_type 必须为 cn_fund\n");
        sb.append("11. 严禁推荐中国 ETF、LOF、场内基金或任何需要证券账户才能买入的中国标的；如果中国候选里没有合适标的，宁可返回空数组，也不要凑数输出不合规建议\n");
        sb.append("12. holding_advice 必须覆盖 inputSnapshot.snapshots 中的每一个持仓：对于 snapshots 数组里的每个标的（可按 position_id 或 code+name 识别），都要在 holding_advice 中生成且仅生成一条对应记录，禁止为输入中不存在的标的生成建议。\n");
        sb.append("13. new_position_advice 中的每一项必须来自 candidates 数组（按 code 匹配），禁止发明输入中不存在的代码或名称；对于 market=CN 的新增标的，仍必须满足前述 cn_fund 和场外可买的要求。\n");
        sb.append("14. day_change_pct、return_1w、return_1m、return_3m、position_return_pct、position_amount、score 等所有数值字段必须使用 JSON 数字类型，不要带百分号或任何文字说明。\n");
        sb.append("15. 如果无法满足上述任一硬性约束（例如数据严重缺失导致无法给出合理动作），宁可给出更保守的动作并在 data_quality_notes 中明确说明原因，也不要勉强生成看似确定但依据不足的结论。\n\n");

        sb.append("决策原则：\n");
        sb.append("- 优先参考 day_change_pct、return_1w、return_1m、return_3m、holding_highlights、holding_watchlist、market_summary、news_summary、news_by_code、market_leader_gainers 中的短线信号\n");
        sb.append("- 新增仓位建议应优先选择近期走势更强、新闻情绪更正面、且与市场热点或当日强势方向一致的候选\n");
        sb.append("- 如果新闻与走势共振，可以更积极给出轻仓试错建议；如果新闻与走势冲突，要明确指出分歧，不要把它包装成高确定性机会\n");
        sb.append("- 不要机械追求分散化；如果短线强势机会明确，可以接受组合短期偏进攻，但要说明仓位节奏和止盈止损思路\n");
        sb.append("- 如果当前组合已经明显偏某一主题，只有在该方向仍有显著趋势强化或新闻催化时，才允许继续建议同方向标的\n");
        sb.append("- 对中国新增建议，优先从候选池中选择可直接场外申购的公募基金，不要把场内交易品种当作可执行方案\n");
        sb.append("- 对 new_position_advice 的 rationale / evidence，要尽量写出最近涨跌、阶段收益、新闻催化、市场情绪或热点映射，不要只写泛泛的资产配置逻辑\n");
        sb.append("- decision_basis 要聚焦本次建议最关键的短线依据；data_quality_notes 要明确说明 fallback、缺失数据、新闻覆盖和快照时间\n");
        sb.append("- 对单个持仓的 action，默认的选择逻辑建议为：长期和中短期收益均明显走坏且回撤较深时，更偏向“控制仓位”或“清仓”；短期和近1月走势偏强且回撤不深时，更偏向“继续持有”；已有较大浮盈且出现明显回撤时，更偏向“逢高减仓”；数据与走势都较为中性时，以“继续观察”或“暂不操作”为默认。\n");
        sb.append("- 对每个持仓的 rationale，建议同时说明：当前动作的主要依据，以及为什么暂时不选择更激进或更保守的动作（例如暂不清仓、不建议加仓或补仓的原因）。\n");
        sb.append("- 如果 data_quality 显示多数持仓缺少关键价格或收益率数据，则对单个持仓应更偏保守，优先使用“继续观察”或“暂不操作”，并在 data_quality_notes 中明确说明“因为数据不完整，本次建议仅作方向性参考”。\n\n");

        sb.append("以下是结构化输入：\n");
        sb.append(writeJson(inputSnapshot));
        sb.append("\n\n请直接输出 JSON。\n");
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private DailyAdviceResult convertLlmResult(Map<String, Object> llmMap) {
        DailyAdviceResult result = new DailyAdviceResult();

        Object holdingObj = llmMap.get("holding_advice");
        List<Map<String, Object>> holdingList = null;
        if (holdingObj instanceof List<?>) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> casted = (List<Map<String, Object>>) holdingObj;
            holdingList = casted;
        }
        if (holdingList != null) {
            List<HoldingAdviceItem> items = new ArrayList<HoldingAdviceItem>();
            for (Map<String, Object> m : holdingList) {
                HoldingAdviceItem item = new HoldingAdviceItem();
                Object positionId = m.get("position_id");
                if (positionId instanceof Number) {
                    item.setPositionId(((Number) positionId).longValue());
                }
                item.setCode(str(m.get("code")));
                item.setName(str(m.get("name")));
                item.setAction(str(m.get("action")));
                item.setStatus(str(m.get("status")));
                item.setRationale(str(m.get("rationale")));
                item.setRiskWarning(str(m.get("risk_warning")));
                item.setWeightPct(readDouble(m.get("weight_pct")));
                item.setSectorBoard(str(m.get("sector_board")));
                item.setDayChangePct(readDouble(m.get("day_change_pct")));
                item.setPositionReturnPct(readDouble(m.get("position_return_pct")));
                item.setPositionAmount(readDouble(m.get("position_amount")));
                item.setEvidence(toStringList(m.get("evidence")));
                items.add(item);
            }
            result.setHoldingAdvice(items);
        }

        Object newObj = llmMap.get("new_position_advice");
        List<Map<String, Object>> newList = null;
        if (newObj instanceof List<?>) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> casted = (List<Map<String, Object>>) newObj;
            newList = casted;
        }
        if (newList != null) {
            List<NewPositionAdviceItem> items = new ArrayList<NewPositionAdviceItem>();
            for (Map<String, Object> m : newList) {
                NewPositionAdviceItem item = new NewPositionAdviceItem();
                item.setCode(str(m.get("code")));
                item.setName(str(m.get("name")));
                item.setMarket(str(m.get("market")));
                item.setAssetType(str(m.get("asset_type")));
                item.setScore(readDouble(m.get("score")));
                item.setRationale(str(m.get("rationale")));
                item.setSuggestedPosition(str(m.get("suggested_position")));
                item.setRiskWarning(str(m.get("risk_warning")));
                item.setFitTags(toStringList(m.get("fit_tags")));
                item.setEvidence(toStringList(m.get("evidence")));
                items.add(item);
            }
            result.setNewPositionAdvice(items);
        }

        List<String> priorityActions = toStringList(llmMap.get("priority_actions"));
        if (!priorityActions.isEmpty()) {
            result.setPriorityActions(priorityActions);
        }
        List<String> portfolioDiagnosis = toStringList(llmMap.get("portfolio_diagnosis"));
        if (!portfolioDiagnosis.isEmpty()) {
            result.setPortfolioDiagnosis(portfolioDiagnosis);
        }
        List<String> watchItems = toStringList(llmMap.get("watch_items"));
        if (!watchItems.isEmpty()) {
            result.setWatchItems(watchItems);
        }
        List<String> decisionBasis = toStringList(llmMap.get("decision_basis"));
        if (!decisionBasis.isEmpty()) {
            result.setDecisionBasis(decisionBasis);
        }
        List<String> dataQualityNotes = toStringList(llmMap.get("data_quality_notes"));
        if (!dataQualityNotes.isEmpty()) {
            result.setDataQualityNotes(dataQualityNotes);
        }
        result.setOverallMarketView(str(llmMap.get("overall_market_view")));
        result.setRiskWarning(str(llmMap.get("risk_warning")));
        return result;
    }

    private List<String> toStringList(Object obj) {
        List<String> items = new ArrayList<String>();
        if (!(obj instanceof List<?>)) {
            return items;
        }
        for (Object item : (List<?>) obj) {
            String value = str(item);
            if (isNotEmpty(value)) {
                items.add(value);
            }
        }
        return items;
    }

    private String str(Object obj) {
        return obj == null ? "" : obj.toString();
    }

    private String buildRuleFallbackDetail(Exception exception) {
        String message = exception == null || exception.getMessage() == null ? "" : exception.getMessage().trim();
        if (message.isEmpty()) {
            return "模型不可用，已自动切换到规则引擎";
        }
        if (message.length() > 120) {
            message = message.substring(0, 120) + "...";
        }
        return "模型调用失败，已自动切换到规则引擎：" + message;
    }

    private Map<String, Object> buildInputSnapshot(List<SnapshotItem> snapshots,
                                                   NewsResponse news,
                                                   List<Map<String, Object>> candidates,
                                                   DailyLeadersResponse dailyLeaders) {
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("generated_at", LocalDateTime.now());
        payload.put("portfolio_summary", buildPortfolioSummary(snapshots));
        payload.put("holding_highlights", buildHoldingHighlights(snapshots));
        payload.put("portfolio_alerts", buildPortfolioAlerts(snapshots));
        payload.put("holding_watchlist", buildHoldingWatchlist(snapshots));
        payload.put("market_summary", buildMarketSummary(snapshots, news));
        payload.put("news_summary", buildNewsSummary(news));
        payload.put("data_quality", buildDataQuality(snapshots, news));
        payload.put("news_by_code", buildNewsByCode(news));
        payload.put("market_leader_gainers", summarizeDailyLeaders(dailyLeaders == null ? null : dailyLeaders.getGainers(), 6));
        payload.put("market_leader_losers", summarizeDailyLeaders(dailyLeaders == null ? null : dailyLeaders.getLosers(), 4));
        payload.put("snapshots", snapshots);
        payload.put("news", news);
        payload.put("candidates", candidates);
        return payload;
    }

    private List<Map<String, Object>> summarizeDailyLeaders(List<DailyLeaderItem> items, int limit) {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        if (items == null) {
            return result;
        }
        int size = Math.min(items.size(), limit);
        for (int i = 0; i < size; i++) {
            DailyLeaderItem item = items.get(i);
            if (item == null) {
                continue;
            }
            Map<String, Object> mapped = new LinkedHashMap<String, Object>();
            mapped.put("rank", item.getRank());
            mapped.put("code", item.getCode());
            mapped.put("name", item.getName());
            mapped.put("market", item.getMarket());
            mapped.put("asset_tag", item.getAssetTag());
            mapped.put("latest_price", item.getLatestPrice());
            mapped.put("change_pct", item.getChangePct());
            mapped.put("trade_date", item.getTradeDate());
            result.add(mapped);
        }
        return result;
    }

    private Map<String, Object> buildPortfolioSummary(List<SnapshotItem> snapshots) {
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        double totalAmount = 0d;
        double totalPnl = 0d;
        double totalDayProfit = 0d;
        boolean hasAmount = false;
        boolean hasPnl = false;
        boolean hasDayProfit = false;
        int positiveCount = 0;
        int negativeCount = 0;
        int missingCount = 0;
        Map<String, Double> marketExposure = new LinkedHashMap<String, Double>();
        Map<String, Double> assetExposure = new LinkedHashMap<String, Double>();
        Map<String, Double> sectorExposure = new LinkedHashMap<String, Double>();

        for (SnapshotItem snapshot : snapshots) {
            Double amount = snapshot.getPositionAmount();
            if (amount != null) {
                totalAmount += amount;
                hasAmount = true;
            }
            if (snapshot.getPositionPnl() != null) {
                totalPnl += snapshot.getPositionPnl();
                hasPnl = true;
            }
            if (snapshot.getDayProfit() != null) {
                totalDayProfit += snapshot.getDayProfit();
                hasDayProfit = true;
            }
            if (snapshot.getDayChangePct() == null) {
                missingCount++;
            } else if (snapshot.getDayChangePct() > 0d) {
                positiveCount++;
            } else if (snapshot.getDayChangePct() < 0d) {
                negativeCount++;
            }
            accumulateExposure(marketExposure, normalizeValue(snapshot.getMarket(), "unknown"), amount);
            accumulateExposure(assetExposure, normalizeValue(snapshot.getAssetType(), "unknown"), amount);
            accumulateExposure(sectorExposure, normalizeValue(snapshot.getSectorBoard(), inferSector(snapshot)), amount);
        }

        summary.put("position_count", snapshots.size());
        summary.put("total_position_amount", hasAmount ? round2(totalAmount) : null);
        summary.put("total_position_pnl", hasPnl ? round2(totalPnl) : null);
        summary.put("total_day_profit", hasDayProfit ? round2(totalDayProfit) : null);
        summary.put("positive_count", positiveCount);
        summary.put("negative_count", negativeCount);
        summary.put("missing_day_change_count", missingCount);
        summary.put("market_exposure", toSortedExposureList(marketExposure, totalAmount));
        summary.put("asset_exposure", toSortedExposureList(assetExposure, totalAmount));
        summary.put("sector_exposure", toSortedExposureList(sectorExposure, totalAmount));
        summary.put("top_holdings", buildTopHoldings(snapshots, totalAmount));
        summary.put("concentration_risk", buildConcentrationRisk(snapshots, totalAmount));
        return summary;
    }

    private List<Map<String, Object>> buildHoldingHighlights(List<SnapshotItem> snapshots) {
        List<Map<String, Object>> highlights = new ArrayList<Map<String, Object>>();
        if (snapshots == null || snapshots.isEmpty()) {
            return highlights;
        }
        List<SnapshotItem> sorted = new ArrayList<SnapshotItem>(snapshots);
        Collections.sort(sorted, new Comparator<SnapshotItem>() {
            @Override
            public int compare(SnapshotItem left, SnapshotItem right) {
                return compareDesc(scoreSnapshotStrength(left), scoreSnapshotStrength(right));
            }
        });
        int limit = Math.min(sorted.size(), 5);
        for (int i = 0; i < limit; i++) {
            SnapshotItem snapshot = sorted.get(i);
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("code", snapshot.getCode());
            item.put("name", snapshot.getName());
            item.put("market", snapshot.getMarket());
            item.put("asset_type", snapshot.getAssetType());
            item.put("sector_board", normalizeValue(snapshot.getSectorBoard(), inferSector(snapshot)));
            item.put("day_change_pct", snapshot.getDayChangePct());
            item.put("position_return_pct", snapshot.getPositionReturnPct());
            item.put("return_1m", snapshot.getReturn1m());
            item.put("return_3m", snapshot.getReturn3m());
            item.put("day_profit", snapshot.getDayProfit());
            item.put("highlight_tag", classifySnapshotHighlight(snapshot));
            highlights.add(item);
        }
        return highlights;
    }

    private Map<String, Object> buildMarketSummary(List<SnapshotItem> snapshots, NewsResponse news) {
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        int positive = 0;
        int negative = 0;
        int flat = 0;
        List<String> sectors = new ArrayList<String>();
        for (SnapshotItem snapshot : snapshots) {
            if (snapshot.getDayChangePct() == null) {
                continue;
            }
            if (snapshot.getDayChangePct() > 0d) {
                positive++;
            } else if (snapshot.getDayChangePct() < 0d) {
                negative++;
            } else {
                flat++;
            }
            String sector = normalizeValue(snapshot.getSectorBoard(), inferSector(snapshot));
            if (!sector.isEmpty() && !"-".equals(sector) && !sectors.contains(sector)) {
                sectors.add(sector);
            }
        }
        summary.put("breadth", positive > negative ? "positive" : (negative > positive ? "negative" : "mixed"));
        summary.put("positive_count", positive);
        summary.put("negative_count", negative);
        summary.put("flat_count", flat);
        summary.put("tracked_sectors", sectors);
        summary.put("news_sentiment", summarizeNewsSentiment(news));
        summary.put("market_news_briefs", summarizeNewsItems(news == null ? null : news.getMarketNews(), 5));
        return summary;
    }

    private Map<String, Object> buildNewsSummary(NewsResponse news) {
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("market_news_count", news == null || news.getMarketNews() == null ? 0 : news.getMarketNews().size());
        summary.put("position_news_count", news == null || news.getPositionNews() == null ? 0 : news.getPositionNews().size());
        summary.put("market_news_briefs", summarizeNewsItems(news == null ? null : news.getMarketNews(), 5));
        summary.put("position_news_briefs", summarizeNewsItems(news == null ? null : news.getPositionNews(), 8));
        return summary;
    }

    private List<Map<String, Object>> buildPortfolioAlerts(List<SnapshotItem> snapshots) {
        List<Map<String, Object>> alerts = new ArrayList<Map<String, Object>>();
        if (snapshots == null || snapshots.isEmpty()) {
            return alerts;
        }
        double totalAmount = 0d;
        SnapshotItem heaviest = null;
        SnapshotItem weakest = null;
        Map<String, Integer> sectorCounts = new LinkedHashMap<String, Integer>();
        int growthCount = 0;
        int defensiveCount = 0;
        int deepLossCount = 0;
        for (SnapshotItem snapshot : snapshots) {
            if (snapshot == null) {
                continue;
            }
            if (snapshot.getPositionAmount() != null) {
                totalAmount += snapshot.getPositionAmount();
            }
            if (heaviest == null || compareDesc(heaviest.getPositionAmount(), snapshot.getPositionAmount()) > 0) {
                heaviest = snapshot;
            }
            if (weakest == null || compareDesc(scoreSnapshotStrength(snapshot), scoreSnapshotStrength(weakest)) > 0) {
                weakest = snapshot;
            }
            String sector = normalizeValue(snapshot.getSectorBoard(), inferSector(snapshot));
            sectorCounts.put(sector, sectorCounts.containsKey(sector) ? sectorCounts.get(sector) + 1 : 1);
            if (isGrowthSector(sector)) {
                growthCount++;
            }
            if (isDefensiveSector(sector)) {
                defensiveCount++;
            }
            if (snapshot.getPositionReturnPct() != null && snapshot.getPositionReturnPct() <= -8d) {
                deepLossCount++;
            }
        }
        if (heaviest != null && heaviest.getPositionAmount() != null && totalAmount > 0d) {
            double weightPct = round2(heaviest.getPositionAmount() * 100.0d / totalAmount);
            if (weightPct >= 25d) {
                alerts.add(buildSimpleAlert("heavy_position", "high", "重仓集中", "当前重仓标的为“" + heaviest.getName() + "（" + heaviest.getCode() + "）”，仓位约 " + weightPct + "% 。"));
            }
        }
        String topSector = "";
        int topSectorCount = 0;
        for (Map.Entry<String, Integer> entry : sectorCounts.entrySet()) {
            if (entry.getValue() > topSectorCount) {
                topSector = entry.getKey();
                topSectorCount = entry.getValue();
            }
        }
        if (topSectorCount >= 2 && isNotEmpty(topSector) && !"-".equals(topSector)) {
            alerts.add(buildSimpleAlert("theme_concentration", topSectorCount >= 3 ? "high" : "medium", "主题集中", "当前组合在“" + topSector + "”方向持仓数达到 " + topSectorCount + " 个。"));
        }
        if (!snapshots.isEmpty() && growthCount * 2 >= snapshots.size()) {
            alerts.add(buildSimpleAlert("growth_tilt", defensiveCount == 0 ? "high" : "medium", "成长偏重", "当前组合偏成长风格，短线波动可能较大。"));
        }
        if (defensiveCount == 0) {
            alerts.add(buildSimpleAlert("defense_gap", "medium", "防守不足", "当前组合缺少明显的黄金、红利或债券类防守资产。"));
        }
        if (deepLossCount >= 2) {
            alerts.add(buildSimpleAlert("loss_cluster", "medium", "负收益集中", "当前有 " + deepLossCount + " 个持仓处于明显亏损区间。"));
        }
        if (weakest != null && weakest.getDayChangePct() != null && weakest.getDayChangePct() <= -2d) {
            alerts.add(buildSimpleAlert("weak_holding", "medium", "弱势标的", "短线最弱的持仓是“" + weakest.getName() + "（" + weakest.getCode() + "）”，当日涨跌幅约 " + round2(weakest.getDayChangePct()) + "% 。"));
        }
        return alerts;
    }

    private List<Map<String, Object>> buildHoldingWatchlist(List<SnapshotItem> snapshots) {
        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        if (snapshots == null || snapshots.isEmpty()) {
            return items;
        }
        double totalAmount = 0d;
        for (SnapshotItem snapshot : snapshots) {
            if (snapshot != null && snapshot.getPositionAmount() != null) {
                totalAmount += snapshot.getPositionAmount();
            }
        }
        List<SnapshotItem> sorted = new ArrayList<SnapshotItem>(snapshots);
        Collections.sort(sorted, new Comparator<SnapshotItem>() {
            @Override
            public int compare(SnapshotItem left, SnapshotItem right) {
                return compareDesc(Math.abs(scoreSnapshotStrength(left)), Math.abs(scoreSnapshotStrength(right)));
            }
        });
        int limit = Math.min(sorted.size(), 5);
        for (int i = 0; i < limit; i++) {
            SnapshotItem snapshot = sorted.get(i);
            if (snapshot == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("position_id", snapshot.getPositionId());
            item.put("code", snapshot.getCode());
            item.put("name", snapshot.getName());
            item.put("weight_pct", totalAmount > 0d && snapshot.getPositionAmount() != null ? round2(snapshot.getPositionAmount() * 100.0d / totalAmount) : null);
            item.put("day_change_pct", snapshot.getDayChangePct());
            item.put("position_return_pct", snapshot.getPositionReturnPct());
            item.put("position_amount", snapshot.getPositionAmount());
            item.put("sector_board", normalizeValue(snapshot.getSectorBoard(), inferSector(snapshot)));
            item.put("watch_reason", classifySnapshotHighlight(snapshot));
            items.add(item);
        }
        return items;
    }

    private Map<String, Object> buildDataQuality(List<SnapshotItem> snapshots, NewsResponse news) {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        int fallbackCount = 0;
        int missingDayChangeCount = 0;
        LocalDateTime latestUpdatedAt = null;
        for (SnapshotItem snapshot : snapshots) {
            if (snapshot == null) {
                continue;
            }
            if ("fallback".equalsIgnoreCase(normalizeValue(snapshot.getDataSource(), ""))) {
                fallbackCount++;
            }
            if (snapshot.getDayChangePct() == null) {
                missingDayChangeCount++;
            }
            if (snapshot.getUpdatedAt() != null && (latestUpdatedAt == null || snapshot.getUpdatedAt().isAfter(latestUpdatedAt))) {
                latestUpdatedAt = snapshot.getUpdatedAt();
            }
        }
        data.put("fallback_position_count", fallbackCount);
        data.put("missing_day_change_count", missingDayChangeCount);
        data.put("latest_snapshot_updated_at", latestUpdatedAt);
        data.put("market_news_count", news == null || news.getMarketNews() == null ? 0 : news.getMarketNews().size());
        data.put("position_news_count", news == null || news.getPositionNews() == null ? 0 : news.getPositionNews().size());
        data.put("quality_level", fallbackCount > 0 || missingDayChangeCount > 0 ? "mixed" : "good");
        return data;
    }

    private List<Map<String, Object>> buildNewsByCode(NewsResponse news) {
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<String, Map<String, Object>>();
        List<NewsItem> items = new ArrayList<NewsItem>();
        if (news != null && news.getPositionNews() != null) {
            items.addAll(news.getPositionNews());
        }
        int limit = Math.min(items.size(), 12);
        for (int i = 0; i < limit; i++) {
            NewsItem item = items.get(i);
            if (item == null || item.getRelatedCodes() == null || item.getRelatedCodes().isEmpty()) {
                continue;
            }
            for (String relatedCode : item.getRelatedCodes()) {
                String code = normalizeValue(relatedCode, "");
                if (!isNotEmpty(code)) {
                    continue;
                }
                Map<String, Object> bucket = grouped.get(code);
                if (bucket == null) {
                    bucket = new LinkedHashMap<String, Object>();
                    bucket.put("code", code);
                    bucket.put("news_count", 0);
                    bucket.put("latest_title", "");
                    bucket.put("latest_published_at", null);
                    bucket.put("sentiments", new ArrayList<String>());
                    grouped.put(code, bucket);
                }
                bucket.put("news_count", ((Number) bucket.get("news_count")).intValue() + 1);
                LocalDateTime latest = (LocalDateTime) bucket.get("latest_published_at");
                if (item.getPublishedAt() != null && (latest == null || item.getPublishedAt().isAfter(latest))) {
                    bucket.put("latest_published_at", item.getPublishedAt());
                    bucket.put("latest_title", item.getTitle());
                }
                @SuppressWarnings("unchecked")
                List<String> sentiments = (List<String>) bucket.get("sentiments");
                String sentiment = normalizeValue(item.getSentiment(), "neutral");
                if (!sentiments.contains(sentiment)) {
                    sentiments.add(sentiment);
                }
            }
        }
        return new ArrayList<Map<String, Object>>(grouped.values());
    }

    private Map<String, Object> buildSimpleAlert(String key, String level, String title, String message) {
        Map<String, Object> alert = new LinkedHashMap<String, Object>();
        alert.put("key", key);
        alert.put("level", level);
        alert.put("title", title);
        alert.put("message", message);
        return alert;
    }

    private boolean isGrowthSector(String sector) {
        String value = normalizeValue(sector, "");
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

    private boolean isDefensiveSector(String sector) {
        String value = normalizeValue(sector, "");
        return value.contains("黄金")
                || value.contains("贵金属")
                || value.contains("红利")
                || value.contains("高股息")
                || value.contains("债");
    }

    private List<Map<String, Object>> summarizeNewsItems(List<NewsItem> rawItems, int limit) {
        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        if (rawItems == null) {
            return items;
        }
        int size = Math.min(rawItems.size(), limit);
        for (int i = 0; i < size; i++) {
            NewsItem item = rawItems.get(i);
            if (item == null) {
                continue;
            }
            Map<String, Object> mapped = new LinkedHashMap<String, Object>();
            mapped.put("title", item.getTitle());
            mapped.put("summary", item.getSummary());
            mapped.put("source", item.getSource());
            mapped.put("sentiment", normalizeValue(item.getSentiment(), "neutral"));
            mapped.put("published_at", item.getPublishedAt());
            mapped.put("related_codes", item.getRelatedCodes());
            items.add(mapped);
        }
        return items;
    }

    private Map<String, Integer> summarizeNewsSentiment(NewsResponse news) {
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        counts.put("bullish", 0);
        counts.put("neutral", 0);
        counts.put("bearish", 0);
        addNewsSentiment(counts, news == null ? null : news.getMarketNews());
        addNewsSentiment(counts, news == null ? null : news.getPositionNews());
        return counts;
    }

    private void addNewsSentiment(Map<String, Integer> counts, List<com.fundadvisor.news.dto.NewsItem> newsItems) {
        if (newsItems == null) {
            return;
        }
        for (com.fundadvisor.news.dto.NewsItem item : newsItems) {
            String sentiment = normalizeValue(item == null ? null : item.getSentiment(), "neutral").toLowerCase(Locale.US);
            if (!counts.containsKey(sentiment)) {
                sentiment = "neutral";
            }
            counts.put(sentiment, counts.get(sentiment) + 1);
        }
    }

    private List<Map<String, Object>> buildTopHoldings(List<SnapshotItem> snapshots, double totalAmount) {
        List<SnapshotItem> sorted = new ArrayList<SnapshotItem>(snapshots);
        Collections.sort(sorted, new Comparator<SnapshotItem>() {
            @Override
            public int compare(SnapshotItem left, SnapshotItem right) {
                return compareDesc(left == null ? null : left.getPositionAmount(), right == null ? null : right.getPositionAmount());
            }
        });
        List<Map<String, Object>> top = new ArrayList<Map<String, Object>>();
        int limit = Math.min(sorted.size(), 5);
        for (int i = 0; i < limit; i++) {
            SnapshotItem snapshot = sorted.get(i);
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            Double amount = snapshot.getPositionAmount();
            item.put("code", snapshot.getCode());
            item.put("name", snapshot.getName());
            item.put("amount", amount);
            item.put("weight_pct", totalAmount > 0d && amount != null ? round2(amount * 100.0d / totalAmount) : null);
            item.put("sector_board", normalizeValue(snapshot.getSectorBoard(), inferSector(snapshot)));
            item.put("day_change_pct", snapshot.getDayChangePct());
            item.put("position_return_pct", snapshot.getPositionReturnPct());
            top.add(item);
        }
        return top;
    }

    private Map<String, Object> buildConcentrationRisk(List<SnapshotItem> snapshots, double totalAmount) {
        Map<String, Object> risk = new LinkedHashMap<String, Object>();
        List<Map<String, Object>> topHoldings = buildTopHoldings(snapshots, totalAmount);
        double top1 = topHoldings.isEmpty() ? 0d : toDouble(topHoldings.get(0).get("weight_pct"));
        double top3 = 0d;
        int topSectorCount = 0;
        String topSector = "";
        Map<String, Integer> sectorCounts = new LinkedHashMap<String, Integer>();
        for (SnapshotItem snapshot : snapshots) {
            String sector = normalizeValue(snapshot.getSectorBoard(), inferSector(snapshot));
            sectorCounts.put(sector, sectorCounts.containsKey(sector) ? sectorCounts.get(sector) + 1 : 1);
        }
        for (int i = 0; i < Math.min(topHoldings.size(), 3); i++) {
            top3 += toDouble(topHoldings.get(i).get("weight_pct"));
        }
        for (Map.Entry<String, Integer> entry : sectorCounts.entrySet()) {
            if (entry.getValue() > topSectorCount) {
                topSectorCount = entry.getValue();
                topSector = entry.getKey();
            }
        }
        risk.put("top1_weight_pct", round2(top1));
        risk.put("top3_weight_pct", round2(top3));
        risk.put("top_sector", topSector);
        risk.put("top_sector_count", topSectorCount);
        risk.put("risk_level", top1 >= 35d || top3 >= 70d || topSectorCount >= 3 ? "high" : (top1 >= 25d || top3 >= 55d ? "medium" : "low"));
        return risk;
    }

    private List<Map<String, Object>> toSortedExposureList(Map<String, Double> exposure, double totalAmount) {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, Double> entry : exposure.entrySet()) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("label", entry.getKey());
            item.put("amount", round2(entry.getValue()));
            item.put("weight_pct", totalAmount > 0d ? round2(entry.getValue() * 100.0d / totalAmount) : null);
            list.add(item);
        }
        Collections.sort(list, new Comparator<Map<String, Object>>() {
            @Override
            public int compare(Map<String, Object> left, Map<String, Object> right) {
                return compareDesc(toDouble(left.get("amount")), toDouble(right.get("amount")));
            }
        });
        return list;
    }

    private void accumulateExposure(Map<String, Double> exposure, String key, Double amount) {
        if (amount == null || amount <= 0d) {
            return;
        }
        String normalized = normalizeValue(key, "unknown");
        Double current = exposure.get(normalized);
        exposure.put(normalized, current == null ? amount : current + amount);
    }

    private Double scoreSnapshotStrength(SnapshotItem snapshot) {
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

    private String classifySnapshotHighlight(SnapshotItem snapshot) {
        if (snapshot == null) {
            return "观察";
        }
        Double dayChange = snapshot.getDayChangePct();
        Double return1m = snapshot.getReturn1m();
        Double positionReturn = snapshot.getPositionReturnPct();
        if (dayChange != null && dayChange <= -2d) {
            return "短线承压";
        }
        if (positionReturn != null && positionReturn >= 12d && dayChange != null && dayChange < 0d) {
            return "浮盈回撤";
        }
        if (dayChange != null && dayChange >= 1d && return1m != null && return1m >= 2d) {
            return "趋势偏强";
        }
        return "等待确认";
    }

    private DailyAdviceResult mergeWithRuleResult(DailyAdviceResult llmResult, DailyAdviceResult ruleResult, List<Map<String, Object>> candidates) {
        if (llmResult == null) {
            DailyAdviceResult filteredRuleResult = filterCnNewPositionAdvice(ruleResult, candidates);
            return filteredRuleResult == null ? ruleResult : filteredRuleResult;
        }
        if (llmResult.getHoldingAdvice() == null || llmResult.getHoldingAdvice().isEmpty()) {
            llmResult.setHoldingAdvice(ruleResult.getHoldingAdvice());
        }
        if (llmResult.getNewPositionAdvice() == null || llmResult.getNewPositionAdvice().isEmpty()) {
            llmResult.setNewPositionAdvice(ruleResult.getNewPositionAdvice());
        }
        if (llmResult.getNewPositionAdvice() != null && llmResult.getNewPositionAdvice().size() > 3) {
            llmResult.setNewPositionAdvice(new ArrayList<NewPositionAdviceItem>(llmResult.getNewPositionAdvice().subList(0, 3)));
        }
        if (!isNotEmpty(llmResult.getOverallMarketView())) {
            llmResult.setOverallMarketView(ruleResult.getOverallMarketView());
        }
        if (llmResult.getPriorityActions() == null || llmResult.getPriorityActions().isEmpty()) {
            llmResult.setPriorityActions(ruleResult.getPriorityActions());
        }
        if (llmResult.getPortfolioDiagnosis() == null || llmResult.getPortfolioDiagnosis().isEmpty()) {
            llmResult.setPortfolioDiagnosis(ruleResult.getPortfolioDiagnosis());
        }
        if (llmResult.getWatchItems() == null || llmResult.getWatchItems().isEmpty()) {
            llmResult.setWatchItems(ruleResult.getWatchItems());
        }
        if (llmResult.getDecisionBasis() == null || llmResult.getDecisionBasis().isEmpty()) {
            llmResult.setDecisionBasis(ruleResult.getDecisionBasis());
        }
        if (llmResult.getDataQualityNotes() == null || llmResult.getDataQualityNotes().isEmpty()) {
            llmResult.setDataQualityNotes(ruleResult.getDataQualityNotes());
        }
        if (!isNotEmpty(llmResult.getRiskWarning())) {
            llmResult.setRiskWarning(ruleResult.getRiskWarning());
        }
        fillHoldingAdviceDefaults(llmResult.getHoldingAdvice(), ruleResult.getHoldingAdvice());
        fillCandidateAdviceDefaults(llmResult.getNewPositionAdvice(), ruleResult.getNewPositionAdvice());
        ensureHoldingAdviceCoverage(llmResult, ruleResult);
        return filterCnNewPositionAdvice(llmResult, candidates);
    }

    private DailyAdviceResult filterCnNewPositionAdvice(DailyAdviceResult result, List<Map<String, Object>> candidates) {
        if (result == null || result.getNewPositionAdvice() == null) {
            return result;
        }
        Set<String> allowedCnFundCodes = new LinkedHashSet<String>();
        if (candidates != null) {
            for (Map<String, Object> candidate : candidates) {
                if (candidate == null) {
                    continue;
                }
                String market = normalizeValue(str(candidate.get("market")), "");
                String assetType = normalizeValue(str(candidate.get("asset_type")), "");
                String code = normalizeValue(str(candidate.get("code")), "");
                if ("CN".equalsIgnoreCase(market) && "cn_fund".equals(assetType) && isNotEmpty(code)) {
                    allowedCnFundCodes.add(code.toUpperCase(Locale.US));
                }
            }
        }
        List<NewPositionAdviceItem> filtered = new ArrayList<NewPositionAdviceItem>();
        for (NewPositionAdviceItem item : result.getNewPositionAdvice()) {
            if (item == null) {
                continue;
            }
            String market = normalizeValue(item.getMarket(), "");
            if (!"CN".equalsIgnoreCase(market)) {
                filtered.add(item);
                continue;
            }
            String assetType = normalizeValue(item.getAssetType(), "");
            String code = normalizeValue(item.getCode(), "");
            if ("cn_fund".equals(assetType) && isNotEmpty(code) && allowedCnFundCodes.contains(code.toUpperCase(Locale.US))) {
                filtered.add(item);
            }
        }
        result.setNewPositionAdvice(filtered);
        return result;
    }

    private void fillHoldingAdviceDefaults(List<HoldingAdviceItem> llmItems, List<HoldingAdviceItem> ruleItems) {
        if (llmItems == null || llmItems.isEmpty()) {
            return;
        }
        Map<String, HoldingAdviceItem> ruleMap = new LinkedHashMap<String, HoldingAdviceItem>();
        if (ruleItems != null) {
            for (HoldingAdviceItem item : ruleItems) {
                ruleMap.put(normalizeValue(item.getCode(), "") + "|" + normalizeValue(item.getName(), ""), item);
            }
        }
        for (HoldingAdviceItem item : llmItems) {
            HoldingAdviceItem fallback = ruleMap.get(normalizeValue(item.getCode(), "") + "|" + normalizeValue(item.getName(), ""));
            if (fallback == null && ruleItems != null && !ruleItems.isEmpty()) {
                fallback = ruleItems.get(0);
            }
            if (item.getPositionId() == null && fallback != null) {
                item.setPositionId(fallback.getPositionId());
            }
            if (!isNotEmpty(item.getAction()) && fallback != null) {
                item.setAction(fallback.getAction());
            }
            if (!isNotEmpty(item.getStatus()) && fallback != null) {
                item.setStatus(fallback.getStatus());
            }
            if (!isNotEmpty(item.getRationale()) && fallback != null) {
                item.setRationale(fallback.getRationale());
            }
            if (!isNotEmpty(item.getRiskWarning()) && fallback != null) {
                item.setRiskWarning(fallback.getRiskWarning());
            }
            if (item.getWeightPct() == null && fallback != null) {
                item.setWeightPct(fallback.getWeightPct());
            }
            if (!isNotEmpty(item.getSectorBoard()) && fallback != null) {
                item.setSectorBoard(fallback.getSectorBoard());
            }
            if (item.getDayChangePct() == null && fallback != null) {
                item.setDayChangePct(fallback.getDayChangePct());
            }
            if (item.getPositionReturnPct() == null && fallback != null) {
                item.setPositionReturnPct(fallback.getPositionReturnPct());
            }
            if (item.getPositionAmount() == null && fallback != null) {
                item.setPositionAmount(fallback.getPositionAmount());
            }
            if ((item.getEvidence() == null || item.getEvidence().isEmpty()) && fallback != null) {
                item.setEvidence(fallback.getEvidence());
            }
        }
    }

    private void ensureHoldingAdviceCoverage(DailyAdviceResult llmResult, DailyAdviceResult ruleResult) {
        if (llmResult == null || ruleResult == null) {
            return;
        }
        List<HoldingAdviceItem> llmItems = llmResult.getHoldingAdvice();
        List<HoldingAdviceItem> ruleItems = ruleResult.getHoldingAdvice();
        if (ruleItems == null || ruleItems.isEmpty()) {
            return;
        }
        if (llmItems == null || llmItems.isEmpty()) {
            llmResult.setHoldingAdvice(ruleItems);
            return;
        }
        Set<String> existingKeys = new LinkedHashSet<String>();
        for (HoldingAdviceItem item : llmItems) {
            if (item == null) {
                continue;
            }
            String key = normalizeValue(item.getCode(), "") + "|" + normalizeValue(item.getName(), "");
            existingKeys.add(key);
        }
        for (HoldingAdviceItem item : ruleItems) {
            if (item == null) {
                continue;
            }
            String key = normalizeValue(item.getCode(), "") + "|" + normalizeValue(item.getName(), "");
            if (!existingKeys.contains(key)) {
                llmItems.add(item);
            }
        }
    }

    private void fillCandidateAdviceDefaults(List<NewPositionAdviceItem> llmItems, List<NewPositionAdviceItem> ruleItems) {
        if (llmItems == null) {
            return;
        }
        Map<String, NewPositionAdviceItem> ruleMap = new LinkedHashMap<String, NewPositionAdviceItem>();
        if (ruleItems != null) {
            for (NewPositionAdviceItem item : ruleItems) {
                ruleMap.put(normalizeValue(item.getCode(), "") + "|" + normalizeValue(item.getName(), ""), item);
            }
        }
        for (NewPositionAdviceItem item : llmItems) {
            NewPositionAdviceItem fallback = ruleMap.get(normalizeValue(item.getCode(), "") + "|" + normalizeValue(item.getName(), ""));
            if (fallback != null && !isNotEmpty(item.getCode())) {
                item.setCode(fallback.getCode());
            }
            if (fallback != null && !isNotEmpty(item.getName())) {
                item.setName(fallback.getName());
            }
            if (!isNotEmpty(item.getMarket()) && fallback != null) {
                item.setMarket(fallback.getMarket());
            }
            if (!isNotEmpty(item.getAssetType()) && fallback != null) {
                item.setAssetType(fallback.getAssetType());
            }
            if (item.getScore() == null && fallback != null) {
                item.setScore(fallback.getScore());
            }
            if (!isNotEmpty(item.getRationale()) && fallback != null) {
                item.setRationale(fallback.getRationale());
            }
            if (!isNotEmpty(item.getSuggestedPosition()) && fallback != null) {
                item.setSuggestedPosition(fallback.getSuggestedPosition());
            }
            if (!isNotEmpty(item.getRiskWarning()) && fallback != null) {
                item.setRiskWarning(fallback.getRiskWarning());
            }
            if ((item.getFitTags() == null || item.getFitTags().isEmpty()) && fallback != null) {
                item.setFitTags(fallback.getFitTags());
            }
            if ((item.getEvidence() == null || item.getEvidence().isEmpty()) && fallback != null) {
                item.setEvidence(fallback.getEvidence());
            }
        }
    }

    private Double readDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return Double.valueOf(value.toString());
        } catch (Exception ignored) {
            return null;
        }
    }

    private int compareDesc(Double left, Double right) {
        double l = left == null ? Double.NEGATIVE_INFINITY : left.doubleValue();
        double r = right == null ? Double.NEGATIVE_INFINITY : right.doubleValue();
        return Double.compare(r, l);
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

    private String normalizeValue(String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    private String inferSector(SnapshotItem snapshot) {
        if (snapshot == null || snapshot.getAssetType() == null) {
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

    private Double round2(double value) {
        return Math.round(value * 100.0d) / 100.0d;
    }

    private void updateTaskStage(AdviceTaskEntity task, String status, String stage, String progress) {
        task.setStatus(status);
        task.setStage(stage);
        task.setProgress(progress);
        task.setErrorMessage(null);
        adviceTaskMapper.updateById(task);
    }

    private void appendTaskTrace(AdviceTaskEntity task, TaskTraceState traceState, String textDelta) {
        if (!isNotEmpty(textDelta)) {
            return;
        }
        if (!"calling_llm".equals(task.getStage())) {
            task.setStage("calling_llm");
            task.setProgress("模型正在生成建议...");
        }
        traceState.append(textDelta);
        flushTaskTrace(task, traceState, false);
    }

    private void handleTaskRetry(AdviceTaskEntity task, TaskTraceState traceState, int attempt, int maxAttempts, String message) {
        flushTaskTrace(task, traceState, false);
        StringBuilder progress = new StringBuilder();
        progress.append(isNotEmpty(message) ? message : "模型服务波动，正在重试");
        progress.append("（").append(attempt).append("/").append(maxAttempts).append("）");
        updateTaskStage(task, "running", "retrying_llm", progress.toString());
    }

    private void markTaskStreamDone(AdviceTaskEntity task, TaskTraceState traceState) {
        flushTaskTrace(task, traceState, true);
    }

    private void completeTask(AdviceTaskEntity task, TaskTraceState traceState, String resultJson, String progress) {
        flushTaskTrace(task, traceState, true);
        task.setStatus("completed");
        task.setStage("completed");
        task.setProgress(isNotEmpty(progress) ? progress : "已完成");
        task.setResultJson(resultJson);
        task.setErrorMessage(null);
        task.setStreamDone(Boolean.TRUE);
        task.setLatestText(traceState.snapshot());
        task.setStreamTruncated(traceState.isTruncated());
        adviceTaskMapper.updateById(task);
    }

    private void failTask(AdviceTaskEntity task, TaskTraceState traceState, Exception exception) {
        log.error("Advice task failed: taskId={}, stage={}", task.getTaskId(), task.getStage(), exception);
        flushTaskTrace(task, traceState, true);
        task.setStatus("failed");
        task.setStage("failed");
        task.setProgress("生成失败");
        task.setErrorMessage(exception == null || !isNotEmpty(exception.getMessage()) ? "建议生成失败" : exception.getMessage());
        task.setResultJson(null);
        task.setStreamDone(Boolean.TRUE);
        task.setLatestText(traceState.snapshot());
        task.setStreamTruncated(traceState.isTruncated());
        adviceTaskMapper.updateById(task);
    }

    private void flushTaskTrace(AdviceTaskEntity task, TaskTraceState traceState, boolean done) {
        boolean doneChanged = task.getStreamDone() == null || task.getStreamDone().booleanValue() != done;
        if (!traceState.shouldFlush(done) && !doneChanged) {
            return;
        }
        task.setLatestText(traceState.snapshot());
        task.setStreamTruncated(traceState.isTruncated());
        task.setStreamDone(Boolean.valueOf(done));
        if (traceState.hasDirty()) {
            traceState.markFlushed();
            task.setStreamSeq(Long.valueOf(traceState.getSeq()));
        } else if (task.getStreamSeq() == null) {
            task.setStreamSeq(Long.valueOf(traceState.getSeq()));
        }
        adviceTaskMapper.updateById(task);
    }

    private AdviceTaskStatusResponse toTaskStatusResponse(AdviceTaskEntity task) {
        AdviceTaskStatusResponse response = new AdviceTaskStatusResponse();
        response.setTaskId(task.getTaskId());
        response.setStatus(task.getStatus());
        response.setProgress(task.getProgress());
        response.setStage(task.getStage());
        response.setLatestText(task.getLatestText());
        response.setStreamSeq(task.getStreamSeq());
        response.setStreamDone(task.getStreamDone());
        response.setStreamTruncated(task.getStreamTruncated());
        response.setUpdatedAt(task.getUpdatedAt());
        response.setResult(readResult(task.getResultJson()));
        response.setError(task.getErrorMessage());
        return response;
    }

    private DailyAdviceResult readResult(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return objectMapper.readValue(value, DailyAdviceResult.class);
        } catch (Exception exception) {
            return null;
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize json", exception);
        }
    }

    private boolean isNotEmpty(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static final class TaskTraceState {
        private final StringBuilder buffer = new StringBuilder();
        private long seq;
        private boolean truncated;
        private long lastFlushAt;
        private int dirtyChars;
        private boolean dirty;

        private TaskTraceState(String initialText, Long initialSeq, Boolean initialTruncated) {
            if (initialText != null) {
                buffer.append(initialText);
            }
            this.seq = initialSeq == null ? 0L : initialSeq.longValue();
            this.truncated = initialTruncated != null && initialTruncated.booleanValue();
            this.lastFlushAt = 0L;
            this.dirtyChars = 0;
            this.dirty = false;
        }

        private void append(String textDelta) {
            if (textDelta == null || textDelta.isEmpty()) {
                return;
            }
            buffer.append(textDelta);
            if (buffer.length() > TASK_TRACE_MAX_CHARS) {
                buffer.delete(0, buffer.length() - TASK_TRACE_MAX_CHARS);
                truncated = true;
            }
            dirty = true;
            dirtyChars += textDelta.length();
        }

        private boolean hasDirty() {
            return dirty;
        }

        private boolean shouldFlush(boolean force) {
            if (!dirty) {
                return force;
            }
            long now = System.currentTimeMillis();
            return force || lastFlushAt == 0L || dirtyChars >= TASK_TRACE_FLUSH_MIN_CHARS || now - lastFlushAt >= TASK_TRACE_FLUSH_INTERVAL_MS;
        }

        private void markFlushed() {
            seq += 1L;
            dirty = false;
            dirtyChars = 0;
            lastFlushAt = System.currentTimeMillis();
        }

        private String snapshot() {
            return buffer.toString();
        }

        private long getSeq() {
            return seq;
        }

        private boolean isTruncated() {
            return truncated;
        }
    }
}
