package com.fundadvisor.market.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fundadvisor.config.AppProperties;
import com.fundadvisor.market.dto.CnFundEstimateRaw;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class CnFundEstimateSamplingScheduler {
    private static final Logger log = LoggerFactory.getLogger(CnFundEstimateSamplingScheduler.class);
    private static final LocalTime MORNING_OPEN = LocalTime.of(9, 30);
    private static final LocalTime MORNING_CLOSE = LocalTime.of(11, 30);
    private static final LocalTime AFTERNOON_OPEN = LocalTime.of(13, 0);
    private static final LocalTime AFTERNOON_CLOSE = LocalTime.of(15, 0);

    private final AppProperties appProperties;
    private final PositionMapper positionMapper;
    private final CnMarketService cnMarketService;
    private final CnFundEstimateSampleService sampleService;
    private final Executor cnFundEstimateSamplingExecutor;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public CnFundEstimateSamplingScheduler(AppProperties appProperties,
                                           PositionMapper positionMapper,
                                           CnMarketService cnMarketService,
                                           CnFundEstimateSampleService sampleService,
                                           @Qualifier("cnFundEstimateSamplingExecutor") Executor cnFundEstimateSamplingExecutor) {
        this.appProperties = appProperties;
        this.positionMapper = positionMapper;
        this.cnMarketService = cnMarketService;
        this.sampleService = sampleService;
        this.cnFundEstimateSamplingExecutor = cnFundEstimateSamplingExecutor;
    }

    @Scheduled(fixedDelayString = "${app.cn-fund-estimate-sampling-interval-seconds:60}000", initialDelay = 15000)
    public void scheduleSampling() {
        if (!appProperties.isCnFundEstimateSamplingEnabled()) {
            return;
        }
        if (!running.compareAndSet(false, true)) {
            return;
        }
        cnFundEstimateSamplingExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    sampleOnce();
                } catch (Exception e) {
                    log.warn("CN fund estimate sampling failed", e);
                } finally {
                    running.set(false);
                }
            }
        });
    }

    void sampleOnce() {
        purgeOldSamples();
        if (!isTradingTime()) {
            return;
        }

        // 采集持仓基金（高优先级，每次都采）
        Set<String> trackedCodes = sampleService.normalizeDistinctCodes(loadTrackedCnFundCodes());
        log.info("Sampling {} tracked funds", trackedCodes.size());
        for (String code : trackedCodes) {
            try {
                String fundName = cnMarketService.lookupName(code);
                CnFundEstimateRaw raw = cnMarketService.getCnFundEstimateRaw(code);
                sampleService.saveSampleIfAbsent(code, fundName, raw);
            } catch (Exception e) {
                log.warn("Failed to sample tracked CN fund estimate for code={}", code, e);
            }
        }

        // 采集全市场基金（用于涨跌榜）
        if (appProperties.isCnFundEstimateFullMarketSamplingEnabled()) {
            sampleFullMarket();
        }
    }

    private void sampleFullMarket() {
        try {
            String script = cnMarketService.readFundCodeSearchScript();
            if (script == null || script.isEmpty()) {
                log.warn("Failed to load fund code search script for full market sampling");
                return;
            }

            List<String> allCodes = cnMarketService.parseFundCodesFromScript(script);
            int limit = appProperties.getCnFundEstimateFullMarketSamplingLimit();
            if (limit > 0 && allCodes.size() > limit) {
                allCodes = allCodes.subList(0, limit);
            }

            log.info("Sampling {} funds for full market (out of {} total)", allCodes.size(), allCodes.size());

            int successCount = 0;
            int errorCount = 0;

            for (int i = 0; i < allCodes.size(); i++) {
                String code = allCodes.get(i);

                // 添加延迟避免限流
                if (i > 0 && i % 50 == 0) {
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }

                try {
                    String fundName = cnMarketService.lookupName(code);
                    CnFundEstimateRaw raw = cnMarketService.getCnFundEstimateRaw(code);
                    if (sampleService.saveSampleIfAbsent(code, fundName, raw)) {
                        successCount++;
                    }
                } catch (Exception e) {
                    errorCount++;
                    if (errorCount % 100 == 0) {
                        log.warn("Full market sampling errors: {}", errorCount);
                    }
                }
            }

            log.info("Full market sampling completed: {} success, {} errors", successCount, errorCount);
        } catch (Exception e) {
            log.warn("Full market sampling failed", e);
        }
    }

    private List<String> loadTrackedCnFundCodes() {
        List<String> codes = new ArrayList<String>();
        for (PositionEntity entity : positionMapper.selectList(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getAssetType, "cn_fund"))) {
            if (entity != null && entity.getCode() != null) {
                codes.add(entity.getCode());
            }
        }
        return codes;
    }

    private void purgeOldSamples() {
        int retentionDays = appProperties.getCnFundEstimateSamplingRetentionDays();
        if (retentionDays <= 0) {
            return;
        }
        LocalDate cutoff = now().toLocalDate().minusDays(retentionDays);
        sampleService.deleteBeforeTradeDate(cutoff);
    }

    private boolean isTradingTime() {
        ZonedDateTime now = now();
        DayOfWeek dayOfWeek = now.getDayOfWeek();
        if (dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY) {
            return false;
        }
        LocalTime current = now.toLocalTime();
        return (!current.isBefore(MORNING_OPEN) && !current.isAfter(MORNING_CLOSE))
                || (!current.isBefore(AFTERNOON_OPEN) && !current.isAfter(AFTERNOON_CLOSE));
    }

    private ZonedDateTime now() {
        return ZonedDateTime.now(ZoneId.of(appProperties.getCnFundEstimateSamplingZoneId()));
    }
}
