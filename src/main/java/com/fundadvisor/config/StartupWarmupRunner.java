package com.fundadvisor.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fundadvisor.market.service.MarketSnapshotService;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动时预热市场行情缓存，避免首次请求时所有持仓同时拉取行情导致延迟。
 * 仅在有持仓数据时执行，异步不阻塞启动。
 */
@Component
public class StartupWarmupRunner implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(StartupWarmupRunner.class);

    private final PositionMapper positionMapper;
    private final MarketSnapshotService marketSnapshotService;

    public StartupWarmupRunner(PositionMapper positionMapper,
                                MarketSnapshotService marketSnapshotService) {
        this.positionMapper = positionMapper;
        this.marketSnapshotService = marketSnapshotService;
    }

    @Override
    public void run(String... args) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    warmupSnapshots();
                } catch (Exception e) {
                    log.warn("Startup warmup failed (non-critical)", e);
                }
            }
        }, "startup-warmup").start();
    }

    private void warmupSnapshots() {
        List<PositionEntity> positions = positionMapper.selectList(
                new LambdaQueryWrapper<PositionEntity>().last("limit 50"));
        if (positions.isEmpty()) {
            log.info("Startup warmup: no positions found, skipping");
            return;
        }
        log.info("Startup warmup: pre-loading market snapshots for {} positions", positions.size());
        long start = System.currentTimeMillis();
        int success = 0;
        int fail = 0;
        for (PositionEntity position : positions) {
            try {
                marketSnapshotService.buildSnapshotForPosition(position);
                success++;
            } catch (Exception e) {
                fail++;
                log.debug("Warmup failed for code={}: {}", position.getCode(), e.getMessage());
            }
        }
        long elapsed = System.currentTimeMillis() - start;
        log.info("Startup warmup completed: {} success, {} fail, {}ms elapsed", success, fail, elapsed);
    }
}
