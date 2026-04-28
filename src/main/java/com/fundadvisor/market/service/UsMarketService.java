package com.fundadvisor.market.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundadvisor.config.AppProperties;
import com.fundadvisor.market.dto.DailyValuePoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class UsMarketService {
    private static final Logger log = LoggerFactory.getLogger(UsMarketService.class);
    private static final ZoneId NEW_YORK_ZONE = ZoneId.of("America/New_York");
    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final AppProperties appProperties;

    public UsMarketService(ObjectMapper objectMapper, AppProperties appProperties) {
        this.webClient = WebClient.builder()
                .codecs(c -> c.defaultCodecs().maxInMemorySize(5 * 1024 * 1024))
                .build();
        this.objectMapper = objectMapper;
        this.appProperties = appProperties;
    }

    /**
     * 查询US ETF名称
     */
    public String resolveName(String code) {
        try {
            String url = appProperties.getUsMarketUrl().replace("{code}", code.toUpperCase())
                    + "?range=1d&interval=1d";
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(8));
            if (body == null) return null;
            JsonNode root = objectMapper.readTree(body);
            JsonNode meta = root.path("chart").path("result").path(0).path("meta");
            String shortName = meta.path("shortName").asText("");
            if (!shortName.isEmpty()) return shortName;
            String longName = meta.path("longName").asText("");
            return longName.isEmpty() ? null : longName;
        } catch (Exception e) {
            log.warn("Failed to resolve US ETF name for code={}", code, e);
            return null;
        }
    }

    public List<DailyValuePoint> getUsEtfDailyValueSeries(String code) {
        String upperCode = code == null ? "" : code.trim().toUpperCase();
        List<DailyValuePoint> values = new ArrayList<DailyValuePoint>();
        if (upperCode.isEmpty()) {
            return values;
        }
        try {
            String url = appProperties.getUsMarketUrl().replace("{code}", upperCode)
                    + "?range=1y&interval=1d";
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(10));
            if (body == null) {
                return values;
            }
            JsonNode root = objectMapper.readTree(body);
            JsonNode result = root.path("chart").path("result").path(0);
            JsonNode closePrices = result.path("indicators").path("quote").path(0).path("close");
            JsonNode timestamps = result.path("timestamp");
            if (!closePrices.isArray() || !timestamps.isArray()) {
                return values;
            }
            int size = Math.min(closePrices.size(), timestamps.size());
            for (int i = 0; i < size; i++) {
                JsonNode priceNode = closePrices.get(i);
                JsonNode tsNode = timestamps.get(i);
                if (priceNode == null || priceNode.isNull() || tsNode == null || !tsNode.isNumber()) {
                    continue;
                }
                double priceValue = priceNode.asDouble();
                if (Double.isNaN(priceValue) || Double.isInfinite(priceValue)) {
                    continue;
                }
                LocalDate date = Instant.ofEpochSecond(tsNode.asLong()).atZone(NEW_YORK_ZONE).toLocalDate();
                values.add(new DailyValuePoint(date, priceValue));
            }
        } catch (Exception e) {
            log.warn("Failed to get US ETF daily series for code={}", code, e);
        }
        return values;
    }

    /**
     * 获取US ETF市场快照
     */
    public Map<String, Object> getMarketSnapshot(String code, String name) {
        String upperCode = code.toUpperCase();
        String resolvedName = name;

        Map<String, Object> snapshot = new LinkedHashMap<String, Object>();
        snapshot.put("code", upperCode);
        snapshot.put("asset_type", "us_etf");
        snapshot.put("market", "US");
        snapshot.put("currency", "USD");
        snapshot.put("updated_at", LocalDateTime.now());

        try {
            String url = appProperties.getUsMarketUrl().replace("{code}", upperCode)
                    + "?range=1y&interval=1d";
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(10));
            if (body == null) {
                fillDefaults(snapshot, resolvedName, upperCode);
                return snapshot;
            }

            JsonNode root = objectMapper.readTree(body);
            JsonNode result = root.path("chart").path("result").path(0);
            JsonNode meta = result.path("meta");

            if (resolvedName == null || resolvedName.isEmpty()) {
                String sn = meta.path("shortName").asText("");
                String ln = meta.path("longName").asText("");
                resolvedName = !sn.isEmpty() ? sn : (!ln.isEmpty() ? ln : upperCode);
            }
            snapshot.put("name", resolvedName);

            JsonNode closePrices = result.path("indicators").path("quote").path(0).path("close");
            JsonNode timestamps = result.path("timestamp");
            if (!closePrices.isArray() || closePrices.size() == 0) {
                fillDefaults(snapshot, resolvedName, upperCode);
                return snapshot;
            }

            List<Double> values = new ArrayList<Double>();
            Long latestTimestampSec = null;
            for (int i = 0; i < closePrices.size(); i++) {
                JsonNode priceNode = closePrices.get(i);
                if (priceNode == null || priceNode.isNull()) continue;
                values.add(priceNode.asDouble());
                if (timestamps.isArray() && i < timestamps.size()) {
                    JsonNode tsNode = timestamps.get(i);
                    if (tsNode != null && tsNode.isNumber()) {
                        latestTimestampSec = tsNode.asLong();
                    }
                }
            }

            if (values.isEmpty()) {
                fillDefaults(snapshot, resolvedName, upperCode);
                return snapshot;
            }

            Double latest = values.get(values.size() - 1);
            snapshot.put("latest_price_or_nav", round2(latest));

            boolean hasReliableMarketChange = hasReliableCurrentSessionChange(meta, latestTimestampSec);
            if (hasReliableMarketChange && values.size() >= 2) {
                Double prev = values.get(values.size() - 2);
                if (prev != null && prev != 0.0) {
                    snapshot.put("day_change_pct", round2((latest / prev - 1.0) * 100.0));
                } else {
                    snapshot.put("day_change_pct", null);
                    hasReliableMarketChange = false;
                }
            } else {
                snapshot.put("day_change_pct", null);
            }

            Map<String, Double> returns = CnMarketService.calcPeriodReturns(values);
            snapshot.putAll(returns);
            snapshot.put("data_source", "yahoo_finance");
            snapshot.put("value_type", "quote_price");
            snapshot.put("change_type", hasReliableMarketChange ? "market_change" : "none");
            snapshot.put("display_value_label", "最新报价");
            snapshot.put("display_change_label", hasReliableMarketChange ? "当日涨跌" : "暂无当日涨跌");
            snapshot.put("data_source_label", "Yahoo Finance");
            snapshot.put("data_disclaimer", hasReliableMarketChange
                    ? "当前展示的是美股当日交易时段内的最新报价，页面展示时可能存在延迟，仅供参考。"
                    : "当前仅拿到 Yahoo Finance 的最新可用报价，但无法可靠确认它代表美股当日盘中涨跌，因此不展示当日涨跌参考。报价可能存在延迟，仅供参考。");
            snapshot.put("reference_date", resolveReferenceDate(meta, latestTimestampSec));
            snapshot.put("possibly_delayed", Boolean.TRUE);
            snapshot.put("pricing_usable_for_trade", Boolean.TRUE);

        } catch (Exception e) {
            log.warn("Failed to get US market snapshot for code={}", code, e);
            fillDefaults(snapshot, resolvedName, upperCode);
        }

        return snapshot;
    }

    private boolean hasReliableCurrentSessionChange(JsonNode meta, Long latestTimestampSec) {
        if (latestTimestampSec == null) {
            return false;
        }
        String marketState = meta.path("marketState").asText("");
        if (!"REGULAR".equalsIgnoreCase(marketState)) {
            return false;
        }
        Long regularMarketTimeSec = meta.path("regularMarketTime").isNumber() ? meta.path("regularMarketTime").asLong() : null;
        if (regularMarketTimeSec == null) {
            return false;
        }
        LocalDate nowDate = ZonedDateTime.now(NEW_YORK_ZONE).toLocalDate();
        LocalDate latestDate = Instant.ofEpochSecond(latestTimestampSec).atZone(NEW_YORK_ZONE).toLocalDate();
        LocalDate marketDate = Instant.ofEpochSecond(regularMarketTimeSec).atZone(NEW_YORK_ZONE).toLocalDate();
        return nowDate.equals(latestDate) && nowDate.equals(marketDate);
    }

    private String resolveReferenceDate(JsonNode meta, Long latestTimestampSec) {
        Long regularMarketTimeSec = meta.path("regularMarketTime").isNumber() ? meta.path("regularMarketTime").asLong() : null;
        if (regularMarketTimeSec != null) {
            return Instant.ofEpochSecond(regularMarketTimeSec).atZone(NEW_YORK_ZONE).toLocalDate().toString();
        }
        if (latestTimestampSec != null) {
            return Instant.ofEpochSecond(latestTimestampSec).atZone(NEW_YORK_ZONE).toLocalDate().toString();
        }
        return null;
    }

    private void fillDefaults(Map<String, Object> snapshot, String name, String code) {
        snapshot.put("name", name != null && !name.isEmpty() ? name : code);
        snapshot.put("latest_price_or_nav", null);
        snapshot.put("day_change_pct", null);
        snapshot.put("return_1w", null);
        snapshot.put("return_1m", null);
        snapshot.put("return_3m", null);
        snapshot.put("return_6m", null);
        snapshot.put("return_1y", null);
        snapshot.put("data_source", "fallback");
        snapshot.put("value_type", "fallback_cost");
        snapshot.put("change_type", "none");
        snapshot.put("display_value_label", "兜底成本");
        snapshot.put("display_change_label", "暂无当日涨跌");
        snapshot.put("data_source_label", "系统兜底");
        snapshot.put("data_disclaimer", "当前未获取到美股 ETF 最新报价，已退回兜底显示值，不代表真实行情。");
        snapshot.put("reference_date", null);
        snapshot.put("possibly_delayed", Boolean.FALSE);
        snapshot.put("pricing_usable_for_trade", Boolean.FALSE);
    }

    private static Double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
