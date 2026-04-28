package com.fundadvisor.sim.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundadvisor.common.exception.NotFoundException;
import com.fundadvisor.integration.llm.LlmService;
import com.fundadvisor.market.dto.SnapshotItem;
import com.fundadvisor.market.service.MarketSnapshotService;
import com.fundadvisor.news.dto.NewsResponse;
import com.fundadvisor.news.service.NewsService;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.sim.dto.SimDashboardResponse;
import com.fundadvisor.sim.dto.SimDecisionAction;
import com.fundadvisor.sim.dto.SimDecisionResult;
import com.fundadvisor.sim.dto.SimHoldingCompareItem;
import com.fundadvisor.sim.dto.SimInitResponse;
import com.fundadvisor.sim.dto.SimPerformancePoint;
import com.fundadvisor.sim.dto.SimRunConfirmRequest;
import com.fundadvisor.sim.dto.SimRunPreviewResponse;
import com.fundadvisor.sim.dto.SimRunStartResponse;
import com.fundadvisor.sim.dto.SimRunStatusResponse;
import com.fundadvisor.sim.dto.SimStageStats;
import com.fundadvisor.sim.dto.SimTradeResponse;
import com.fundadvisor.sim.dto.SimResetResponse;
import com.fundadvisor.sim.entity.SimAccountEntity;
import com.fundadvisor.sim.entity.SimPositionEntity;
import com.fundadvisor.sim.entity.SimRunEntity;
import com.fundadvisor.sim.entity.SimTradeEntity;
import com.fundadvisor.sim.mapper.SimAccountMapper;
import com.fundadvisor.sim.mapper.SimPositionMapper;
import com.fundadvisor.sim.mapper.SimRunMapper;
import com.fundadvisor.sim.mapper.SimTradeMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

@Service
public class SimService {
    private static final Logger log = LoggerFactory.getLogger(SimService.class);
    private static final double DEFAULT_PRINCIPAL = 10000d;
    private static final LocalTime RUN_TIME = LocalTime.of(13, 00);
    private static final long PREVIEW_TTL_MINUTES = 30L;
    private static final long DASHBOARD_CACHE_TTL_MS = 5000L;
    private static final double UNIT_TICK = 0.0001d;

    private final PositionMapper positionMapper;
    private final SimAccountMapper simAccountMapper;
    private final SimPositionMapper simPositionMapper;
    private final SimRunMapper simRunMapper;
    private final SimTradeMapper simTradeMapper;
    private final MarketSnapshotService marketSnapshotService;
    private final NewsService newsService;
    private final LlmService llmService;
    private final ObjectMapper objectMapper;
    private final Executor adviceExecutor;
    private final TransactionTemplate transactionTemplate;
    private final Map<String, PendingPreview> pendingPreviews = new ConcurrentHashMap<String, PendingPreview>();
    private final Map<Long, CachedDashboard> dashboardCache = new ConcurrentHashMap<Long, CachedDashboard>();

    public SimService(PositionMapper positionMapper,
                      SimAccountMapper simAccountMapper,
                      SimPositionMapper simPositionMapper,
                      SimRunMapper simRunMapper,
                      SimTradeMapper simTradeMapper,
                      MarketSnapshotService marketSnapshotService,
                      NewsService newsService,
                      LlmService llmService,
                      ObjectMapper objectMapper,
                      @Qualifier("adviceExecutor") Executor adviceExecutor,
                      TransactionTemplate transactionTemplate) {
        this.positionMapper = positionMapper;
        this.simAccountMapper = simAccountMapper;
        this.simPositionMapper = simPositionMapper;
        this.simRunMapper = simRunMapper;
        this.simTradeMapper = simTradeMapper;
        this.marketSnapshotService = marketSnapshotService;
        this.newsService = newsService;
        this.llmService = llmService;
        this.objectMapper = objectMapper;
        this.adviceExecutor = adviceExecutor;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional
    public SimInitResponse init(UserEntity user) {
        List<PositionEntity> realPositions = loadRealPositions(user);
        if (realPositions.isEmpty()) {
            throw new IllegalArgumentException("请先录入真实持仓后再初始化模拟盘");
        }
        SimAccountEntity existing = getAccount(user.getId());
        clearAccountData(existing, user.getId());

        double totalAmount = 0d;
        for (PositionEntity position : realPositions) {
            totalAmount += realPositionRecordedAmount(position);
        }
        if (totalAmount <= 0d) {
            throw new IllegalArgumentException("真实持仓金额无效，无法初始化模拟盘");
        }

        double initialPrincipal = DEFAULT_PRINCIPAL;

        SimAccountEntity account = new SimAccountEntity();
        account.setUserId(user.getId());
        account.setInitialPrincipal(initialPrincipal);
        account.setCashBalance(0d);
        account.setStatus("active");
        account.setSourcePositionSnapshotJson(writeJson(realPositions));
        simAccountMapper.insert(account);

        double allocated = 0d;
        int positionCount = 0;
        for (PositionEntity real : realPositions) {
            double realAmount = realPositionRecordedAmount(real);
            if (realAmount <= 0d) {
                continue;
            }
            double targetAmount = realAmount;
            double targetUnits = valueOrZero(real.getUnits());
            if (totalAmount > DEFAULT_PRINCIPAL) {
                double scale = DEFAULT_PRINCIPAL / totalAmount;
                targetAmount = round2(realAmount * scale);
                targetUnits = round4(targetUnits * scale);
            }
            if (targetAmount <= 0d && targetUnits <= 0d) {
                continue;
            }
            SimPositionEntity sim = new SimPositionEntity();
            sim.setAccountId(account.getId());
            sim.setAssetType(real.getAssetType());
            sim.setMarket(real.getMarket());
            sim.setCode(real.getCode());
            sim.setName(real.getName());
            sim.setCurrency(real.getCurrency());
            sim.setAvgCost(real.getAvgCost());
            sim.setUnits(targetUnits);
            sim.setAmount(targetAmount > 0d ? targetAmount : round2(targetUnits * valueOrZero(real.getAvgCost())));
            sim.setLastBuyDate(real.getLastBuyDate());
            simPositionMapper.insert(sim);
            allocated += valueOrZero(sim.getAmount());
            positionCount++;
        }
        // 账户总资产固定为 DEFAULT_PRINCIPAL（本金）：
        // - 若真实持仓总额超过上限，则按比例缩放持仓，总资产不超过上限；
        // - 若真实持仓总额低于上限，则完整镜像真实持仓，其余部分作为可用现金。
        // - 本金始终为 DEFAULT_PRINCIPAL，ROI 基于此计算。
        account.setCashBalance(round2(Math.max(0d, DEFAULT_PRINCIPAL - allocated)));
        account.setStartingAsset(round2(account.getCashBalance() + totalMarketValue(loadSimPositions(account.getId()))));
        simAccountMapper.updateById(account);
        evictDashboardCache(account.getId());

        SimInitResponse response = new SimInitResponse();
        response.setStatus("initialized");
        response.setAccountId(account.getId());
        response.setInitialPrincipal(account.getInitialPrincipal());
        response.setCashBalance(account.getCashBalance());
        response.setPositionCount(positionCount);
        return response;
    }

    public SimRunPreviewResponse startRun(UserEntity user) {
        SimAccountEntity account = requireAccount(user.getId());
        // Settle any due trades first so the preview reflects the correct effective holdings.
        settleDueTrades(account, currentDate());
        account = requireAccount(user.getId());
        validateRunTime();
        cleanupExpiredPreviews();
        RunContext context = prepareRunContext(account);
        SimDecisionResult result = buildDecisionResult(account, context.snapshots, context.news);
        String previewId = UUID.randomUUID().toString();
        PendingPreview preview = new PendingPreview();
        preview.previewId = previewId;
        preview.userId = user.getId();
        preview.accountId = account.getId();
        preview.createdAt = LocalDateTime.now();
        preview.expiresAt = preview.createdAt.plusMinutes(PREVIEW_TTL_MINUTES);
        preview.startingAsset = context.startingAsset;
        preview.cashBalance = account.getCashBalance();
        preview.marketValue = context.marketValue;
        preview.resultJson = writeJson(result);
        preview.inputJson = writeJson(context.input);
        pendingPreviews.put(previewId, preview);

        SimRunPreviewResponse response = new SimRunPreviewResponse();
        response.setStatus("preview_ready");
        response.setPreviewId(previewId);
        response.setGeneratedAt(result.getGeneratedAt() == null ? preview.createdAt : result.getGeneratedAt());
        response.setCashBalance(account.getCashBalance());
        response.setMarketValue(context.marketValue);
        response.setStartingAsset(context.startingAsset);
        response.setResult(result);
        return response;
    }

    public SimRunStartResponse confirmRun(UserEntity user, SimRunConfirmRequest request) {
        SimAccountEntity account = requireAccount(user.getId());
        validateRunTime();
        cleanupExpiredPreviews();
        LocalDate today = currentDate();
        if (today.equals(account.getLastRunDate())) {
            throw new IllegalArgumentException("今天已经执行过 AI 模拟操盘");
        }
        String previewId = request == null ? null : trim(request.getPreviewId());
        if (previewId == null) {
            throw new IllegalArgumentException("缺少 previewId");
        }
        PendingPreview preview = pendingPreviews.get(previewId);
        if (preview == null || !user.getId().equals(preview.userId) || !account.getId().equals(preview.accountId)) {
            throw new IllegalArgumentException("预览已失效，请重新生成");
        }
        if (preview.consumed) {
            throw new IllegalArgumentException("该预览已执行，请重新生成");
        }
        if (preview.expiresAt != null && preview.expiresAt.isBefore(LocalDateTime.now())) {
            pendingPreviews.remove(previewId);
            throw new IllegalArgumentException("预览已过期，请重新生成");
        }

        preview.consumed = true;
        SimRunEntity run = new SimRunEntity();
        run.setAccountId(account.getId());
        run.setUserId(user.getId());
        run.setRunDate(today);
        run.setStatus("pending");
        run.setProgress("任务已加入队列");
        run.setInputSnapshotJson(preview.inputJson == null ? "{}" : preview.inputJson);
        run.setStartingAsset(preview.startingAsset);
        simRunMapper.insert(run);

        final Long runId = run.getId();
        final String finalPreviewId = previewId;
        adviceExecutor.execute(new Runnable() {
            @Override
            public void run() {
                runTask(runId, finalPreviewId);
            }
        });

        SimRunStartResponse response = new SimRunStartResponse();
        response.setStatus("started");
        response.setRunId(runId);
        return response;
    }

    @Transactional
    public SimResetResponse reset(UserEntity user) {
        SimAccountEntity existing = getAccount(user.getId());
        clearAccountData(existing, user.getId());

        SimResetResponse response = new SimResetResponse();
        response.setStatus("reset");
        response.setCleared(existing != null);
        if (existing != null) {
            evictDashboardCache(existing.getId());
        }
        return response;
    }

    public SimRunStatusResponse getRun(UserEntity user, Long runId) {
        SimRunEntity run = simRunMapper.selectOne(new LambdaQueryWrapper<SimRunEntity>()
                .eq(SimRunEntity::getId, runId)
                .eq(SimRunEntity::getUserId, user.getId())
                .last("limit 1"));
        if (run == null) {
            throw new NotFoundException("Sim run not found");
        }
        return toRunResponse(run);
    }

    public SimDashboardResponse getDashboard(UserEntity user) {
        SimAccountEntity account = requireAccount(user.getId());
        int settled = settleDueTrades(account, currentDate());
        if (settled > 0) {
            evictDashboardCache(account.getId());
            // Reload account to get the cash balance updated by settlement.
            account = requireAccount(user.getId());
        }
        CachedDashboard cached = readDashboardCache(account.getId());
        if (cached != null) {
            return cached.response;
        }
        SimDashboardResponse response = new SimDashboardResponse();
        // Note: account cash/positions reflect only EFFECTIVE holdings; PENDING trades show in trade list.
        response.setInitialPrincipal(account.getInitialPrincipal());
        response.setStartingAsset(account.getStartingAsset());
        response.setCashBalance(account.getCashBalance());

        List<SimRunEntity> runs = simRunMapper.selectList(new LambdaQueryWrapper<SimRunEntity>()
                .eq(SimRunEntity::getAccountId, account.getId())
                .eq(SimRunEntity::getStatus, "completed")
                .orderByAsc(SimRunEntity::getRunDate));
        SimRunEntity latestRun = simRunMapper.selectOne(new LambdaQueryWrapper<SimRunEntity>()
                .eq(SimRunEntity::getAccountId, account.getId())
                .orderByDesc(SimRunEntity::getCreatedAt)
                .last("limit 1"));
        for (SimRunEntity run : runs) {
            SimPerformancePoint point = new SimPerformancePoint();
            point.setLabel(run.getRunDate() == null ? "-" : run.getRunDate().toString());
            point.setAsset(valueOrZero(run.getEndingAsset()));
            response.getPerformance().add(point);
        }

        List<SimTradeEntity> trades = simTradeMapper.selectList(new LambdaQueryWrapper<SimTradeEntity>()
                .eq(SimTradeEntity::getAccountId, account.getId())
                .orderByDesc(SimTradeEntity::getTradeDate)
                .orderByDesc(SimTradeEntity::getCreatedAt)
                .last("limit 50"));
        for (SimTradeEntity trade : trades) {
            response.getTrades().add(toTradeResponse(trade));
        }

        List<PositionEntity> realPositions = loadRealPositions(user);
        List<SimPositionEntity> simPositions = loadSimPositions(account.getId());
        Map<String, SimPositionEntity> simByCode = new LinkedHashMap<String, SimPositionEntity>();
        for (SimPositionEntity sim : simPositions) {
            simByCode.put(normalizeCode(sim.getCode()), sim);
        }

        // Compute market value directly from settled sim positions to ensure consistency
        // with the already-settled cashBalance. Using snapshots here could return stale data
        // from the 20-second snapshot cache, creating a mismatch between cash and market value.
        double positionCostBasis = 0d;
        double totalMarketValue = 0d;
        Map<String, Double> simMarketValueByCode = new LinkedHashMap<String, Double>();
        for (SimPositionEntity sim : simPositions) {
            double simMv = computeSimPositionMarketValue(sim);
            simMarketValueByCode.put(normalizeCode(sim.getCode()), simMv);
            totalMarketValue += simMv;
            positionCostBasis += valueOrZero(sim.getAmount());
        }

        for (PositionEntity real : realPositions) {
            SimHoldingCompareItem item = new SimHoldingCompareItem();
            item.setCode(real.getCode());
            item.setName(real.getName());
            item.setRealAmount(real.getAmount());
            item.setRealUnits(real.getUnits());
            SimPositionEntity sim = simByCode.remove(normalizeCode(real.getCode()));
            if (sim != null) {
                item.setSimAmount(valueOrZero(simMarketValueByCode.get(normalizeCode(sim.getCode()))));
                item.setSimUnits(sim.getUnits());
            }
            response.getHoldingCompare().add(item);
        }
        for (SimPositionEntity leftover : simByCode.values()) {
            SimHoldingCompareItem item = new SimHoldingCompareItem();
            item.setCode(leftover.getCode());
            item.setName(leftover.getName());
            item.setSimAmount(valueOrZero(simMarketValueByCode.get(normalizeCode(leftover.getCode()))));
            item.setSimUnits(leftover.getUnits());
            response.getHoldingCompare().add(item);
        }

        response.setMarketValue(round2(totalMarketValue));
        response.setLatestAsset(round2(response.getCashBalance() + valueOrZero(response.getMarketValue())));
        if (response.getStartingAsset() == null || response.getStartingAsset() <= 0d) {
            response.setStartingAsset(response.getLatestAsset());
        }
        double initialPrincipal = valueOrZero(response.getInitialPrincipal());
        // holdingProfit: position-level P&L = market value - position cost basis
        double holdingProfit = round2(valueOrZero(response.getMarketValue()) - positionCostBasis);
        response.setHoldingProfit(holdingProfit);
        double positionCostForReturn = positionCostBasis > 0d ? positionCostBasis : initialPrincipal;
        response.setHoldingReturnPct(positionCostForReturn <= 0d ? 0d : round2(holdingProfit * 100d / positionCostForReturn));
        // accountProfit: total account P&L = latest asset - starting asset
        double accountProfit = round2(valueOrZero(response.getLatestAsset()) - valueOrZero(response.getStartingAsset()));
        response.setAccountProfit(accountProfit);
        response.setAccountReturnPct(initialPrincipal <= 0d ? 0d : round2(accountProfit * 100d / initialPrincipal));
        response.setStageStats(buildStageStats(valueOrZero(response.getStartingAsset()), runs));
        response.setLatestRun(latestRun == null ? null : toRunResponse(latestRun));
        cacheDashboard(account.getId(), response);
        return response;
    }

    private CachedDashboard readDashboardCache(Long accountId) {
        if (accountId == null) {
            return null;
        }
        CachedDashboard cached = dashboardCache.get(accountId);
        if (cached == null) {
            return null;
        }
        if (cached.expiresAt < System.currentTimeMillis()) {
            dashboardCache.remove(accountId);
            return null;
        }
        return cached;
    }

    private void cacheDashboard(Long accountId, SimDashboardResponse response) {
        if (accountId == null || response == null) {
            return;
        }
        dashboardCache.put(accountId, new CachedDashboard(response, System.currentTimeMillis() + DASHBOARD_CACHE_TTL_MS));
    }

    private void evictDashboardCache(Long accountId) {
        if (accountId != null) {
            dashboardCache.remove(accountId);
        }
    }

    private void runTask(Long runId, String previewId) {
        SimRunEntity run = simRunMapper.selectById(runId);
        if (run == null) {
            pendingPreviews.remove(previewId);
            return;
        }
        PendingPreview preview = pendingPreviews.get(previewId);
        if (preview == null) {
            run.setStatus("failed");
            run.setProgress("执行失败");
            run.setErrorMessage("预览已失效，请重新生成");
            simRunMapper.updateById(run);
            return;
        }
        try {
            updateRun(run, "running", "加载待执行预览...");
            SimAccountEntity account = requireAccount(run.getUserId());
            // T+1: settle any due trades first so execution is based on up-to-date effective holdings.
            int settled = settleDueTrades(account, currentDate());
            if (settled > 0) {
                evictDashboardCache(account.getId());
            }
            SimDecisionResult result = objectMapper.readValue(preview.resultJson, SimDecisionResult.class);
            RunContext context = prepareRunContext(account);
            run.setInputSnapshotJson(preview.inputJson == null ? writeJson(context.input) : preview.inputJson);
            run.setStartingAsset(context.startingAsset);
            simRunMapper.updateById(run);

            updateRun(run, "running", "执行模拟交易...");
            result = executeDecision(account, run, result, context.snapshots);

            // T+1: run execution only records pending trades; positions/cash are unchanged until settlement.
            // Keep run metrics aligned with the current effective holdings (same as start).
            List<SimPositionEntity> updatedPositions = loadSimPositions(account.getId());
            double marketValue = totalMarketValue(updatedPositions);
            run.setStatus("completed");
            run.setProgress("已提交交易，待次日生效");
            run.setMarketValue(round2(marketValue));
            run.setCashBalance(account.getCashBalance());
            run.setEndingAsset(round2(account.getCashBalance() + marketValue));
            run.setResultJson(writeJson(result));
            simRunMapper.updateById(run);
            // Note: pending trades will be settled on/after effective_date; dashboard will update then.
            evictDashboardCache(account.getId());

            account.setLastRunDate(run.getRunDate());
            simAccountMapper.updateById(account);
            evictDashboardCache(account.getId());
        } catch (Exception e) {
            log.error("Sim run execution failed: previewId={}, runId={}", previewId, run.getId(), e);
            run.setStatus("failed");
            run.setProgress("执行失败");
            run.setErrorMessage(e.getMessage());
            simRunMapper.updateById(run);
        } finally {
            pendingPreviews.remove(previewId);
        }
    }

    private SimDecisionResult buildDecisionResult(SimAccountEntity account,
                                                  List<SnapshotItem> snapshots,
                                                  NewsResponse news) {
        SimDecisionResult fallback = buildRuleDecision(snapshots);
        try {
            String prompt = buildPrompt(account, snapshots, news);
            Map<String, Object> raw = llmService.generateJson(prompt, new LlmService.LlmStreamListener() {
                @Override
                public void onVisibleText(String textDelta) {
                    // Sim preview does not expose incremental text, but passing a listener keeps
                    // OpenAI-compatible providers on the streaming path, which is more stable.
                }

                @Override
                public void onRetry(int attempt, int maxAttempts, String message) {
                    log.info("Retrying sim LLM decision generation: attempt={}/{}, message={}",
                            attempt,
                            maxAttempts,
                            safeMessage(message));
                }
            });
            return mergeDecision(parseDecision(raw), fallback);
        } catch (Exception ex) {
            log.warn("LLM decision generation failed, falling back to rules", ex);
            fallback.setProvider("rules");
            fallback.setProviderDetail("模型调用失败，已切换到规则决策：" + safeMessage(ex));
            return fallback;
        }
    }

    private SimDecisionResult buildRuleDecision(List<SnapshotItem> snapshots) {
        SimDecisionResult result = new SimDecisionResult();
        List<SimDecisionAction> actions = new ArrayList<SimDecisionAction>();
        double totalAmount = 0d;
        for (SnapshotItem snapshot : snapshots) {
            totalAmount += valueOrZero(snapshot.getPositionAmount());
        }
        List<SnapshotItem> sorted = new ArrayList<SnapshotItem>(snapshots);
        Collections.sort(sorted, new Comparator<SnapshotItem>() {
            @Override
            public int compare(SnapshotItem left, SnapshotItem right) {
                return Double.compare(score(right), score(left));
            }
        });
        int priority = 1;
        for (SnapshotItem snapshot : sorted) {
            SimDecisionAction action = new SimDecisionAction();
            action.setCode(snapshot.getCode());
            action.setName(snapshot.getName());
            action.setAssetType(snapshot.getAssetType());
            action.setMarket(snapshot.getMarket());
            action.setPriority(priority++);
            double amount = valueOrZero(snapshot.getPositionAmount());
            double weight = totalAmount <= 0d ? 0d : amount / totalAmount;
            if (!Boolean.TRUE.equals(snapshot.getPricingUsableForTrade())) {
                action.setAction("HOLD");
                action.setAmount(0d);
                action.setReason(buildPricingUnavailableReason(snapshot));
            } else if (snapshot.getDayChangePct() != null && snapshot.getDayChangePct() <= -1.5d) {
                action.setAction("BUY");
                action.setAmount(round2(Math.max(300d, amount * 0.12d)));
                action.setReason("回撤后尝试小幅加仓，观察修复力度");
            } else if (snapshot.getPositionReturnPct() != null && snapshot.getPositionReturnPct() >= 10d) {
                action.setAction("SELL");
                action.setAmount(round2(Math.max(300d, amount * 0.18d)));
                action.setReason("已有一定浮盈，先锁定部分收益");
            } else if (weight >= 0.28d) {
                action.setAction("SELL");
                action.setAmount(round2(Math.max(300d, amount * 0.10d)));
                action.setReason("单一标的仓位偏高，适当降低集中度");
            } else {
                action.setAction("HOLD");
                action.setAmount(0d);
                action.setReason("暂不操作，继续观察趋势与数据质量");
            }
            actions.add(action);
        }
        result.setActions(actions);
        result.setPortfolioView("规则引擎根据当前持仓盈亏、单日波动与集中度生成模拟动作。");
        result.setRiskWarning("AI 模拟盘仅供长期观察，不构成投资建议。短期波动较大时优先控制仓位。 ");
        result.getDecisionBasis().add("优先处理浮盈保护、回撤修复和集中度问题。");
        result.getDataQualityNotes().add("若行情快照缺失，则动作会偏保守。 ");
        result.setGeneratedAt(LocalDateTime.now());
        result.setProvider("rules");
        result.setProviderDetail("根据持仓快照生成简化模拟动作。 ");
        return result;
    }

    public SimDecisionResult executeDecision(final SimAccountEntity account,
                                             final SimRunEntity run,
                                             final SimDecisionResult result,
                                             final List<SnapshotItem> snapshots) {
        SimDecisionResult executed = transactionTemplate.execute(new TransactionCallback<SimDecisionResult>() {
            @Override
            public SimDecisionResult doInTransaction(org.springframework.transaction.TransactionStatus status) {
                Map<String, SnapshotItem> snapshotByCode = new LinkedHashMap<String, SnapshotItem>();
                for (SnapshotItem snapshot : snapshots) {
                    snapshotByCode.put(normalizeCode(snapshot.getCode()), snapshot);
                }
                Map<String, SimPositionEntity> positionByCode = new LinkedHashMap<String, SimPositionEntity>();
                Map<String, Double> virtualUnitsByCode = new LinkedHashMap<String, Double>();
                // Track original (pre-run) units separately so same-run BUYs cannot be sold in the same run.
                Map<String, Double> originalUnitsByCode = new LinkedHashMap<String, Double>();
                for (SimPositionEntity position : loadSimPositions(account.getId())) {
                    String code = normalizeCode(position.getCode());
                    positionByCode.put(code, position);
                    virtualUnitsByCode.put(code, valueOrZero(position.getUnits()));
                    originalUnitsByCode.put(code, valueOrZero(position.getUnits()));
                }
                double virtualCashBalance = valueOrZero(account.getCashBalance());

                for (SimDecisionAction action : result.getActions()) {
                    String normalizedAction = normalizeDecisionAction(action.getAction());
                    action.setAction(normalizedAction);
                    if ("HOLD".equals(normalizedAction)) {
                        action.setStatus("skipped");
                        action.setExecutedAmount(0d);
                        action.setExecutedUnits(0d);
                        continue;
                    }
                    double requestedAmount = valueOrZero(action.getAmount());
                    if (requestedAmount <= 0d) {
                        action.setStatus("skipped");
                        action.setExecutedAmount(0d);
                        action.setExecutedUnits(0d);
                        continue;
                    }
                    SnapshotItem snapshot = snapshotByCode.get(normalizeCode(action.getCode()));
                    boolean pricingUsable = snapshot != null && Boolean.TRUE.equals(snapshot.getPricingUsableForTrade());
                    double price = snapshot == null || snapshot.getLatestPriceOrNav() == null || snapshot.getLatestPriceOrNav() <= 0d
                            ? 0d : snapshot.getLatestPriceOrNav();
                    if (!pricingUsable) {
                        action.setStatus("skipped");
                        action.setReason(appendReason(action.getReason(), buildPricingUnavailableReason(snapshot)));
                        action.setExecutedAmount(0d);
                        action.setExecutedUnits(0d);
                        continue;
                    }
                    if (price <= 0d) {
                        action.setStatus("skipped");
                        action.setReason(appendReason(action.getReason(), "当前未获取到可用价格，无法执行模拟交易。"));
                        action.setExecutedAmount(0d);
                        action.setExecutedUnits(0d);
                        continue;
                    }

                    String normalizedCode = normalizeCode(action.getCode());
                    SimPositionEntity position = positionByCode.get(normalizedCode);

                    // T+1: executeDecision only records PENDING trades.
                    // It must NOT mutate sim positions or cash balances on the same day.
                    if ("BUY".equals(normalizedAction)) {
                        double spendLimit = Math.min(requestedAmount, virtualCashBalance);
                        if (spendLimit <= 0d) {
                            action.setStatus("rejected");
                            action.setExecutedAmount(0d);
                            action.setExecutedUnits(0d);
                            continue;
                        }
                        double units = floor4(spendLimit / price);
                        double spend = round2(units * price);
                        int safety = 0;
                        while (units > 0d && spend > spendLimit && safety++ < 10) {
                            units = floor4(units - UNIT_TICK);
                            spend = round2(units * price);
                        }
                        if (units <= 0d) {
                            action.setStatus("rejected");
                            action.setExecutedAmount(0d);
                            action.setExecutedUnits(0d);
                            continue;
                        }
                        if (spend <= 0d || spend > spendLimit) {
                            action.setStatus("rejected");
                            action.setExecutedAmount(0d);
                            action.setExecutedUnits(0d);
                            continue;
                        }
                        if (position == null) {
                            // no effective position yet; still allow creating a pending trade shell
                            position = new SimPositionEntity();
                            position.setAccountId(account.getId());
                            position.setAssetType(snapshot == null ? action.getAssetType() : snapshot.getAssetType());
                            position.setMarket(snapshot == null ? action.getMarket() : snapshot.getMarket());
                            position.setCode(action.getCode());
                            position.setName(snapshot == null ? action.getName() : snapshot.getName());
                            position.setCurrency(snapshot == null || snapshot.getCurrency() == null ? currencyForMarket(action.getMarket()) : snapshot.getCurrency());
                            position.setUnits(0d);
                            position.setAvgCost(0d);
                            position.setAmount(0d);
                            positionByCode.put(normalizedCode, position);
                            virtualUnitsByCode.put(normalizedCode, 0d);
                            originalUnitsByCode.put(normalizedCode, 0d);
                        }
                        saveTrade(account, run, position, normalizedAction, units, price, spend, action.getReason());
                        virtualCashBalance = round2(virtualCashBalance - spend);
                        virtualUnitsByCode.put(normalizedCode, round4(valueOrZero(virtualUnitsByCode.get(normalizedCode)) + units));
                        action.setExecutedAmount(spend);
                        action.setExecutedUnits(units);
                    } else {
                        // Use originalUnitsByCode (pre-run effective units) for SELL checks,
                        // so same-run BUYs cannot be sold in the same run (T+1 safety).
                        double effectiveUnits = valueOrZero(originalUnitsByCode.get(normalizedCode));
                        if (position == null || effectiveUnits <= 0d) {
                            action.setStatus("rejected");
                            action.setExecutedAmount(0d);
                            action.setExecutedUnits(0d);
                            continue;
                        }
                        double maxAmount = round2(effectiveUnits * price);
                        double sellAmount = "CLOSE".equals(normalizedAction) ? maxAmount : Math.min(requestedAmount, maxAmount);
                        if (sellAmount <= 0d) {
                            action.setStatus("rejected");
                            action.setExecutedAmount(0d);
                            action.setExecutedUnits(0d);
                            continue;
                        }
                        double sellUnits = "CLOSE".equals(normalizedAction)
                                ? effectiveUnits
                                : floor4(Math.min(effectiveUnits, sellAmount / price));
                        if (sellUnits <= 0d) {
                            action.setStatus("rejected");
                            action.setExecutedAmount(0d);
                            action.setExecutedUnits(0d);
                            continue;
                        }
                        double actualAmount = round2(sellUnits * price);
                        int safety = 0;
                        while (sellUnits > 0d && actualAmount > sellAmount && safety++ < 10) {
                            sellUnits = floor4(sellUnits - UNIT_TICK);
                            actualAmount = round2(sellUnits * price);
                        }
                        if (sellUnits <= 0d || actualAmount <= 0d || actualAmount > sellAmount) {
                            action.setStatus("rejected");
                            action.setExecutedAmount(0d);
                            action.setExecutedUnits(0d);
                            continue;
                        }
                        double remainingUnits = round4(Math.max(0d, effectiveUnits - sellUnits));
                        saveTrade(account, run, position, remainingUnits <= 0d ? "CLOSE" : normalizedAction, sellUnits, price, actualAmount, action.getReason());
                        virtualCashBalance = round2(virtualCashBalance + actualAmount);
                        virtualUnitsByCode.put(normalizedCode, remainingUnits);
                        originalUnitsByCode.put(normalizedCode, remainingUnits);
                        action.setExecutedAmount(actualAmount);
                        action.setExecutedUnits(sellUnits);
                    }
                    action.setReason(appendReason(action.getReason(), "已提交，T+1 生效"));
                    action.setStatus("submitted");
                    action.setExecutedUnits(action.getExecutedUnits() == null ? 0d : action.getExecutedUnits());
                    action.setExecutedAmount(action.getExecutedAmount() == null ? 0d : action.getExecutedAmount());
                }
                return result;
            }
        });
        return executed == null ? result : executed;
    }

    @Transactional
    public int settleDueTrades(SimAccountEntity account, LocalDate settleDate) {
        if (account == null || account.getId() == null) {
            return 0;
        }
        LocalDate date = settleDate == null ? currentDate() : settleDate;
        List<SimTradeEntity> dueTrades = simTradeMapper.selectList(new LambdaQueryWrapper<SimTradeEntity>()
                .eq(SimTradeEntity::getAccountId, account.getId())
                .eq(SimTradeEntity::getStatus, "PENDING")
                .le(SimTradeEntity::getEffectiveDate, date)
                .orderByAsc(SimTradeEntity::getEffectiveDate)
                .orderByAsc(SimTradeEntity::getCreatedAt));
        int settled = 0;
        for (SimTradeEntity trade : dueTrades) {
            if (trade == null || trade.getId() == null) {
                continue;
            }
            String normalizedAction = normalizeDecisionAction(trade.getAction());
            double tradeUnits = valueOrZero(trade.getUnits());
            double tradePrice = valueOrZero(trade.getPrice());
            double tradeAmount = valueOrZero(trade.getAmount());

            SimPositionEntity position = simPositionMapper.selectOne(new LambdaQueryWrapper<SimPositionEntity>()
                    .eq(SimPositionEntity::getAccountId, account.getId())
                    .eq(SimPositionEntity::getCode, trade.getCode())
                    .last("limit 1"));
            if (position == null) {
                position = new SimPositionEntity();
                position.setAccountId(account.getId());
                position.setAssetType(trade.getAssetType());
                position.setMarket(trade.getMarket());
                position.setCode(trade.getCode());
                position.setName(trade.getName());
                position.setCurrency(trade.getCurrency());
                position.setUnits(0d);
                position.setAvgCost(0d);
                position.setAmount(0d);
                simPositionMapper.insert(position);
            }

            if ("BUY".equals(normalizedAction)) {
                double oldUnits = valueOrZero(position.getUnits());
                double oldCost = valueOrZero(position.getAvgCost());
                double newUnits = oldUnits + tradeUnits;
                double newAvgCost = newUnits <= 0d ? 0d : round4(((oldUnits * oldCost) + tradeAmount) / newUnits);
                position.setUnits(newUnits);
                position.setAvgCost(newAvgCost);
                position.setAmount(round2(newUnits * newAvgCost));
                position.setLastBuyDate(trade.getEffectiveDate());
                simPositionMapper.updateById(position);

                account.setCashBalance(round2(valueOrZero(account.getCashBalance()) - tradeAmount));
                simAccountMapper.updateById(account);
            } else if ("SELL".equals(normalizedAction) || "CLOSE".equals(normalizedAction)) {
                double oldUnits = valueOrZero(position.getUnits());
                double remaining = round4(Math.max(0d, oldUnits - tradeUnits));
                position.setUnits(remaining);
                if (remaining <= 0d) {
                    position.setAmount(0d);
                    position.setAvgCost(0d);
                } else {
                    position.setAmount(round2(remaining * valueOrZero(position.getAvgCost())));
                }
                simPositionMapper.updateById(position);

                account.setCashBalance(round2(valueOrZero(account.getCashBalance()) + tradeAmount));
                simAccountMapper.updateById(account);
            }

            trade.setStatus("EFFECTIVE");
            simTradeMapper.updateById(trade);
            settled++;
        }
        return settled;
    }

    private void saveTrade(SimAccountEntity account,
                           SimRunEntity run,
                           SimPositionEntity position,
                           String action,
                           double units,
                           double price,
                           double amount,
                           String reason) {
        // T+1: only record trade as PENDING, do NOT mutate sim positions/cash immediately
        if (account == null || account.getId() == null || run == null || run.getId() == null || position == null) {
            return;
        }
        if ("HOLD".equals(normalizeDecisionAction(action))) {
            return;
        }
        SimTradeEntity trade = new SimTradeEntity();
        trade.setAccountId(account.getId());
        trade.setRunId(run.getId());
        trade.setAction(action);
        trade.setAssetType(position.getAssetType());
        trade.setMarket(position.getMarket());
        trade.setCode(position.getCode());
        trade.setName(position.getName());
        trade.setCurrency(position.getCurrency());
        trade.setUnits(round4(units));
        trade.setPrice(round4(price));
        trade.setAmount(round2(amount));
        trade.setTradeDate(run.getRunDate());
        trade.setEffectiveDate(run.getRunDate() == null ? currentDate().plusDays(1) : run.getRunDate().plusDays(1));
        trade.setStatus("PENDING");
        trade.setReason(trim(reason));
        simTradeMapper.insert(trade);
    }

    private Map<String, Object> buildRunInput(SimAccountEntity account,
                                              List<SnapshotItem> snapshots,
                                              NewsResponse news) {
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("generated_at", LocalDateTime.now());
        payload.put("initial_principal", account.getInitialPrincipal());
        payload.put("cash_balance", account.getCashBalance());
        payload.put("snapshots", snapshots);
        payload.put("news", news);
        return payload;
    }

    private RunContext prepareRunContext(SimAccountEntity account) {
        List<SimPositionEntity> simPositions = loadSimPositions(account.getId());
        List<PositionEntity> fakePositions = toPositionEntities(account, simPositions);
        List<SnapshotItem> snapshots = new ArrayList<SnapshotItem>();
        for (PositionEntity position : fakePositions) {
            snapshots.add(marketSnapshotService.buildSnapshotForPosition(position));
        }
        NewsResponse news = newsService.buildNewsResponse(fakePositions);
        RunContext context = new RunContext();
        context.snapshots = snapshots;
        context.news = news;
        context.marketValue = round2(totalMarketValueFromSnapshots(snapshots));
        context.startingAsset = round2(valueOrZero(account.getCashBalance()) + context.marketValue);
        context.input = buildRunInput(account, snapshots, news);
        return context;
    }

    private void validateRunTime() {
        if (currentTime().isBefore(RUN_TIME)) {
            throw new IllegalArgumentException("请在 14:00 后再触发 AI 模拟操盘");
        }
    }

    private void cleanupExpiredPreviews() {
        LocalDateTime now = LocalDateTime.now();
        List<String> expiredIds = new ArrayList<String>();
        for (Map.Entry<String, PendingPreview> entry : pendingPreviews.entrySet()) {
            PendingPreview preview = entry.getValue();
            if (preview == null || preview.expiresAt == null || preview.expiresAt.isBefore(now)) {
                expiredIds.add(entry.getKey());
            }
        }
        for (String previewId : expiredIds) {
            pendingPreviews.remove(previewId);
        }
    }

    private String buildPrompt(SimAccountEntity account,
                               List<SnapshotItem> snapshots,
                               NewsResponse news) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一个偏短线、节奏感强的基金与 ETF 模拟操盘助手，用于帮助用户在 AI 模拟盘中进行 T+1 模拟交易。请基于当前模拟账户持仓、新闻和市场快照，输出今日可执行的 JSON 决策。\n\n");
        sb.append("整体目标：在控制极端风险的前提下，积极利用短线波动做高抛低吸，敢于在合理区间加减仓，提高资金使用效率，而不是长期空仓观望。\n\n");

        sb.append("硬性约束：\n");
        sb.append("1. 只输出 JSON，不要输出任何解释性文字或 markdown。\n");
        sb.append("2. 顶层必须包含 actions, portfolio_view, risk_warning, decision_basis, data_quality_notes 这五个字段。\n");
        sb.append("3. actions 必须是数组；每项必须包含 code, name, asset_type, market, action, amount, reason, priority。\n");
        sb.append("4. action 只能是 BUY、SELL、CLOSE、HOLD 之一（大写字符串）。\n");
        sb.append("5. amount 必须是 JSON 数字，表示本次建议买卖金额（以标的币种计价，如 CNY 或 USD），不要带单位、百分号或其他文字，也不要返回份额。\n");
        sb.append("6. portfolio_view、risk_warning 必须是简短中文字符串，概括本次模拟操盘的整体思路和风险提示。\n");
        sb.append("7. decision_basis 和 data_quality_notes 必须是字符串数组，每个元素是一句简短中文说明。\n");
        sb.append("8. 所有 code 必须来自输入 snapshots 数组中的标的，不要发明新的代码或名称。\n");
        sb.append("9. 对于 snapshots 中权重较高的持仓（例如单一标的权重 ≥ 10%），最好输出一条对应动作；权重较低或信号不明确的持仓可以给出 HOLD 动作，避免过度交易。\n");
        sb.append("10. 如果行情价格不可用于交易（例如 pricing_usable_for_trade=false，或只有上一净值 / 估算净值且无法当日成交），应优先选择 HOLD，并在 reason 和 data_quality_notes 中说明原因。\n");
        sb.append("11. 如果对某个标的没有足够把握，宁可给出 HOLD 或较小金额的 BUY/SELL，而不是给出激进的大额交易。\n");
        sb.append("12. 若输入数据明显不完整（例如大量快照缺少 day_change_pct、position_amount 或 latest_price_or_nav），应整体收敛交易强度，大部分标的使用 HOLD，并在 data_quality_notes 中写明‘数据不完整，本次模拟动作仅供参考’。\n");
        sb.append("13. 同一 code 最多输出一条动作记录，priority 可以按重要性或执行优先级从 1 开始依次递增。\n");
        sb.append("14. BUY 金额总和通常可以在 cash_balance 的 60%-100% 区间内灵活使用，SELL/CLOSE 金额不应超过对应持仓当前市值。\n");
        sb.append("15. 对于你打算新建仓位的中国标的（market=CN），标的必须是普通公募基金，asset_type 必须为 cn_fund，且可以在支付宝等场外渠道直接购买；严禁使用中国 ETF、LOF、场内基金或任何需要证券账户才能买入的品种作为新建仓对象。\n\n");

        sb.append("决策建议（非硬性规则）：\n");
        sb.append("- 总体风格：偏短线、注重节奏，尽量在有明确短线信号的标的上给出可执行动作，而不是全部 HOLD。\n");
        sb.append("- 若单日跌幅明显（例如 day_change_pct ≤ -1.5%），且中短期收益尚可或仍在上升通道，可以考虑相对积极的 BUY（如现有仓位金额的 15%-30%，或给出一个不小于几百元的金额），用于博弈反弹和加速修复。\n");
        sb.append("- 若持仓已有一定浮盈（例如 position_return_pct ≥ 8%-10%），且近期出现放量上涨或连续上攻，可以建议分批 SELL 锁定收益（例如每次卖出持仓金额的 20%-40%），视趋势强弱决定是否保留一部分仓位继续观察。\n");
        sb.append("- 对权重过高（例如单一标的权重 ≥ 20%-25%）的持仓，应更果断地通过 SELL 或部分 CLOSE 降低集中度，给其它有机会的标的腾出仓位。\n");
        sb.append("- CLOSE 适用于：短线和中期趋势都明显走坏、且出现更好的替代机会时，可以选择一次性或分两次退出；否则更倾向于分批 SELL 或保留小仓位试错。\n");
        sb.append("- risk_warning 中建议提醒：这是模拟盘，不构成真实投资建议；短线频繁交易会增加噪音和回撤风险，真实操作时应结合自身风险偏好适当收敛节奏。\n\n");

        sb.append("当前模拟账户概况（仅供你参考）：\n");
        sb.append("- 资金基线约为 ").append(round2(valueOrZero(account.getStartingAsset()))).append("。\n");
        sb.append("- 当前现金余额约为 ").append(round2(valueOrZero(account.getCashBalance()))).append("。\n\n");

        sb.append("以下是结构化输入：\n");
        sb.append(writeJson(buildRunInput(account, snapshots, news)));
        sb.append("\n\n请直接输出 JSON。\n");
        return sb.toString();
    }

    private SimDecisionResult parseDecision(Map<String, Object> raw) {
        SimDecisionResult result = new SimDecisionResult();
        Object actionObj = raw.get("actions");
        if (actionObj instanceof List<?>) {
            List<SimDecisionAction> actions = new ArrayList<SimDecisionAction>();
            for (Object itemObj : (List<?>) actionObj) {
                if (!(itemObj instanceof Map<?, ?>)) {
                    continue;
                }
                Map<?, ?> item = (Map<?, ?>) itemObj;
                SimDecisionAction action = new SimDecisionAction();
                action.setCode(str(item.get("code")));
                action.setName(str(item.get("name")));
                action.setAssetType(str(item.get("asset_type")));
                action.setMarket(str(item.get("market")));
                action.setAction(str(item.get("action")));
                action.setAmount(readDouble(item.get("amount")));
                action.setReason(str(item.get("reason")));
                action.setPriority(readInt(item.get("priority")));
                actions.add(action);
            }
            result.setActions(actions);
        }
        result.setPortfolioView(str(raw.get("portfolio_view")));
        result.setRiskWarning(str(raw.get("risk_warning")));
        result.setDecisionBasis(toStringList(raw.get("decision_basis")));
        result.setDataQualityNotes(toStringList(raw.get("data_quality_notes")));
        result.setGeneratedAt(LocalDateTime.now());
        result.setProvider("llm");
        result.setProviderDetail("模型已生成可执行模拟动作");
        return result;
    }

    private SimDecisionResult mergeDecision(SimDecisionResult candidate, SimDecisionResult fallback) {
        if (candidate == null) {
            return fallback;
        }
        if (candidate.getActions() == null || candidate.getActions().isEmpty()) {
            candidate.setActions(fallback.getActions());
        }
        if (blank(candidate.getPortfolioView())) {
            candidate.setPortfolioView(fallback.getPortfolioView());
        }
        if (blank(candidate.getRiskWarning())) {
            candidate.setRiskWarning(fallback.getRiskWarning());
        }
        if (candidate.getDecisionBasis() == null || candidate.getDecisionBasis().isEmpty()) {
            candidate.setDecisionBasis(fallback.getDecisionBasis());
        }
        if (candidate.getDataQualityNotes() == null || candidate.getDataQualityNotes().isEmpty()) {
            candidate.setDataQualityNotes(fallback.getDataQualityNotes());
        }
        if (candidate.getGeneratedAt() == null) {
            candidate.setGeneratedAt(LocalDateTime.now());
        }
        return candidate;
    }

    private SimRunStatusResponse toRunResponse(SimRunEntity run) {
        SimRunStatusResponse response = new SimRunStatusResponse();
        response.setRunId(run.getId());
        response.setRunDate(run.getRunDate());
        response.setStatus(run.getStatus());
        response.setProgress(run.getProgress());
        response.setStartingAsset(run.getStartingAsset());
        response.setEndingAsset(run.getEndingAsset());
        response.setCashBalance(run.getCashBalance());
        response.setMarketValue(run.getMarketValue());
        response.setUpdatedAt(run.getUpdatedAt());
        response.setError(run.getErrorMessage());
        if (!blank(run.getResultJson())) {
            try {
                response.setResult(objectMapper.readValue(run.getResultJson(), SimDecisionResult.class));
            } catch (Exception ignored) {
                response.setError(run.getErrorMessage() == null ? "Failed to parse result" : run.getErrorMessage());
            }
        }
        return response;
    }

    private List<SimStageStats> buildStageStats(Double initialPrincipal, List<SimRunEntity> runs) {
        List<SimStageStats> stats = new ArrayList<SimStageStats>();
        stats.add(buildStageStat("7d", initialPrincipal, sliceRuns(runs, 7)));
        stats.add(buildStageStat("30d", initialPrincipal, sliceRuns(runs, 30)));
        stats.add(buildStageStat("90d", initialPrincipal, sliceRuns(runs, 90)));
        stats.add(buildStageStat("all", initialPrincipal, runs));
        return stats;
    }

    private List<SimRunEntity> sliceRuns(List<SimRunEntity> runs, int days) {
        if (runs == null || runs.isEmpty()) {
            return new ArrayList<SimRunEntity>();
        }
        LocalDate cutoff = LocalDate.now().minusDays(days - 1L);
        List<SimRunEntity> items = new ArrayList<SimRunEntity>();
        for (SimRunEntity run : runs) {
            if (run.getRunDate() != null && !run.getRunDate().isBefore(cutoff)) {
                items.add(run);
            }
        }
        return items;
    }

    private SimStageStats buildStageStat(String label, Double initialPrincipal, List<SimRunEntity> runs) {
        SimStageStats stat = new SimStageStats();
        stat.setLabel(label);
        if (runs == null || runs.isEmpty()) {
            stat.setProfit(0d);
            stat.setReturnPct(0d);
            return stat;
        }
        double start = valueOrZero(runs.get(0).getStartingAsset());
        if (start <= 0d) {
            start = valueOrZero(initialPrincipal);
        }
        double end = valueOrZero(runs.get(runs.size() - 1).getEndingAsset());
        double profit = round2(end - start);
        stat.setProfit(profit);
        stat.setReturnPct(start <= 0d ? 0d : round2(profit * 100d / start));
        return stat;
    }

    private List<PositionEntity> loadRealPositions(UserEntity user) {
        return positionMapper.selectList(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getUserId, user.getId())
                .orderByDesc(PositionEntity::getUpdatedAt));
    }

    private SimAccountEntity requireAccount(Long userId) {
        SimAccountEntity account = getAccount(userId);
        if (account == null) {
            throw new NotFoundException("Sim account not initialized");
        }
        return account;
    }

    private SimAccountEntity getAccount(Long userId) {
        return simAccountMapper.selectOne(new LambdaQueryWrapper<SimAccountEntity>()
                .eq(SimAccountEntity::getUserId, userId)
                .last("limit 1"));
    }

    private void clearAccountData(SimAccountEntity account, Long userId) {
        List<String> previewIds = new ArrayList<String>();
        for (Map.Entry<String, PendingPreview> entry : pendingPreviews.entrySet()) {
            PendingPreview preview = entry.getValue();
            if (preview == null) {
                previewIds.add(entry.getKey());
                continue;
            }
            boolean sameUser = userId != null && userId.equals(preview.userId);
            boolean sameAccount = account != null && account.getId() != null && account.getId().equals(preview.accountId);
            if (sameUser || sameAccount) {
                previewIds.add(entry.getKey());
            }
        }
        for (String previewId : previewIds) {
            pendingPreviews.remove(previewId);
        }
        if (account == null || account.getId() == null) {
            return;
        }
        simTradeMapper.delete(new LambdaQueryWrapper<SimTradeEntity>()
                .eq(SimTradeEntity::getAccountId, account.getId()));
        simRunMapper.delete(new LambdaQueryWrapper<SimRunEntity>()
                .eq(SimRunEntity::getAccountId, account.getId()));
        simPositionMapper.delete(new LambdaQueryWrapper<SimPositionEntity>()
                .eq(SimPositionEntity::getAccountId, account.getId()));
        simAccountMapper.deleteById(account.getId());
    }

    private List<SimPositionEntity> loadSimPositions(Long accountId) {
        return simPositionMapper.selectList(new LambdaQueryWrapper<SimPositionEntity>()
                .eq(SimPositionEntity::getAccountId, accountId)
                .orderByDesc(SimPositionEntity::getUpdatedAt));
    }

    private List<PositionEntity> toPositionEntities(SimAccountEntity account, List<SimPositionEntity> simPositions) {
        List<PositionEntity> positions = new ArrayList<PositionEntity>();
        long seq = 1L;
        for (SimPositionEntity sim : simPositions) {
            PositionEntity position = new PositionEntity();
            position.setId(seq++);
            position.setUserId(account.getUserId());
            position.setAssetType(sim.getAssetType());
            position.setMarket(sim.getMarket());
            position.setCode(sim.getCode());
            position.setName(sim.getName());
            position.setCurrency(sim.getCurrency());
            position.setUnits(sim.getUnits());
            position.setAvgCost(sim.getAvgCost());
            position.setAmount(sim.getAmount());
            position.setLastBuyDate(sim.getLastBuyDate());
            positions.add(position);
        }
        return positions;
    }

    private double totalAsset(SimAccountEntity account, List<SimPositionEntity> positions) {
        return round2(valueOrZero(account.getCashBalance()) + totalMarketValue(positions));
    }

    private double totalMarketValue(List<SimPositionEntity> positions) {
        double total = 0d;
        List<PositionEntity> fakePositions = toPositionEntities(dummyAccount(), positions);
        List<SnapshotItem> snapshots = new ArrayList<SnapshotItem>();
        for (PositionEntity position : fakePositions) {
            snapshots.add(marketSnapshotService.buildSnapshotForPosition(position));
        }
        return totalMarketValueFromSnapshots(snapshots);
    }

    private double totalMarketValueFromSnapshots(List<SnapshotItem> snapshots) {
        double total = 0d;
        if (snapshots == null) {
            return total;
        }
        for (SnapshotItem snapshot : snapshots) {
            total += valueOrZero(snapshot.getPositionAmount());
        }
        return round2(total);
    }

    private SimAccountEntity dummyAccount() {
        SimAccountEntity account = new SimAccountEntity();
        account.setUserId(0L);
        account.setCashBalance(0d);
        return account;
    }

    /**
     * Compute current market value for a single sim position by fetching a fresh snapshot.
     * This avoids relying on the 20-second snapshot cache which may hold stale pre-settlement data.
     */
    private double computeSimPositionMarketValue(SimPositionEntity sim) {
        if (sim == null || sim.getUnits() == null || sim.getUnits() <= 0d) {
            return 0d;
        }
        try {
            PositionEntity fake = new PositionEntity();
            fake.setId(0L);
            fake.setUserId(0L);
            fake.setAssetType(sim.getAssetType());
            fake.setMarket(sim.getMarket());
            fake.setCode(sim.getCode());
            fake.setName(sim.getName());
            fake.setCurrency(sim.getCurrency());
            fake.setUnits(sim.getUnits());
            fake.setAvgCost(sim.getAvgCost());
            fake.setAmount(sim.getAmount());
            fake.setLastBuyDate(sim.getLastBuyDate());
            SnapshotItem snapshot = marketSnapshotService.buildSnapshotForPosition(fake);
            return snapshot == null ? 0d : valueOrZero(snapshot.getPositionAmount());
        } catch (Exception e) {
            log.debug("Failed to compute market value for sim position code={}: {}", sim.getCode(), e.getMessage());
            return 0d;
        }
    }

    protected LocalDate currentDate() {
        return LocalDate.now();
    }

    protected LocalTime currentTime() {
        return LocalTime.now();
    }

    private void updateRun(SimRunEntity run, String status, String progress) {
        run.setStatus(status);
        run.setProgress(progress);
        simRunMapper.updateById(run);
    }

    private SimTradeResponse toTradeResponse(SimTradeEntity entity) {
        SimTradeResponse response = new SimTradeResponse();
        response.setId(entity.getId());
        response.setRunId(entity.getRunId());
        response.setAction(entity.getAction());
        response.setEffectiveDate(entity.getEffectiveDate());
        response.setStatus(entity.getStatus());
        response.setAssetType(entity.getAssetType());
        response.setMarket(entity.getMarket());
        response.setCode(entity.getCode());
        response.setName(entity.getName());
        response.setCurrency(entity.getCurrency());
        response.setUnits(entity.getUnits());
        response.setPrice(entity.getPrice());
        response.setAmount(entity.getAmount());
        response.setTradeDate(entity.getTradeDate());
        response.setReason(entity.getReason());
        response.setCreatedAt(entity.getCreatedAt());
        response.setUpdatedAt(entity.getUpdatedAt());
        return response;
    }

    private String normalizeDecisionAction(String action) {
        String normalized = action == null ? "HOLD" : action.trim().toUpperCase(Locale.US);
        if (!"BUY".equals(normalized) && !"SELL".equals(normalized) && !"CLOSE".equals(normalized) && !"HOLD".equals(normalized)) {
            return "HOLD";
        }
        return normalized;
    }

    private String currencyForMarket(String market) {
        return "US".equalsIgnoreCase(market) ? "USD" : "CNY";
    }

    private String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.US);
    }

    private double score(SnapshotItem snapshot) {
        double score = 0d;
        if (snapshot == null) {
            return score;
        }
        if (snapshot.getDayChangePct() != null) {
            score += snapshot.getDayChangePct();
        }
        if (snapshot.getPositionReturnPct() != null) {
            score += snapshot.getPositionReturnPct() * 0.3d;
        }
        return score;
    }

    private String str(Object value) {
        return value == null ? "" : value.toString();
    }

    private Double readDouble(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Double.parseDouble(value.toString());
        } catch (Exception ignored) {
            return null;
        }
    }

    private Integer readInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value.toString());
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<String> toStringList(Object value) {
        List<String> items = new ArrayList<String>();
        if (!(value instanceof List<?>)) {
            return items;
        }
        for (Object item : (List<?>) value) {
            String text = str(item).trim();
            if (!text.isEmpty()) {
                items.add(text);
            }
        }
        return items;
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new RuntimeException("Failed to write json", e);
        }
    }

    private String safeMessage(Exception exception) {
        return safeMessage(exception == null ? null : exception.getMessage());
    }

    private String safeMessage(String message) {
        String text = message == null ? "" : message.trim();
        return text.isEmpty() ? "unknown" : text;
    }

    private String trim(String value) {
        String text = value == null ? "" : value.trim();
        return text.isEmpty() ? null : text;
    }

    private String appendReason(String base, String extra) {
        String left = trim(base);
        String right = trim(extra);
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left + "；" + right;
    }

    private String buildPricingUnavailableReason(SnapshotItem snapshot) {
        if (snapshot == null) {
            return "当前缺少对应行情快照，无法执行模拟交易。";
        }
        String label = trim(snapshot.getDisplayValueLabel());
        if (label == null) {
            label = trim(snapshot.getValueType());
        }
        if (label == null) {
            return "当前价格口径不适合直接成交，已跳过本次模拟交易。";
        }
        return "当前仅拿到“" + label + "”口径，不能视为可成交价格，已跳过本次模拟交易。";
    }

    private boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private double realPositionRecordedAmount(PositionEntity position) {
        if (position == null) {
            return 0d;
        }
        return valueOrZero(position.getAmount());
    }

    private double valueOrZero(Double value) {
        return value == null ? 0d : value.doubleValue();
    }

    private double round2(double value) {
        return Math.round(value * 100d) / 100d;
    }

    private double round4(double value) {
        return Math.round(value * 10000d) / 10000d;
    }

    private double floor4(double value) {
        if (value <= 0d) {
            return 0d;
        }
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.DOWN).doubleValue();
    }

    private static class RunContext {
        private List<SnapshotItem> snapshots = new ArrayList<SnapshotItem>();
        private NewsResponse news;
        private Map<String, Object> input = new LinkedHashMap<String, Object>();
        private Double startingAsset;
        private Double marketValue;
    }

    private static class PendingPreview {
        private String previewId;
        private Long userId;
        private Long accountId;
        private LocalDateTime createdAt;
        private LocalDateTime expiresAt;
        private Double startingAsset;
        private Double cashBalance;
        private Double marketValue;
        private String inputJson;
        private String resultJson;
        private boolean consumed;
    }

    private static class CachedDashboard {
        private final SimDashboardResponse response;
        private final long expiresAt;

        private CachedDashboard(SimDashboardResponse response, long expiresAt) {
            this.response = response;
            this.expiresAt = expiresAt;
        }
    }
}
