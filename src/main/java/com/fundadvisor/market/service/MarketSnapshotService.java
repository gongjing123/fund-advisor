package com.fundadvisor.market.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fundadvisor.market.dto.SnapshotItem;
import com.fundadvisor.market.dto.SnapshotResponse;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;

@Service
public class MarketSnapshotService {
    private static final Logger log = LoggerFactory.getLogger(MarketSnapshotService.class);
    private static final long SNAPSHOT_CACHE_TTL_MS = Duration.ofSeconds(20L).toMillis();
    private final PositionMapper positionMapper;
    private final CnMarketService cnMarketService;
    private final UsMarketService usMarketService;
    private final Executor marketSnapshotExecutor;
    private final Map<String, CachedSnapshot> snapshotCache = new ConcurrentHashMap<String, CachedSnapshot>();

    private static final class CachedSnapshot {
        private final SnapshotItem item;
        private final long expiresAt;

        private CachedSnapshot(SnapshotItem item, long expiresAt) {
            this.item = item;
            this.expiresAt = expiresAt;
        }
    }

    public MarketSnapshotService(PositionMapper positionMapper,
                                 CnMarketService cnMarketService,
                                 UsMarketService usMarketService,
                                 @Qualifier("marketSnapshotExecutor") Executor marketSnapshotExecutor) {
        this.positionMapper = positionMapper;
        this.cnMarketService = cnMarketService;
        this.usMarketService = usMarketService;
        this.marketSnapshotExecutor = marketSnapshotExecutor;
    }

    public SnapshotResponse list(UserEntity user) {
        SnapshotResponse response = new SnapshotResponse();
        List<PositionEntity> positions = positionMapper.selectList(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getUserId, user.getId())
                .orderByDesc(PositionEntity::getUpdatedAt));
        List<FutureTask<SnapshotItem>> tasks = new ArrayList<FutureTask<SnapshotItem>>();
        for (final PositionEntity entity : positions) {
            FutureTask<SnapshotItem> task = new FutureTask<SnapshotItem>(new Callable<SnapshotItem>() {
                @Override
                public SnapshotItem call() {
                    return buildSnapshotForPosition(entity);
                }
            });
            tasks.add(task);
            marketSnapshotExecutor.execute(task);
        }
        for (FutureTask<SnapshotItem> task : tasks) {
            try {
                SnapshotItem item = task.get();
                if (item != null) {
                    response.getItems().add(item);
                }
            } catch (Exception e) {
                log.warn("Failed to collect async market snapshot", e);
            }
        }
        return response;
    }

    public SnapshotItem buildSnapshotForPosition(PositionEntity position) {
        CachedSnapshot cached = snapshotCache.get(snapshotCacheKey(position));
        long now = System.currentTimeMillis();
        if (cached != null && cached.item != null && cached.expiresAt >= now) {
            return cloneSnapshot(cached.item, position);
        }
        try {
            SnapshotItem item = buildSnapshotFromMarketData(position);
            cacheSnapshot(position, item, now);
            return item;
        } catch (Exception e) {
            log.warn("Failed to get market data for position code={}, falling back to avgCost", position.getCode(), e);
            SnapshotItem fallback = buildFallbackSnapshot(position);
            cacheSnapshot(position, fallback, now);
            return fallback;
        }
    }

    private void cacheSnapshot(PositionEntity position, SnapshotItem item, long now) {
        if (position == null || item == null) {
            return;
        }
        snapshotCache.put(snapshotCacheKey(position), new CachedSnapshot(cloneSnapshot(item, position), now + SNAPSHOT_CACHE_TTL_MS));
    }

    private String snapshotCacheKey(PositionEntity position) {
        String market = position == null || position.getMarket() == null ? "" : position.getMarket().trim().toUpperCase(Locale.US);
        String assetType = position == null || position.getAssetType() == null ? "" : position.getAssetType().trim().toLowerCase(Locale.US);
        String code = position == null || position.getCode() == null ? "" : position.getCode().trim().toUpperCase(Locale.US);
        return market + "|" + assetType + "|" + code;
    }

    private SnapshotItem cloneSnapshot(SnapshotItem source, PositionEntity position) {
        SnapshotItem item = new SnapshotItem();
        item.setPositionId(position == null ? null : position.getId());
        item.setCode(source.getCode());
        item.setName(source.getName());
        item.setAssetType(source.getAssetType());
        item.setMarket(source.getMarket());
        item.setCurrency(source.getCurrency());
        item.setLatestPriceOrNav(source.getLatestPriceOrNav());
        item.setLastNav(source.getLastNav());
        item.setLastNavDate(source.getLastNavDate());
        item.setLastNavChangePct(source.getLastNavChangePct());
        item.setDayChangePct(source.getDayChangePct());
        item.setAvgCost(position == null ? source.getAvgCost() : position.getAvgCost());
        item.setUnits(position == null ? source.getUnits() : position.getUnits());
        item.setPositionAmount(source.getPositionAmount());
        item.setPositionPnl(source.getPositionPnl());
        item.setPositionReturnPct(source.getPositionReturnPct());
        item.setDayProfit(source.getDayProfit());
        item.setReturn1w(source.getReturn1w());
        item.setReturn1m(source.getReturn1m());
        item.setReturn3m(source.getReturn3m());
        item.setReturn6m(source.getReturn6m());
        item.setReturn1y(source.getReturn1y());
        item.setSectorBoard(source.getSectorBoard());
        item.setDataSource(source.getDataSource());
        item.setValueType(source.getValueType());
        item.setChangeType(source.getChangeType());
        item.setDisplayValueLabel(source.getDisplayValueLabel());
        item.setDisplayChangeLabel(source.getDisplayChangeLabel());
        item.setDataSourceLabel(source.getDataSourceLabel());
        item.setDataDisclaimer(source.getDataDisclaimer());
        item.setReferenceDate(source.getReferenceDate());
        item.setPossiblyDelayed(source.getPossiblyDelayed());
        item.setPricingUsableForTrade(source.getPricingUsableForTrade());
        item.setDataQuality(source.getDataQuality());
        item.setUpdatedAt(source.getUpdatedAt());
        recalculatePositionMetrics(item, position == null ? source.getAvgCost() : position.getAvgCost(), position == null ? source.getUnits() : position.getUnits());
        return item;
    }

    private void recalculatePositionMetrics(SnapshotItem item, Double avgCost, Double units) {
        if (item == null) {
            return;
        }
        item.setAvgCost(avgCost);
        item.setUnits(units);
        if (units == null || units <= 0d) {
            item.setPositionAmount(null);
            item.setPositionPnl(null);
            item.setPositionReturnPct(null);
            item.setDayProfit(null);
            return;
        }
        boolean cnFund = "cn_fund".equals(item.getAssetType());
        Double lastNav = item.getLastNav();
        Double estimateNav = item.getLatestPriceOrNav();
        Double cumulativeValuationPrice = estimateNav;
        if (cnFund && "estimate_nav".equals(item.getValueType()) && lastNav != null) {
            cumulativeValuationPrice = lastNav;
        }
        if (cumulativeValuationPrice != null) {
            item.setPositionAmount(round2(cumulativeValuationPrice * units));
            if (avgCost != null) {
                item.setPositionPnl(round2((cumulativeValuationPrice - avgCost) * units));
                if (avgCost != 0.0) {
                    item.setPositionReturnPct(round2((cumulativeValuationPrice / avgCost - 1.0) * 100.0));
                } else {
                    item.setPositionReturnPct(null);
                }
            } else {
                item.setPositionPnl(null);
                item.setPositionReturnPct(null);
            }
        } else {
            item.setPositionAmount(null);
            item.setPositionPnl(null);
            item.setPositionReturnPct(null);
        }
        boolean hasTradableIntradayValue = Boolean.TRUE.equals(item.getPricingUsableForTrade())
                && estimateNav != null
                && estimateNav > 0d
                && "market_change".equals(item.getChangeType());
        boolean cnFundEstimateAvailable = cnFund
                && "estimate_nav".equals(item.getValueType())
                && estimateNav != null
                && lastNav != null;
        if (estimateNav != null) {
            if (cnFundEstimateAvailable) {
                item.setDayProfit(round2((estimateNav - lastNav) * units));
            } else if (hasTradableIntradayValue && item.getDayChangePct() != null) {
                item.setDayProfit(dayProfitFromChangePct(estimateNav, units, item.getDayChangePct()));
            } else {
                item.setDayProfit(null);
            }
        } else {
            item.setDayProfit(null);
        }
    }

    private Double dayProfitFromChangePct(Double latestPriceOrNav, Double units, Double dayChangePct) {
        if (latestPriceOrNav == null || units == null || dayChangePct == null) {
            return null;
        }
        if (latestPriceOrNav <= 0d || units <= 0d) {
            return null;
        }
        double pct = dayChangePct.doubleValue();
        if (!Double.isFinite(pct)) {
            return null;
        }
        double denom = 100.0d + pct;
        if (!Double.isFinite(denom) || denom <= 0d || Math.abs(denom) < 1e-9) {
            return null;
        }
        double ratio = pct / denom;
        if (!Double.isFinite(ratio)) {
            return null;
        }
        return round2(latestPriceOrNav * units * ratio);
    }

    private SnapshotItem buildSnapshotFromMarketData(PositionEntity position) {
        Map<String, Object> marketData;

        if ("US".equals(position.getMarket()) || "us_etf".equals(position.getAssetType())) {
            marketData = usMarketService.getMarketSnapshot(position.getCode(), position.getName());
        } else {
            marketData = cnMarketService.getMarketSnapshot(position.getAssetType(), position.getCode(), position.getName());
        }

        Double latestPrice = toDouble(marketData.get("latest_price_or_nav"));
        Double dayChangePct = toDouble(marketData.get("day_change_pct"));
        Double lastNav = toDouble(marketData.get("last_nav"));
        Double estimateNav = toDouble(marketData.get("estimate_nav"));
        String lastNavDate = toString(marketData.get("last_nav_date"), null);
        Double explicitLastNavChangePct = toDouble(marketData.get("last_nav_change_pct"));
        Double units = position.getUnits();
        Double avgCost = position.getAvgCost();
        String valueType = toString(marketData.get("value_type"), inferValueType(position, latestPrice));
        String changeType = toString(marketData.get("change_type"), inferChangeType(dayChangePct));
        boolean pricingUsableForTrade = toBoolean(marketData.get("pricing_usable_for_trade"), latestPrice != null && latestPrice > 0d);
        boolean possiblyDelayed = toBoolean(marketData.get("possibly_delayed"), false);
        boolean cnFund = "cn_fund".equals(position.getAssetType());
        Double latestNavValue = cnFund ? lastNav : (lastNav != null ? lastNav : latestPrice);
        String latestNavDate = cnFund ? lastNavDate : toString(marketData.get("reference_date"), lastNavDate);
        Double latestNavChangePct = cnFund ? explicitLastNavChangePct : (explicitLastNavChangePct != null ? explicitLastNavChangePct : dayChangePct);
        if (cnFund && latestNavValue == null && "official_nav".equals(valueType)) {
            latestNavValue = latestPrice;
            latestNavDate = toString(marketData.get("reference_date"), latestNavDate);
        }
        boolean hasTradableIntradayValue = pricingUsableForTrade
                && latestPrice != null
                && latestPrice > 0d
                && "market_change".equals(changeType);
        boolean cnFundEstimateAvailable = cnFund
                && "estimate_nav".equals(valueType)
                && estimateNav != null
                && lastNav != null;
        Double cumulativeValuationPrice = latestPrice;
        if (cnFund && "estimate_nav".equals(valueType) && lastNav != null) {
            cumulativeValuationPrice = lastNav;
        }

        SnapshotItem item = new SnapshotItem();
        item.setPositionId(position.getId());
        item.setCode(position.getCode());
        item.setName(toString(marketData.get("name"), position.getName()));
        item.setAssetType(position.getAssetType());
        item.setMarket(position.getMarket());
        item.setCurrency(position.getCurrency());
        item.setLatestPriceOrNav(latestPrice);
        item.setLastNav(latestNavValue);
        item.setLastNavDate(latestNavDate);
        item.setLastNavChangePct(latestNavChangePct);
        item.setDayChangePct(dayChangePct);
        item.setAvgCost(avgCost);
        item.setUnits(units);
        item.setValueType(valueType);
        item.setChangeType(changeType);
        item.setDisplayValueLabel(toString(marketData.get("display_value_label"), defaultDisplayValueLabel(valueType)));
        item.setDisplayChangeLabel(toString(marketData.get("display_change_label"), defaultDisplayChangeLabel(changeType)));
        item.setDataSource(toString(marketData.get("data_source"), "api"));
        item.setDataSourceLabel(toString(marketData.get("data_source_label"), item.getDataSource()));
        item.setDataDisclaimer(toString(marketData.get("data_disclaimer"), defaultDisclaimer(item.getDataSource(), valueType)));
        item.setReferenceDate(toString(marketData.get("reference_date"), null));
        item.setPossiblyDelayed(possiblyDelayed);
        item.setPricingUsableForTrade(pricingUsableForTrade);

        if (cumulativeValuationPrice != null && units != null) {
            item.setPositionAmount(round2(cumulativeValuationPrice * units));
            if (avgCost != null) {
                item.setPositionPnl(round2((cumulativeValuationPrice - avgCost) * units));
                if (avgCost != 0.0) {
                    item.setPositionReturnPct(round2((cumulativeValuationPrice / avgCost - 1.0) * 100.0));
                }
            }
        }
        if (latestPrice != null && units != null) {
            if (cnFundEstimateAvailable) {
                item.setDayProfit(round2((estimateNav - lastNav) * units));
            } else if (hasTradableIntradayValue && dayChangePct != null) {
                item.setDayProfit(dayProfitFromChangePct(latestPrice, units, dayChangePct));
            } else {
                item.setDayProfit(null);
            }
        }

        item.setReturn1w(toDouble(marketData.get("return_1w")));
        item.setReturn1m(toDouble(marketData.get("return_1m")));
        item.setReturn3m(toDouble(marketData.get("return_3m")));
        item.setReturn6m(toDouble(marketData.get("return_6m")));
        item.setReturn1y(toDouble(marketData.get("return_1y")));
        item.setSectorBoard(toString(marketData.get("sector_board"), inferSectorBoard(position, marketData)));
        item.setDataQuality(determineDataQuality(position, valueType, cnMarketService));
        item.setUpdatedAt(LocalDateTime.now());
        return item;
    }

    private SnapshotItem buildFallbackSnapshot(PositionEntity position) {
        Double latest = position.getAvgCost();
        Double units = position.getUnits();
        Double avgCost = position.getAvgCost();

        SnapshotItem item = new SnapshotItem();
        item.setPositionId(position.getId());
        item.setCode(position.getCode());
        item.setName(position.getName());
        item.setAssetType(position.getAssetType());
        item.setMarket(position.getMarket());
        item.setCurrency(position.getCurrency());
        item.setLatestPriceOrNav(latest);
        item.setLastNav(null);
        item.setLastNavDate(null);
        item.setLastNavChangePct(null);
        item.setDayChangePct(null);
        item.setAvgCost(avgCost);
        item.setUnits(units);
        item.setPositionAmount(latest == null || units == null ? null : round2(latest * units));
        item.setPositionPnl(latest == null || units == null || avgCost == null ? null : round2((latest - avgCost) * units));
        item.setPositionReturnPct(latest == null || avgCost == null || avgCost == 0.0 ? null : round2((latest / avgCost - 1.0) * 100.0));
        item.setDayProfit(null);
        item.setReturn1w(null);
        item.setReturn1m(null);
        item.setReturn3m(null);
        item.setReturn6m(null);
        item.setReturn1y(null);
        item.setSectorBoard(inferSectorBoard(position, null));
        item.setDataSource("fallback");
        item.setValueType("fallback_cost");
        item.setChangeType("none");
        item.setDisplayValueLabel("兜底成本");
        item.setDisplayChangeLabel("暂无当日涨跌");
        item.setDataSourceLabel("系统兜底");
        item.setDataDisclaimer("当前未获取到有效行情，页面仅使用持仓成本兜底显示，不代表真实行情。");
        item.setReferenceDate(null);
        item.setPossiblyDelayed(false);
        item.setPricingUsableForTrade(false);
        item.setDataQuality("fallback");
        item.setUpdatedAt(LocalDateTime.now());
        return item;
    }

    private String inferSectorBoard(PositionEntity position, Map<String, Object> marketData) {
        String explicit = toString(marketData == null ? null : marketData.get("sector_board"), "");
        if (!explicit.isEmpty()) {
            return explicit;
        }
        String assetType = position.getAssetType() == null ? "" : position.getAssetType().trim();
        String name = position.getName() == null ? "" : position.getName().trim();
        if (name.isEmpty()) {
            name = toString(marketData == null ? null : marketData.get("name"), "");
        }
        String upperName = name.toUpperCase(Locale.US);
        if ("us_etf".equals(assetType)) {
            if (containsAny(upperName, "SEMICONDUCTOR", "SOXX", "SMH", "CHIP")) {
                return "半导体";
            }
            if (containsAny(upperName, "AI", "ARTIFICIAL INTELLIGENCE", "ROBOT", "BOTZ")) {
                return "人工智能";
            }
            if (containsAny(upperName, "CLOUD", "IGV", "SOFTWARE", "SAAS")) {
                return "云计算";
            }
            if (containsAny(upperName, "CYBER", "HACK", "CIBR", "IHAK")) {
                return "网络安全";
            }
            if (containsAny(upperName, "BIO", "BIOTECH", "GENOM", "XBI", "IBB")) {
                return "生物科技";
            }
            if (containsAny(upperName, "HEALTH", "HEALTHCARE", "XLV", "VHT")) {
                return "医疗健康";
            }
            if (containsAny(upperName, "ENERGY", "OIL", "XLE", "VDE")) {
                return "能源";
            }
            if (containsAny(upperName, "FINANCIAL", "BANK", "XLF", "KBE")) {
                return "金融";
            }
            if (containsAny(upperName, "DIVIDEND", "SCHD", "VYM", "HDV")) {
                return "红利";
            }
            if (containsAny(upperName, "NASDAQ", "QQQ", "TECH", "TEC")) {
                return "科技成长";
            }
            if (containsAny(upperName, "S&P", "SPY", "VOO", "IVV", "TOTAL MARKET", "VTI")) {
                return "美股宽基";
            }
            if (containsAny(upperName, "GOLD", "GLD", "SILVER", "SLV")) {
                return "贵金属";
            }
            return "美股ETF";
        }
        if ("cn_etf".equals(assetType)) {
            if (containsAny(name, "芯片", "半导体", "集成电路")) {
                return "半导体ETF";
            }
            if (containsAny(name, "人工智能", "AI", "机器人", "算力")) {
                return "人工智能ETF";
            }
            if (containsAny(name, "新能源车", "汽车", "锂电", "光伏", "储能", "新能源")) {
                return "新能源ETF";
            }
            if (containsAny(name, "军工", "国防", "航天")) {
                return "军工ETF";
            }
            if (containsAny(name, "医药", "医疗", "创新药", "生物")) {
                return "医药ETF";
            }
            if (containsAny(name, "消费", "白酒", "食品", "家电")) {
                return "消费ETF";
            }
            if (containsAny(name, "证券", "券商")) {
                return "券商ETF";
            }
            if (containsAny(name, "银行")) {
                return "银行ETF";
            }
            if (containsAny(name, "红利", "高股息")) {
                return "红利ETF";
            }
            if (containsAny(name, "科创50", "科创")) {
                return "科创ETF";
            }
            if (containsAny(name, "创业板")) {
                return "创业板ETF";
            }
            if (containsAny(name, "沪深300")) {
                return "沪深300ETF";
            }
            if (containsAny(name, "中证500")) {
                return "中证500ETF";
            }
            if (containsAny(name, "上证50")) {
                return "上证50ETF";
            }
            if (containsAny(name, "恒生科技", "恒生互联网", "港股通", "恒生")) {
                return "港股科技ETF";
            }
            return "ETF";
        }
        if ("cn_fund".equals(assetType)) {
            if (containsAny(name, "货币")) {
                return "货币基金";
            }
            if (containsAny(name, "纯债", "短债", "中短债", "可转债", "信用债", "利率债", "债券", "固收")) {
                return "债券基金";
            }
            if (containsAny(name, "沪深300")) {
                return "沪深300指数";
            }
            if (containsAny(name, "中证500")) {
                return "中证500指数";
            }
            if (containsAny(name, "创业板")) {
                return "创业板主题";
            }
            if (containsAny(name, "科创", "科创50")) {
                return "科创主题";
            }
            if (containsAny(name, "白酒")) {
                return "白酒主题";
            }
            if (containsAny(name, "消费", "食品饮料", "家电")) {
                return "消费主题";
            }
            if (containsAny(name, "医药", "医疗", "创新药", "生物")) {
                return "医药主题";
            }
            if (containsAny(name, "芯片", "半导体", "电子")) {
                return "半导体主题";
            }
            if (containsAny(name, "人工智能", "AI", "机器人", "算力")) {
                return "人工智能主题";
            }
            if (containsAny(name, "新能源车", "新能源", "光伏", "储能", "锂电")) {
                return "新能源主题";
            }
            if (containsAny(name, "军工", "国防", "航天")) {
                return "军工主题";
            }
            if (containsAny(name, "红利", "高股息")) {
                return "红利主题";
            }
            if (containsAny(name, "成长")) {
                return "成长风格";
            }
            if (containsAny(name, "价值")) {
                return "价值风格";
            }
            if (containsAny(name, "蓝筹")) {
                return "蓝筹风格";
            }
            if (containsAny(name, "指数")) {
                return "指数基金";
            }
            if (containsAny(name, "混合")) {
                return "混合基金";
            }
            return "公募基金";
        }
        return "-";
    }

    private boolean containsAny(String value, String... keywords) {
        if (value == null || value.isEmpty() || keywords == null) {
            return false;
        }
        for (String keyword : keywords) {
            if (keyword != null && !keyword.isEmpty() && value.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private String inferValueType(PositionEntity position, Double latestPrice) {
        if (latestPrice == null || latestPrice <= 0d) {
            return "fallback_cost";
        }
        if ("cn_fund".equals(position.getAssetType())) {
            return "official_nav";
        }
        if ("cn_etf".equals(position.getAssetType())) {
            return "realtime_price";
        }
        if ("us_etf".equals(position.getAssetType())) {
            return "quote_price";
        }
        return "fallback_cost";
    }

    private String inferChangeType(Double dayChangePct) {
        return dayChangePct == null ? "none" : "market_change";
    }

    private String defaultDisplayValueLabel(String valueType) {
        if ("estimate_nav".equals(valueType)) return "预估净值";
        if ("official_nav".equals(valueType)) return "上一净值";
        if ("realtime_price".equals(valueType)) return "场内实时价";
        if ("quote_price".equals(valueType)) return "最新报价";
        return "兜底成本";
    }

    private String defaultDisplayChangeLabel(String changeType) {
        if ("estimate_change".equals(changeType)) return "预估涨跌";
        if ("market_change".equals(changeType)) return "当日涨跌";
        return "暂无当日涨跌";
    }

    private String defaultDisclaimer(String dataSource, String valueType) {
        if ("estimate_nav".equals(valueType)) {
            return "盘中展示的是第三方预估净值，仅供参考；正式净值以基金公司披露为准。";
        }
        if ("official_nav".equals(valueType)) {
            return "当前仅展示最近一次已披露净值，不代表盘中可成交价格。";
        }
        if ("quote_price".equals(valueType)) {
            return "当前展示的是最新报价，可能存在延迟，仅供参考。";
        }
        if ("fallback".equalsIgnoreCase(dataSource) || "fallback_cost".equals(valueType)) {
            return "当前未获取到有效行情，页面仅使用兜底显示值，不代表真实行情。";
        }
        return "页面已尽量区分估值、净值与报价语义，请结合数据来源说明理解。";
    }

    /**
     * 确定数据质量等级：
     * - "realtime"：交易所实时价格（ETF场内报价）
     * - "estimate_reliable"：第三方估值 + 有盘中趋势采样
     * - "estimate_single"：第三方估值，仅单点（无盘中趋势）
     * - "stale"：仅历史净值，无当日数据
     * - "fallback"：兜底值
     */
    private String determineDataQuality(PositionEntity position, String valueType, CnMarketService cnMarketService) {
        if ("fallback_cost".equals(valueType)) {
            return "fallback";
        }
        if ("realtime_price".equals(valueType) || "quote_price".equals(valueType) || "futures_price".equals(valueType) || "index_estimate".equals(valueType)) {
            return "realtime";
        }
        if ("estimate_nav".equals(valueType)) {
            String apiHealth = cnMarketService.getEstimateApiHealth();
            if ("unavailable".equals(apiHealth)) {
                return "stale";
            }
            // estimate_nav + healthy/degraded API = reliable estimate
            // (intraday trend check is already done upstream in CnMarketService)
            return "estimate_reliable";
        }
        if ("official_nav".equals(valueType)) {
            return "stale";
        }
        return "fallback";
    }

    private Double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private Double toDouble(Object obj) {
        if (obj == null) return null;
        if (obj instanceof Double) return (Double) obj;
        if (obj instanceof Number) return ((Number) obj).doubleValue();
        return null;
    }

    private boolean toBoolean(Object obj, boolean fallback) {
        if (obj == null) return fallback;
        if (obj instanceof Boolean) return (Boolean) obj;
        if (obj instanceof Number) return ((Number) obj).intValue() != 0;
        String text = obj.toString().trim();
        if (text.isEmpty()) return fallback;
        return "true".equalsIgnoreCase(text) || "1".equals(text) || "yes".equalsIgnoreCase(text);
    }

    private String toString(Object obj, String fallback) {
        if (obj == null) return fallback;
        String s = obj.toString();
        return s.isEmpty() ? fallback : s;
    }
}
