package com.fundadvisor.market.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundadvisor.market.dto.DailyValuePoint;
import com.fundadvisor.market.dto.SectorOverviewItem;
import com.fundadvisor.market.dto.SectorOverviewResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

@Service
public class SectorOverviewService {
    private static final Logger log = LoggerFactory.getLogger(SectorOverviewService.class);
    private static final ZoneId SHANGHAI_ZONE = ZoneId.of("Asia/Shanghai");
    private static final long CACHE_TTL_MS = Duration.ofMinutes(3).toMillis();

    // ── 板块注册表: {name, sinaCode, group} ──
    private static final String[][] SECTORS = {
            // ── A 股行业板块 (CSI 指数 / 行业 ETF) ──
            {"白酒", "sz399997", "cn_sector"},
            {"半导体", "sz399813", "cn_sector"},
            {"人工智能", "sh515070", "cn_sector"},
            {"机器人", "sh516250", "cn_sector"},
            {"光伏", "sh516290", "cn_sector"},
            {"新能源", "sz399811", "cn_sector"},
            {"新能源汽车", "sz399809", "cn_sector"},
            {"军工", "sz399967", "cn_sector"},
            {"医药", "sh000933", "cn_sector"},
            {"券商", "sz399975", "cn_sector"},
            {"银行", "sz399986", "cn_sector"},
            {"红利", "sh000015", "cn_sector"},
            {"有色金属", "sh512400", "cn_sector"},
            {"煤炭", "sz399998", "cn_sector"},
            {"农业", "sz399814", "cn_sector"},
            {"传媒", "sz399971", "cn_sector"},
            {"游戏", "sz159869", "cn_sector"},
            {"芯片", "sz159995", "cn_sector"},
            {"食品饮料", "sh515170", "cn_sector"},
            {"养殖", "sz159865", "cn_sector"},
            {"科创50", "sh588000", "cn_sector"},
            // ── 商品期货 ──
            {"黄金", "nf_AU0", "commodity_futures"},
            {"白银", "nf_AG0", "commodity_futures"},
            {"原油", "nf_SC0", "commodity_futures"},
            {"铜", "nf_CU0", "commodity_futures"},
            {"豆粕", "nf_M0", "commodity_futures"},
            {"铁矿石", "nf_I0", "commodity_futures"},
            {"螺纹钢", "nf_RB0", "commodity_futures"},
            // ── 海外指数 ──
            {"标普500", "b_SPX", "global_index"},
            {"纳斯达克", "b_IXIC", "global_index"},
            {"恒生指数", "b_HSI", "global_index"},
            {"日经225", "b_NKY", "global_index"},
            {"印度Sensex", "b_SENSEX", "global_index"},
            {"标普油气", "b_SPSIOP", "global_index"},
            {"韩国KOSPI", "b_KOSPI", "global_index"},
            {"越南VN30", "b_VNINDEX", "global_index"},
            {"德国DAX", "b_DAX", "global_index"},
            {"英国FTSE", "b_FTSE", "global_index"},
    };

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final Executor marketSnapshotExecutor;

    private volatile CachedResult cachedResult = null;

    // 海外指数每日涨跌幅缓存（内存）
    private final Map<String, List<DailyChangeRecord>> globalIndexHistory = new ConcurrentHashMap<>();

    public SectorOverviewService(WebClient.Builder webClientBuilder,
                                  ObjectMapper objectMapper,
                                  @Qualifier("marketSnapshotExecutor") Executor marketSnapshotExecutor) {
        this.webClient = webClientBuilder
                .defaultHeader("User-Agent", "Mozilla/5.0")
                .defaultHeader("Referer", "https://finance.sina.com.cn/")
                .build();
        this.objectMapper = objectMapper;
        this.marketSnapshotExecutor = marketSnapshotExecutor;
    }

    public SectorOverviewResponse getSectors() {
        CachedResult cached = this.cachedResult;
        if (cached != null && System.currentTimeMillis() < cached.expiresAt) {
            return cached.response;
        }

        // 1. 批量获取实时涨跌幅
        Map<String, Double> changePctMap = fetchAllRealtimeChangePct();

        // 2. 并行获取期货 K 线 + 更新海外指数缓存
        Map<String, List<DailyValuePoint>> klineMap = fetchAllKlineData(changePctMap);

        // 3. 组装结果
        List<SectorOverviewItem> items = new ArrayList<>();
        for (String[] sector : SECTORS) {
            SectorOverviewItem item = new SectorOverviewItem();
            item.setName(sector[0]);
            item.setCode(sector[1]);
            item.setGroup(sector[2]);
            item.setChangePct(changePctMap.get(sector[1]));

            List<DailyValuePoint> kline = klineMap.get(sector[1]);
            int riseDays = kline != null ? computeConsecutiveRiseDays(kline) : 0;
            item.setConsecutiveRiseDays(kline != null && !kline.isEmpty() ? riseDays : null);

            items.add(item);
        }

        // 4. 按涨跌幅降序排列
        items.sort(Comparator.comparing(SectorOverviewItem::getChangePct,
                Comparator.nullsLast(Comparator.reverseOrder())));

        SectorOverviewResponse response = new SectorOverviewResponse();
        response.setItems(items);
        response.setUpdatedAt(LocalDateTime.now(SHANGHAI_ZONE));
        this.cachedResult = new CachedResult(response, System.currentTimeMillis() + CACHE_TTL_MS);
        return response;
    }

    // ── 批量获取实时涨跌幅 ──
    private Map<String, Double> fetchAllRealtimeChangePct() {
        List<String> allCodes = new ArrayList<>();
        for (String[] sector : SECTORS) {
            allCodes.add(sector[1]);
        }
        String batchUrl = "https://hq.sinajs.cn/list=" + String.join(",", allCodes);

        Map<String, Double> result = new LinkedHashMap<>();
        try {
            String body = webClient.get().uri(batchUrl)
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(10));
            if (body == null || body.isEmpty()) return result;

            String[] lines = body.split(";");
            for (String line : lines) {
                int varStart = line.indexOf("hq_str_");
                if (varStart < 0) continue;
                int varEnd = line.indexOf("=", varStart);
                if (varEnd < 0) continue;
                String code = line.substring(varStart + 8, varEnd);

                int qStart = line.indexOf("\"");
                int qEnd = line.lastIndexOf("\"");
                if (qStart < 0 || qEnd <= qStart) continue;
                String content = line.substring(qStart + 1, qEnd);
                if (content.isEmpty()) continue;

                String[] parts = content.split(",");
                if (code.startsWith("nf_")) {
                    // 期货格式: 名称,持仓量,开盘,最高,最低,最新,买价,卖价,最新价,昨收,昨结算,...
                    if (parts.length >= 10) {
                        double current = Double.parseDouble(parts[5]);
                        double prevClose = Double.parseDouble(parts[9]);
                        if (prevClose > 0 && current > 0) {
                            double changePct = Math.round((current / prevClose - 1.0) * 10000.0) / 100.0;
                            result.put(code, changePct);
                        }
                    }
                } else if (code.startsWith("b_")) {
                    // 全球指数格式: 名称,当前价,涨跌点,涨跌幅%,...
                    if (parts.length >= 4) {
                        result.put(code, Double.parseDouble(parts[3].trim()));
                    }
                } else if (code.startsWith("sh") || code.startsWith("sz")) {
                    // A 股 ETF / CSI 指数格式: 名称,开盘,昨收,当前价,最高,最低,...
                    if (parts.length >= 4) {
                        double prevClose = Double.parseDouble(parts[2]);
                        double current = Double.parseDouble(parts[3]);
                        if (prevClose > 0 && current > 0) {
                            double changePct = Math.round((current / prevClose - 1.0) * 10000.0) / 100.0;
                            result.put(code, changePct);
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to batch-fetch Sina sector quotes", e);
        }
        return result;
    }

    // ── 并行获取 K 线数据 ──
    private Map<String, List<DailyValuePoint>> fetchAllKlineData(Map<String, Double> changePctMap) {
        Map<String, List<DailyValuePoint>> result = new ConcurrentHashMap<>();
        List<FutureTask<Void>> tasks = new ArrayList<>();

        for (String[] sector : SECTORS) {
            String code = sector[1];
            String group = sector[2];

            if ("commodity_futures".equals(group)) {
                FutureTask<Void> task = new FutureTask<>(() -> {
                    result.put(code, fetchFuturesKline(code));
                    return null;
                });
                tasks.add(task);
                marketSnapshotExecutor.execute(task);
            } else {
                // 海外指数 + A 股板块：更新内存缓存
                Double todayChangePct = changePctMap.get(code);
                result.put(code, getGlobalIndexKline(code, todayChangePct));
            }
        }

        for (FutureTask<Void> task : tasks) {
            try {
                task.get(10, TimeUnit.SECONDS);
            } catch (Exception e) {
                log.warn("Kline fetch timed out", e);
            }
        }
        return result;
    }

    // ── Sina 期货 K 线 ──
    private List<DailyValuePoint> fetchFuturesKline(String sinaCode) {
        String symbol = sinaCode.startsWith("nf_") ? sinaCode.substring(3) : sinaCode;
        String url = "https://stock2.finance.sina.com.cn/futures/api/jsonp.php/"
                + "var%20_" + sinaCode + "=/InnerFuturesNewService.getDailyKLine?symbol=" + symbol;

        List<DailyValuePoint> values = new ArrayList<>();
        try {
            String body = readUrlAsString(url, 10_000, "Mozilla/5.0",
                    "https://finance.sina.com.cn/", StandardCharsets.UTF_8);
            if (body == null || body.isEmpty()) return values;

            int jsonStart = body.indexOf('[');
            int jsonEnd = body.lastIndexOf(']');
            if (jsonStart < 0 || jsonEnd <= jsonStart) return values;
            String json = body.substring(jsonStart, jsonEnd + 1);

            JsonNode arr = objectMapper.readTree(json);
            if (arr.isArray()) {
                for (JsonNode row : arr) {
                    if (row.isArray() && row.size() >= 5) {
                        LocalDate date = safeDate(row.get(0).asText(""));
                        Double close = safeDouble(row.get(4).asText(""));
                        if (date != null && close != null && close > 0) {
                            values.add(new DailyValuePoint(date, close));
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to fetch futures kline for {}", sinaCode, e);
        }
        return values;
    }

    // ── 海外指数内存缓存 ──
    private List<DailyValuePoint> getGlobalIndexKline(String code, Double todayChangePct) {
        LocalDate today = LocalDate.now(SHANGHAI_ZONE);
        List<DailyChangeRecord> history = globalIndexHistory
                .computeIfAbsent(code, k -> new ArrayList<>());

        boolean alreadyRecorded = !history.isEmpty()
                && history.get(history.size() - 1).date.equals(today);
        if (!alreadyRecorded && todayChangePct != null) {
            history.add(new DailyChangeRecord(today, todayChangePct));
            while (history.size() > 60) {
                history.remove(0);
            }
        }

        List<DailyValuePoint> result = new ArrayList<>();
        double cumPrice = 100.0;
        for (DailyChangeRecord r : history) {
            result.add(new DailyValuePoint(r.date, cumPrice));
            cumPrice *= (1.0 + r.changePct / 100.0);
        }
        return result;
    }

    // ── 连涨天数算法 ──
    static int computeConsecutiveRiseDays(List<DailyValuePoint> series) {
        if (series == null || series.size() < 2) return 0;

        List<DailyValuePoint> sorted = new ArrayList<>(series);
        sorted.sort(Comparator.comparing(DailyValuePoint::getDate));

        int count = 0;
        for (int i = sorted.size() - 1; i > 0; i--) {
            Double current = sorted.get(i).getValue();
            Double previous = sorted.get(i - 1).getValue();
            if (current != null && previous != null && current > previous) {
                count++;
            } else {
                break;
            }
        }
        return count;
    }

    // ── 内部数据结构 ──
    private static final class CachedResult {
        final SectorOverviewResponse response;
        final long expiresAt;

        CachedResult(SectorOverviewResponse response, long expiresAt) {
            this.response = response;
            this.expiresAt = expiresAt;
        }
    }

    private static final class DailyChangeRecord {
        final LocalDate date;
        final double changePct;

        DailyChangeRecord(LocalDate date, double changePct) {
            this.date = date;
            this.changePct = changePct;
        }
    }

    // ── 工具方法（从 CnMarketService 复用模式） ──
    private static LocalDate safeDate(String value) {
        try {
            if (value == null || value.isEmpty()) return null;
            return LocalDate.parse(value.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static Double safeDouble(String value) {
        try {
            if (value == null || value.isEmpty()) return null;
            return Double.parseDouble(value.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static String decodeStrict(byte[] bytes, Charset charset) throws CharacterCodingException {
        return charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
    }

    private static String readUrlAsString(String url, int timeoutMs, String userAgent,
                                          String referer, Charset... charsets) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "*/*");
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
            if (referer != null && !referer.isEmpty()) {
                conn.setRequestProperty("Referer", referer);
            }
            if (userAgent != null && !userAgent.isEmpty()) {
                conn.setRequestProperty("User-Agent", userAgent);
            }

            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) {
                return null;
            }

            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    out.write(buf, 0, n);
                }

                byte[] bytes = out.toByteArray();
                Charset[] candidates = (charsets == null || charsets.length == 0)
                        ? new Charset[]{StandardCharsets.UTF_8}
                        : charsets;

                for (Charset cs : candidates) {
                    try {
                        return decodeStrict(bytes, cs);
                    } catch (CharacterCodingException ignore) {
                        // try next
                    }
                }
                return new String(bytes, StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            log.warn("Failed to read url={}", url, e);
            return null;
        } finally {
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Exception ignore) {
                    // ignore
                }
            }
        }
    }
}
