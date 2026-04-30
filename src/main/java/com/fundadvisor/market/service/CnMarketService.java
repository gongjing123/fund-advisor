package com.fundadvisor.market.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundadvisor.market.dto.CnFundEstimateRaw;
import com.fundadvisor.market.dto.CnFundEstimateResponse;
import com.fundadvisor.market.dto.CnFundTrendPoint;
import com.fundadvisor.market.dto.CnFundTrendResponse;
import com.fundadvisor.market.dto.DailyLeaderItem;
import com.fundadvisor.market.dto.DailyLeadersResponse;
import com.fundadvisor.market.dto.DailyValuePoint;
import com.fundadvisor.config.AppProperties;
import com.fundadvisor.market.entity.CnFundEstimateSampleEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class CnMarketService {
    private static final Logger log = LoggerFactory.getLogger(CnMarketService.class);
    private static final int DEFAULT_TREND_POINT_LIMIT = 260;
    private static final int DAILY_LEADER_LIMIT = 50;

    /**
     * 商品型基金名称关键词 → Sina 期货主力连续合约代码。
     * 中国公募基金命名受监管，名称必须反映投资方向，因此名称匹配可靠。
     */
    private static final String[][] COMMODITY_KEYWORDS = {
        {"白银", "nf_AG0"},   // 沪银主连
        {"黄金", "nf_AU0"},   // 沪金主连
        {"铝",   "nf_AL0"},   // 沪铝主连
        {"铜",   "nf_CU0"},   // 沪铜主连
        {"锌",   "nf_ZN0"},   // 沪锌主连
        {"镍",   "nf_NI0"},   // 沪镍主连
        {"锡",   "nf_SN0"},   // 沪锡主连
        {"铅",   "nf_PB0"},   // 沪铅主连
        {"原油", "nf_SC0"},   // 原油主力
        {"豆粕", "nf_M0"},    // 豆粕主力
        {"棕榈油", "nf_P0"},  // 棕榈油主力
        {"玉米", "nf_C0"},    // 玉米主力
        {"白糖", "nf_SR0"},   // 白糖主力
        {"棉花", "nf_CF0"},   // 棉花主力
        {"PTA",  "nf_TA0"},   // PTA主力
        {"甲醇", "nf_MA0"},   // 甲醇主力
        {"铁矿石", "nf_I0"}, // 铁矿石主力
        {"螺纹钢", "nf_RB0"},// 螺纹钢主力
        {"热轧卷板", "nf_HC0"},// 热卷主力
        {"橡胶", "nf_RU0"},   // 橡胶主力
        {"玻璃", "nf_FG0"},   // 玻璃主力
        {"纯碱", "nf_SA0"},   // 纯碱主力
    };

    /** 排除词：名称含这些词说明是股票型基金，不是商品期货基金 */
    private static final String[] COMMODITY_EXCLUDE_KEYWORDS = {
        "矿业", "资源", "有色", "采掘", "能源", "农业", "农产品",
        "新能源", "锂", "稀土", "煤炭"
    };
    private static final int FUND_RANK_SOURCE_LIMIT = 1500;
    private static final long ESTIMATE_REQUEST_DELAY_MS = 20L;
    private static final long ESTIMATE_RAW_CACHE_TTL_MS = Duration.ofSeconds(20L).toMillis();
    private static final long DAILY_LEADERS_CACHE_TTL_MS = Duration.ofMinutes(5L).toMillis();
    private static final ZoneId SHANGHAI_ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalTime MORNING_OPEN = LocalTime.of(9, 30);
    private static final LocalTime MORNING_CLOSE = LocalTime.of(11, 30);
    private static final LocalTime AFTERNOON_OPEN = LocalTime.of(13, 0);
    private static final LocalTime AFTERNOON_CLOSE = LocalTime.of(15, 0);

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final CnFundEstimateSampleService sampleService;
    private final AppProperties appProperties;

    private volatile Map<String, String> fundNameCache = null;
    private volatile Map<String, String[]> fundTypeCache = null;
    private final Map<String, CachedEstimateRaw> estimateRawCache = new LinkedHashMap<String, CachedEstimateRaw>();
    private volatile CachedDailyLeaders cachedDailyLeaders = null;

    // ── API 健康监控 ──
    private final AtomicLong estimateApiSuccessCount = new AtomicLong(0);
    private final AtomicLong estimateApiFailCount = new AtomicLong(0);
    private volatile long estimateApiLastFailTimeMs = 0L;
    private static final long HEALTH_WINDOW_MS = Duration.ofMinutes(10).toMillis();

    private static final class CachedDailyLeaders {
        private final List<DailyLeaderItem> items;
        private final long expiresAt;

        private CachedDailyLeaders(List<DailyLeaderItem> items, long expiresAt) {
            this.items = items;
            this.expiresAt = expiresAt;
        }
    }

    private static final class CachedEstimateRaw {
        private final CnFundEstimateRaw value;
        private final long expiresAt;

        private CachedEstimateRaw(CnFundEstimateRaw value, long expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }
    }

    private static final class HistoryPoint {
        private final String date;
        private final LocalDateTime dateTime;
        private final Double value;

        private HistoryPoint(String date, LocalDateTime dateTime, Double value) {
            this.date = date;
            this.dateTime = dateTime;
            this.value = value;
        }

        public String getDate() {
            return date;
        }

        public LocalDateTime getDateTime() {
            return dateTime;
        }

        public Double getValue() {
            return value;
        }
    }

    public CnMarketService(ObjectMapper objectMapper, CnFundEstimateSampleService sampleService,
                            AppProperties appProperties) {
        this.webClient = WebClient.builder()
                .codecs(c -> c.defaultCodecs().maxInMemorySize(10 * 1024 * 1024))
                .build();
        this.objectMapper = objectMapper;
        this.sampleService = sampleService;
        this.appProperties = appProperties;
    }

    private static String decodeStrict(byte[] bytes, Charset charset) throws CharacterCodingException {
        return charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
    }

    private static String readUrlAsString(String url, int timeoutMs, String userAgent, String referer, Charset... charsets) {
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
                log.warn("Failed to read url={}, status={}", url, status);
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


    private static String normalizeUtf8Bom(String s) {
        if (s == null || s.isEmpty()) return s;
        if (s.charAt(0) == '\uFEFF') {
            return s.substring(1);
        }
        return s;
    }

    public String lookupName(String code) {
        try {
            Map<String, String> cache = this.fundNameCache;
            if (cache == null) {
                cache = loadFundNameMap();
                this.fundNameCache = cache;
            }
            return cache.get(code);
        } catch (Exception e) {
            log.warn("Failed to lookup fund name for code={}", code, e);
            return null;
        }
    }

    public String readFundCodeSearchScript() {
        return readUrlAsString(appProperties.getCnFundCodeSearchUrl(), 12_000, "Mozilla/5.0", appProperties.getCnFundReferer(), StandardCharsets.UTF_8, Charset.forName("GB18030"));
    }

    public List<String> parseFundCodesFromScript(String script) {
        List<String> codes = new ArrayList<String>();
        script = normalizeUtf8Bom(script);
        if (script == null || script.isEmpty()) {
            return codes;
        }

        // fundcode_search.js 格式: var r = [["000001","HXCZHH","华夏成长混合","混合型-偏股","HUAXIACHENGZHANGHUNHE"],...]
        int start = script.indexOf("[[");
        int end = script.lastIndexOf("]]");
        if (start == -1 || end == -1 || end <= start) {
            return codes;
        }

        String content = script.substring(start + 2, end);
        String[] items = content.split("\\],\\[");

        for (String item : items) {
            String[] parts = item.split(",");
            if (parts.length < 4) {
                continue;
            }

            String code = parts[0].replace("\"", "").trim();
            String type = parts[3].replace("\"", "").trim();

            // 排除货币型、理财型、ETF、LOF 等
            if (type.contains("货币") || type.contains("理财") ||
                type.contains("ETF") || type.contains("LOF") ||
                type.contains("QDII") || type.contains("封闭")) {
                continue;
            }

            if (!code.isEmpty()) {
                codes.add(code);
            }
        }

        return codes;
    }

    public String resolveName(String assetType, String code) {
        if ("cn_fund".equals(assetType)) {
            return resolveCnFundName(code);
        }
        if ("cn_etf".equals(assetType)) {
            return resolveCnEtfName(code);
        }
        throw new IllegalArgumentException("Unsupported asset_type");
    }

    private String resolveCnFundName(String code) {
        CnFundEstimateRaw raw = getCnFundEstimateRaw(code);
        String estimateName = raw == null ? "" : safeTrim(raw.getName());
        if (!estimateName.isEmpty()) {
            return estimateName;
        }
        String fallback = lookupName(code);
        return fallback == null ? null : fallback.trim();
    }

    public String resolveCnEtfNameStrict(String code) {
        String cleaned = normalizeCnFundCode(code);
        String name = fetchCnEtfName("0." + cleaned);
        if (name.isEmpty()) {
            name = fetchCnEtfName("1." + cleaned);
        }
        return name;
    }

    private String resolveCnEtfName(String code) {
        String cleaned = normalizeCnFundCode(code);
        String name = resolveCnEtfNameStrict(cleaned);
        if (!name.isEmpty()) {
            return name;
        }
        String fallback = lookupName(cleaned);
        return fallback == null ? null : fallback.trim();
    }

    private Map<String, String> loadFundNameMap() {
        String url = appProperties.getCnFundCodeSearchUrl();
        String body = readUrlAsString(url, 10_000, "Mozilla/5.0", appProperties.getCnFundReferer(), StandardCharsets.UTF_8, Charset.forName("GB18030"));
        body = normalizeUtf8Bom(body);

        Map<String, String> map = new LinkedHashMap<String, String>();
        if (body == null) return map;
        int start = body.indexOf("[[");
        int end = body.lastIndexOf("]]");
        if (start < 0 || end < 0 || end < start) return map;
        String content = body.substring(start, end + 2);
        try {
            JsonNode arr = objectMapper.readTree(content);
            for (JsonNode item : arr) {
                if (item.isArray() && item.size() >= 3) {
                    String fundCode = item.get(0).asText("");
                    String fundName = item.get(2).asText("");
                    if (!fundCode.isEmpty() && !fundName.isEmpty()) {
                        map.put(fundCode, fundName);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to parse fund name list", e);
        }
        return map;
    }

    /**
     * 从 fundcode_search.js 加载基金类型映射（code → type），如 "商品"、"混合型-偏股" 等。
     * 使用独立缓存，与 fundNameCache 共享同一数据源但解析不同字段。
     */
    private Map<String, String[]> loadFundTypeMap() {
        String url = appProperties.getCnFundCodeSearchUrl();
        String body = readUrlAsString(url, 10_000, "Mozilla/5.0", appProperties.getCnFundReferer(), StandardCharsets.UTF_8, Charset.forName("GB18030"));
        body = normalizeUtf8Bom(body);

        Map<String, String[]> map = new LinkedHashMap<String, String[]>();
        if (body == null) return map;
        int start = body.indexOf("[[");
        int end = body.lastIndexOf("]]");
        if (start < 0 || end < 0 || end < start) return map;
        String content = body.substring(start, end + 2);
        try {
            JsonNode arr = objectMapper.readTree(content);
            for (JsonNode item : arr) {
                if (item.isArray() && item.size() >= 4) {
                    String fundCode = item.get(0).asText("");
                    String fundName = item.get(2).asText("");
                    String fundType = item.get(3).asText("");
                    if (!fundCode.isEmpty()) {
                        map.put(fundCode, new String[]{fundName, fundType});
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to parse fund type list", e);
        }
        return map;
    }

    /**
     * 判断基金是否为"商品"型（东方财富 fundcode_search.js 中 type="商品"）。
     * 这是权威数据源分类，比名称关键词匹配更可靠。
     */
    boolean isCommodityFund(String code) {
        String cleaned = normalizeCnFundCode(code);
        if (cleaned == null || cleaned.isEmpty()) return false;
        try {
            Map<String, String[]> cache = this.fundTypeCache;
            if (cache == null) {
                cache = loadFundTypeMap();
                this.fundTypeCache = cache;
            }
            String[] info = cache.get(cleaned);
            return info != null && "商品".equals(info[1]);
        } catch (Exception e) {
            log.warn("Failed to check fund type for code={}", code, e);
            return false;
        }
    }

    /**
     * 判断基金是否为 QDII 型。
     * 检查 fundcode_search.js 中 type 含 "QDII"，或基金名称含 "QDII"。
     * 部分 QDII 基金的 type 是"指数型-海外股票"而非"QDII-xxx"，需要额外检查名称。
     */
    boolean isQDIIFund(String code, String fundName) {
        String cleaned = normalizeCnFundCode(code);
        if (cleaned == null || cleaned.isEmpty()) return false;
        // 先检查名称中是否含 QDII（最直接的判断）
        String name = safeTrim(fundName);
        if (name.toUpperCase().contains("QDII")) {
            return true;
        }
        // 再检查 fundcode_search.js 中的 type 字段
        try {
            Map<String, String[]> cache = this.fundTypeCache;
            if (cache == null) {
                cache = loadFundTypeMap();
                this.fundTypeCache = cache;
            }
            String[] info = cache.get(cleaned);
            return info != null && info[1] != null && info[1].contains("QDII");
        } catch (Exception e) {
            log.warn("Failed to check QDII fund type for code={}", code, e);
            return false;
        }
    }

    /**
     * 根据 QDII 基金名称匹配对应的海外指数 Sina 代码。
     * 返回 Sina 全球指数代码（如 b_SENSEX, b_NIFTY），无法匹配返回 null。
     */
    String resolveQDIIIndexCode(String fundName) {
        String result = matchQDIIIndexByKeywords(safeTrim(fundName));
        return result;
    }

    /**
     * 带 fundcode_search.js + fundgz 名称回退的 QDII 指数解析。
     * 当 resolvedName 不含关键词时，尝试从外部数据源获取完整名称再匹配。
     */
    String resolveQDIIIndexCodeWithFallback(String code, String fundName) {
        String result = matchQDIIIndexByKeywords(safeTrim(fundName));
        if (result != null) {
            return result;
        }
        // 名称匹配失败，从 fundcode_search.js 获取标准全称再匹配
        String cleaned = normalizeCnFundCode(code);
        if (cleaned == null || cleaned.isEmpty()) return null;
        try {
            Map<String, String[]> cache = this.fundTypeCache;
            if (cache == null) {
                cache = loadFundTypeMap();
                this.fundTypeCache = cache;
            }
            String[] info = cache.get(cleaned);
            if (info != null && info[0] != null && !info[0].isEmpty()) {
                result = matchQDIIIndexByKeywords(info[0]);
            }
        } catch (Exception e) {
            log.warn("Failed QDII index fallback for code={}", code, e);
        }
        return result;
    }

    private String matchQDIIIndexByKeywords(String name) {
        if (name.isEmpty()) return null;
        String upper = name.toUpperCase();
        // 印度基金 → Sensex 或 Nifty
        if (upper.contains("印度")) return "b_SENSEX";
        // 标普油气基金 → S&P Oil & Gas Index
        if (upper.contains("标普油气") || upper.contains("油气") || upper.contains("石油")) return "b_SPSIOP";
        // 恒生科技基金不走这里，因为恒生科技≠恒生指数，fundgz 估值更准确
        if (upper.contains("恒生科技")) return null;
        // 恒生指数 / 港股 → 恒生指数
        if (upper.contains("恒生") || upper.contains("港股")) return "b_HSI";
        // 美国基金 → 标普500
        if (upper.contains("美国") || upper.contains("标普") || upper.contains("S&P")) return "b_SPX";
        // 日本基金 → 日经225
        if (upper.contains("日本") || upper.contains("日经")) return "b_NKY";
        // 越南基金
        if (upper.contains("越南")) return "b_VNINDEX";
        // 韩国基金
        if (upper.contains("韩国")) return "b_KOSPI";
        // 德国基金
        if (upper.contains("德国")) return "b_DAX";
        // 英国基金
        if (upper.contains("英国")) return "b_FTSE";
        return null;
    }

    /**
     * 从 Sina 获取全球指数当日涨跌幅。
     * Sina 格式: "指数名称,当前价,涨跌点,涨跌幅%,..."
     */
    private Double fetchSinaGlobalIndexChange(String indexCode) {
        try {
            String url = "https://hq.sinajs.cn/list=" + indexCode;
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .header("Referer", "https://finance.sina.com.cn/")
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(8));
            if (body == null || body.isEmpty()) return null;
            int qStart = body.indexOf("\"");
            int qEnd = body.lastIndexOf("\"");
            if (qStart < 0 || qEnd <= qStart) return null;
            String content = body.substring(qStart + 1, qEnd);
            if (content.isEmpty()) return null;
            String[] parts = content.split(",");
            // 格式: "名称,当前价,涨跌点,涨跌幅%,..."
            if (parts.length < 4) return null;
            return Double.parseDouble(parts[3].trim());
        } catch (Exception e) {
            log.warn("Failed to fetch global index change for {}", indexCode, e);
            return null;
        }
    }

    /**
     * 根据板块名称匹配对应的 Sina 行情代码（期货主力连续或全球指数）。
     * 用于获取板块实时涨跌幅。无法匹配返回 null。
     */
    String resolveSectorIndexCode(String sectorBoard) {
        String sector = safeTrim(sectorBoard);
        if (sector.isEmpty()) return null;
        // 商品期货板块
        if (sector.contains("白银")) return "nf_AG0";
        if (sector.contains("黄金")) return "nf_AU0";
        if (sector.contains("原油") || sector.contains("能源")) return "nf_SC0";
        if (sector.contains("有色金属") || sector.contains("有色")) return "nf_AL0";
        if (sector.contains("铜")) return "nf_CU0";
        if (sector.contains("豆粕")) return "nf_M0";
        if (sector.contains("铁矿")) return "nf_I0";
        if (sector.contains("螺纹")) return "nf_RB0";
        // 海外指数板块
        if (sector.contains("标普油气") || sector.contains("油气")) return "b_SPSIOP";
        if (sector.contains("印度")) return "b_SENSEX";
        if (sector.contains("恒生科技") || sector.contains("恒生") || sector.contains("港股")) return "b_HSI";
        if (sector.contains("纳斯达克") || sector.contains("纳指")) return "b_SPX";
        if (sector.contains("标普")) return "b_SPX";
        if (sector.contains("美国") || sector.contains("美股")) return "b_SPX";
        if (sector.contains("日本") || sector.contains("日经")) return "b_NKY";
        if (sector.contains("韩国")) return "b_KOSPI";
        if (sector.contains("越南")) return "b_VNINDEX";
        if (sector.contains("德国")) return "b_DAX";
        if (sector.contains("英国")) return "b_FTSE";
        return null;
    }

    /**
     * 获取板块实时涨跌幅。支持商品期货和海外指数。
     */
    public Double fetchSectorChangePct(String sectorBoard) {
        String indexCode = resolveSectorIndexCode(sectorBoard);
        if (indexCode == null) return null;
        if (indexCode.startsWith("nf_")) {
            // 商品期货
            Map<String, Double> futures = fetchSinaFuturesQuote(indexCode);
            return futures == null ? null : futures.get("changePct");
        }
        // 海外指数
        return fetchSinaGlobalIndexChange(indexCode);
    }

    public List<DailyValuePoint> getCnFundDailyValueSeries(String code) {
        String cleaned = normalizeCnFundCode(code);
        List<DailyValuePoint> values = new ArrayList<DailyValuePoint>();
        for (HistoryPoint point : getCnFundHistorySeries(cleaned)) {
            if (point.getDateTime() == null || point.getValue() == null) {
                continue;
            }
            values.add(new DailyValuePoint(point.getDateTime().toLocalDate(), point.getValue()));
        }
        return values;
    }

    public List<DailyValuePoint> getCnEtfDailyValueSeries(String code) {
        String cleaned = normalizeCnFundCode(code);
        List<DailyValuePoint> values = fetchEtfKlineSeries("0." + cleaned);
        if (values.isEmpty()) {
            values = fetchEtfKlineSeries("1." + cleaned);
        }
        return values;
    }

    public List<Double> getCnFundHistory(String code) {
        List<Double> values = new ArrayList<Double>();
        for (HistoryPoint point : getCnFundHistorySeries(code)) {
            if (point.getValue() != null) {
                values.add(point.getValue());
            }
        }
        return values;
    }

    private List<HistoryPoint> getCnFundHistorySeries(String code) {
        String url = appProperties.getCnFundHistoryUrl().replace("{code}", code) + "?v=" + System.currentTimeMillis();
        List<HistoryPoint> values = new ArrayList<HistoryPoint>();
        try {
            String body = readUrlAsString(url, 10_000, "Mozilla/5.0", appProperties.getCnFundReferer(), StandardCharsets.UTF_8, Charset.forName("GB18030"));
            body = normalizeUtf8Bom(body);
            if (body == null || body.isEmpty()) return values;

            String marker = "Data_netWorthTrend = ";
            int start = body.indexOf(marker);
            if (start < 0) {
                return values;
            }
            start += marker.length();
            int end = body.indexOf(";", start);
            if (end < 0) {
                return values;
            }
            String content = body.substring(start, end).trim();
            JsonNode list = objectMapper.readTree(content);
            if (list.isArray()) {
                for (JsonNode item : list) {
                    long ts = item.path("x").asLong(0L);
                    Double nav = item.path("y").isNumber() ? item.path("y").asDouble() : safeDouble(item.path("y").asText(""));
                    if (ts <= 0L || nav == null) {
                        continue;
                    }
                    LocalDateTime dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(ts), SHANGHAI_ZONE);
                    values.add(new HistoryPoint(dt.toLocalDate().toString(), dt, nav));
                }
            }
        } catch (Exception e) {
            log.warn("Failed to parse CN fund history for code={}", code, e);
        }
        return values;
    }

    public Double getCnFundEstimateChange(String code) {
        CnFundEstimateRaw raw = getCnFundEstimateRaw(code);
        if (raw == null) return null;
        return safeDouble(raw.getGszzl());
    }

    public CnFundEstimateResponse getCnFundEstimate(String code) {
        String cleaned = normalizeCnFundCode(code);
        CnFundEstimateRaw raw = getCnFundEstimateRaw(cleaned);
        if (raw == null) {
            throw new IllegalArgumentException("未获取到估值数据");
        }

        CnFundEstimateResponse resp = new CnFundEstimateResponse();
        resp.setCode(cleaned);
        String name = safeTrim(raw.getName());
        if (name.isEmpty()) {
            String fallback = lookupName(cleaned);
            name = fallback == null ? "" : fallback.trim();
        }
        resp.setName(name.isEmpty() ? cleaned : name);
        resp.setLastNavDate(raw.getJzrq());
        resp.setLastNav(safeDouble(raw.getDwjz()));
        resp.setEstimateNav(safeDouble(raw.getGsz()));
        resp.setEstimateChangePct(safeDouble(raw.getGszzl()));
        resp.setEstimateTime(raw.getGztime());
        return resp;
    }

    public DailyLeadersResponse getDailyLeaders() {
        DailyLeadersResponse response = new DailyLeadersResponse();
        List<DailyLeaderItem> items = fetchFullMarketFundLeaders();
        response.setGainers(topFundLeaders(items, true));
        response.setLosers(topFundLeaders(items, false));
        response.setUpdatedAt(LocalDateTime.now());
        return response;
    }

    public List<DailyLeaderItem> listOpenFundUniverse() {
        return new ArrayList<DailyLeaderItem>(fetchFullMarketOpenFunds());
    }

    private List<DailyLeaderItem> fetchFullMarketFundLeaders() {
        return fetchFullMarketOpenFunds();
    }

    private List<DailyLeaderItem> fetchFullMarketOpenFunds() {
        // 优先从采样数据库获取今日所有基金的最新估值
        LocalDate today = LocalDate.now(SHANGHAI_ZONE);
        List<CnFundEstimateSampleEntity> samples = sampleService.listLatestSamplesForTradeDate(today);

        if (samples != null && !samples.isEmpty()) {
            log.info("Using {} sampled funds from database for daily leaders", samples.size());
            List<DailyLeaderItem> items = new ArrayList<DailyLeaderItem>();
            for (CnFundEstimateSampleEntity sample : samples) {
                if (sample == null || sample.getEstimateChangePct() == null) {
                    continue;
                }
                DailyLeaderItem item = new DailyLeaderItem();
                item.setCode(sample.getFundCode());
                item.setName(sample.getFundName() == null || sample.getFundName().isEmpty() ? sample.getFundCode() : sample.getFundName());
                item.setMarket("CN");
                item.setAssetTag("基金");
                item.setLatestPrice(round4Nullable(sample.getEstimateNav()));
                item.setChangePct(round2(sample.getEstimateChangePct()));
                item.setTradeDate(sample.getEstimateTime() == null ? today.toString() : sample.getEstimateTime().toString());
                items.add(item);
            }
            return items;
        }

        // 如果数据库没有采样数据，回退到实时查询（带缓存）
        log.warn("No sampled data found for today, falling back to real-time query");
        return fetchFullMarketOpenFundsFallback();
    }

    private List<DailyLeaderItem> fetchFullMarketOpenFundsFallback() {
        // 检查缓存
        CachedDailyLeaders cached = cachedDailyLeaders;
        if (cached != null && cached.expiresAt > System.currentTimeMillis()) {
            log.info("Using cached daily leaders, {} items", cached.items.size());
            return new ArrayList<DailyLeaderItem>(cached.items);
        }

        List<DailyLeaderItem> items = new ArrayList<DailyLeaderItem>();

        // 从 fundcode_search.js 获取所有基金代码列表
        String script = readUrlAsString(appProperties.getCnFundCodeSearchUrl(), 12_000, "Mozilla/5.0", appProperties.getCnFundReferer(), StandardCharsets.UTF_8, Charset.forName("GB18030"));
        script = normalizeUtf8Bom(script);
        if (script == null || script.isEmpty()) {
            return items;
        }

        int start = script.indexOf("[[");
        int end = script.lastIndexOf("]] ");
        if (end < 0) {
            end = script.lastIndexOf("]]");
        }
        if (start < 0 || end < 0 || end < start) {
            return items;
        }

        try {
            JsonNode arr = objectMapper.readTree(script.substring(start, end + 2));
            int totalCount = arr.size();
            int limit = Math.min(totalCount, FUND_RANK_SOURCE_LIMIT);

            log.info("Fetching real-time estimates for {} funds (out of {} total) to build daily leaders", limit, totalCount);

            int successCount = 0;
            int errorCount = 0;

            for (int i = 0; i < limit; i++) {
                JsonNode item = arr.get(i);
                if (item == null || !item.isArray() || item.size() < 4) {
                    continue;
                }
                String code = safeTrim(item.get(0).asText(""));
                String type = safeTrim(item.get(3).asText(""));

                // 只保留场外公募基金：排除货币/理财，以及需要证券账户的 ETF / LOF / 场内基金
                if (code.isEmpty()
                        || type.contains("货币")
                        || type.contains("理财")
                        || type.contains("ETF")
                        || type.contains("LOF")
                        || type.contains("场内")) {
                    continue;
                }

                // 添加延迟避免被限流
                if (i > 0 && i % 50 == 0) {
                    try {
                        Thread.sleep(ESTIMATE_REQUEST_DELAY_MS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                CnFundEstimateRaw raw = getCnFundEstimateRaw(code);
                DailyLeaderItem leader = mapOpenFundLeader(code, raw, type);
                if (leader != null) {
                    items.add(leader);
                    successCount++;
                } else {
                    errorCount++;
                }
            }

            log.info("Successfully fetched {} funds with real-time estimates, {} failed or no data", successCount, errorCount);

            // 缓存结果
            cachedDailyLeaders = new CachedDailyLeaders(new ArrayList<DailyLeaderItem>(items), System.currentTimeMillis() + DAILY_LEADERS_CACHE_TTL_MS);
        } catch (Exception e) {
            log.warn("Failed to build full-market open fund leaders", e);
        }

        return items;
    }

    private DailyLeaderItem mapOpenFundLeader(String code, CnFundEstimateRaw raw, String type) {
        if (raw == null) {
            return null;
        }
        Double pct = safeDouble(raw.getGszzl());
        if (pct == null) {
            return null;
        }
        DailyLeaderItem item = new DailyLeaderItem();
        item.setCode(code);
        item.setName(resolveLeaderName(code, raw));
        item.setMarket("CN");
        item.setAssetTag(type == null || type.isEmpty() ? "基金" : type);
        item.setLatestPrice(round4Nullable(safeDouble(raw.getGsz())));
        item.setChangePct(round2(pct));
        item.setTradeDate(safeTrim(raw.getGztime()));
        return item;
    }

    private List<DailyLeaderItem> fetchFullMarketEtfs() {
        List<DailyLeaderItem> items = new ArrayList<DailyLeaderItem>();
        items.addAll(fetchEtfLeadersByBoard("b:MK0021", "ETF"));
        items.addAll(fetchEtfLeadersByBoard("b:MK0022", "ETF"));
        return items;
    }

    private List<DailyLeaderItem> fetchEtfLeadersByBoard(String boardCode, String assetTag) {
        List<DailyLeaderItem> items = new ArrayList<DailyLeaderItem>();
        String url = appProperties.getCnFundRankUrl() + "?pn=1&pz=" + FUND_RANK_SOURCE_LIMIT
                + "&po=1&np=1&fltt=2&invt=2&fid=f3&fs=" + boardCode
                + "&fields=f2,f3,f12,f14";
        try {
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(10));
            if (body == null || body.isEmpty()) {
                return items;
            }
            JsonNode list = objectMapper.readTree(body).path("data").path("diff");
            if (!list.isArray()) {
                return items;
            }
            for (JsonNode node : list) {
                String code = safeTrim(node.path("f12").asText(""));
                String name = safeTrim(node.path("f14").asText(""));
                Double latestPrice = safeDouble(node.path("f2").asText(""));
                Double changePct = safeDouble(node.path("f3").asText(""));
                if (code.isEmpty() || name.isEmpty() || changePct == null) {
                    continue;
                }
                DailyLeaderItem item = new DailyLeaderItem();
                item.setCode(code);
                item.setName(name);
                item.setMarket("CN");
                item.setAssetTag(assetTag);
                item.setLatestPrice(round4Nullable(latestPrice));
                item.setChangePct(round2(changePct));
                item.setTradeDate(LocalDate.now(SHANGHAI_ZONE).toString());
                items.add(item);
            }
        } catch (Exception e) {
            log.warn("Failed to fetch ETF leaders for board={}", boardCode, e);
        }
        return items;
    }

    private String resolveLeaderName(String code, CnFundEstimateRaw raw) {
        String fromRaw = safeTrim(raw == null ? null : raw.getName());
        if (!fromRaw.isEmpty()) {
            return fromRaw;
        }
        String fallback = lookupName(code);
        return fallback == null || fallback.trim().isEmpty() ? code : fallback.trim();
    }

    private List<DailyLeaderItem> topFundLeaders(List<DailyLeaderItem> items, boolean gainers) {
        List<DailyLeaderItem> filtered = new ArrayList<DailyLeaderItem>();
        if (items == null) {
            return filtered;
        }
        Map<String, DailyLeaderItem> deduped = new LinkedHashMap<String, DailyLeaderItem>();
        for (DailyLeaderItem item : items) {
            Double pct = item == null ? null : item.getChangePct();
            String key = item == null ? "" : safeTrim(item.getCode()) + "|" + safeTrim(item.getAssetTag());
            if (pct == null || key.isEmpty()) {
                continue;
            }
            if (gainers && pct <= 0) {
                continue;
            }
            if (!gainers && pct >= 0) {
                continue;
            }
            if (!deduped.containsKey(key)) {
                deduped.put(key, item);
            }
        }
        filtered.addAll(deduped.values());
        Collections.sort(filtered, new Comparator<DailyLeaderItem>() {
            @Override
            public int compare(DailyLeaderItem a, DailyLeaderItem b) {
                Double left = a == null ? null : a.getChangePct();
                Double right = b == null ? null : b.getChangePct();
                if (left == null && right == null) return 0;
                if (left == null) return 1;
                if (right == null) return -1;
                return gainers ? Double.compare(right, left) : Double.compare(left, right);
            }
        });
        if (filtered.size() > DAILY_LEADER_LIMIT) {
            filtered = new ArrayList<DailyLeaderItem>(filtered.subList(0, DAILY_LEADER_LIMIT));
        }
        for (int i = 0; i < filtered.size(); i++) {
            filtered.get(i).setRank(i + 1);
        }
        return filtered;
    }

    private String resolveFundLeaderName(CnFundEstimateSampleEntity sample) {
        String name = safeTrim(sample == null ? null : sample.getFundName());
        if (!name.isEmpty()) {
            return name;
        }
        String fallback = lookupName(sample == null ? null : sample.getFundCode());
        return fallback == null || fallback.trim().isEmpty() ? safeTrim(sample == null ? null : sample.getFundCode()) : fallback.trim();
    }

    public CnFundTrendResponse getCnFundTrend(String code) {
        String cleaned = normalizeCnFundCode(code);
        List<HistoryPoint> history = getCnFundHistorySeries(cleaned);
        CnFundEstimateRaw raw = getCnFundEstimateRaw(cleaned);
        List<CnFundEstimateSampleEntity> intradaySamples = resolveIntradaySamples(cleaned, raw);

        String name = resolveTrendName(cleaned, raw);
        List<CnFundTrendPoint> historyPoints = buildHistoryTrendPoints(history, raw, DEFAULT_TREND_POINT_LIMIT);
        List<CnFundTrendPoint> intradayPoints = buildIntradayTrendPoints(intradaySamples);
        if (historyPoints.isEmpty() && intradayPoints.isEmpty()) {
            throw new IllegalArgumentException("未获取到走势数据");
        }

        HistoryPoint latestHistory = history.isEmpty() ? null : history.get(history.size() - 1);
        CnFundTrendResponse response = new CnFundTrendResponse();
        response.setCode(cleaned);
        response.setName(name.isEmpty() ? cleaned : name);
        response.setTradeDate(resolveTradeDate(raw, intradaySamples, latestHistory));
        response.setLastNavDate(resolveLastNavDate(raw, latestHistory));
        response.setLastNav(resolveLastNav(raw, latestHistory));
        response.setEstimateTime(raw == null ? null : safeTrim(raw.getGztime()));
        response.setEstimateNav(raw == null ? null : round4Nullable(safeDouble(raw.getGsz())));
        // 有估值即可展示涨跌参考
        response.setEstimateChangePct(safeDouble(raw == null ? null : raw.getGszzl()));
        response.setMarketStatus(resolveMarketStatus(response.getTradeDate()));
        response.setIntradayAvailable(!intradayPoints.isEmpty());
        // Count persisted sampling points (exclude possible single live estimate point)
        response.setIntradaySampleCount(intradaySamples == null ? 0 : intradaySamples.size());
        response.setIntradayPoints(intradayPoints);
        response.setHistoryPoints(historyPoints);
        response.setPoints(historyPoints);
        return response;
    }

    /**
     * 获取CN基金估值原始字段（来自 1234567 fundgz）
     */
    public CnFundEstimateRaw getCnFundEstimateRaw(String code) {
        String cleaned = normalizeCnFundCode(code);
        CachedEstimateRaw cached = readEstimateRawCache(cleaned);
        if (cached != null) {
            return cached.value;
        }
        String url = appProperties.getCnFundEstimateUrl().replace("{code}", cleaned);
        String body = readUrlAsString(url, 8_000, "Mozilla/5.0", appProperties.getCnFundReferer(), StandardCharsets.UTF_8, Charset.forName("GB18030"));
        if (body == null) {
            recordEstimateApiFailure();
            writeEstimateRawCache(cleaned, null);
            return null;
        }
        body = normalizeUtf8Bom(body);
        try {
            int start = body.indexOf('{');
            int end = body.lastIndexOf('}');
            if (start < 0 || end < 0) {
                recordEstimateApiFailure();
                writeEstimateRawCache(cleaned, null);
                return null;
            }
            CnFundEstimateRaw raw = objectMapper.readValue(body.substring(start, end + 1), CnFundEstimateRaw.class);
            estimateApiSuccessCount.incrementAndGet();
            writeEstimateRawCache(cleaned, raw);
            return raw;
        } catch (Exception e) {
            log.warn("Failed to get CN fund estimate raw for code={}", cleaned, e);
            recordEstimateApiFailure();
            writeEstimateRawCache(cleaned, null);
            return null;
        }
    }

    private void recordEstimateApiFailure() {
        estimateApiFailCount.incrementAndGet();
        estimateApiLastFailTimeMs = System.currentTimeMillis();
    }

    /**
     * 获取 fundgz 估值 API 健康状态。
     * 返回值："healthy" / "degraded" / "unavailable"
     */
    public String getEstimateApiHealth() {
        long now = System.currentTimeMillis();
        long recentFails = 0;
        // 简易滑动窗口：统计最近 HEALTH_WINDOW_MS 内的失败次数
        if (estimateApiLastFailTimeMs > 0 && (now - estimateApiLastFailTimeMs) < HEALTH_WINDOW_MS) {
            recentFails = estimateApiFailCount.get();
        }
        long total = estimateApiSuccessCount.get() + estimateApiFailCount.get();
        if (total == 0) {
            return "healthy";
        }
        double failRate = (double) estimateApiFailCount.get() / total;
        if (recentFails == 0 && failRate < 0.3) {
            return "healthy";
        }
        if (failRate < 0.7) {
            return "degraded";
        }
        return "unavailable";
    }

    private synchronized CachedEstimateRaw readEstimateRawCache(String code) {
        CachedEstimateRaw cached = estimateRawCache.get(code);
        if (cached == null) {
            return null;
        }
        if (cached.expiresAt < System.currentTimeMillis()) {
            estimateRawCache.remove(code);
            return null;
        }
        return cached;
    }

    private synchronized void writeEstimateRawCache(String code, CnFundEstimateRaw raw) {
        estimateRawCache.put(code, new CachedEstimateRaw(raw, System.currentTimeMillis() + ESTIMATE_RAW_CACHE_TTL_MS));
    }

    /**
     * 获取CN ETF实时行情（最新价和涨跌幅）
     */
    public Map<String, Double> getCnEtfSpot(String code) {
        Map<String, Double> result = new LinkedHashMap<String, Double>();
        try {
            JsonNode data = fetchCnEtfQuoteData(code, "f43,f170");
            if (data == null) {
                return result;
            }

            Double price = safeDouble(data.path("f43").asText(""));
            Double changePct = safeDouble(data.path("f170").asText(""));
            if (price != null) result.put("price", price / 1000.0);
            if (changePct != null) result.put("changePct", changePct / 100.0);
        } catch (Exception e) {
            log.warn("Failed to get CN ETF spot for code={}", code, e);
        }
        return result;
    }

    /**
     * 通过 Sina API 获取 CN 场内基金（LOF等）实时行情。
     * push2 在收盘后返回空时，Sina 仍可返回当日收盘数据。
     * 返回 {"price": 当前价, "changePct": 涨跌幅, "prevClose": 昨收}
     */
    private Map<String, Double> fetchSinaCnFundQuote(String code) {
        Map<String, Double> result = new LinkedHashMap<String, Double>();
        String prefix = "sz" + code;
        try {
            String url = "https://hq.sinajs.cn/list=" + prefix;
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .header("Referer", "https://finance.sina.com.cn/")
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(8));
            if (body == null || body.isEmpty()) {
                return result;
            }
            // 格式: var hq_str_sz161226="名称,今开,昨收,当前价,最高,最低,..."
            int qStart = body.indexOf("\"");
            int qEnd = body.lastIndexOf("\"");
            if (qStart < 0 || qEnd <= qStart) {
                return result;
            }
            String content = body.substring(qStart + 1, qEnd);
            if (content.isEmpty()) {
                return result;
            }
            String[] parts = content.split(",");
            if (parts.length < 4) {
                return result;
            }
            double prevClose = Double.parseDouble(parts[2]);  // 昨收
            double current = Double.parseDouble(parts[3]);     // 当前价/收盘价
            if (prevClose <= 0 || current <= 0) {
                return result;
            }
            double changePct = Math.round((current / prevClose - 1.0) * 10000.0) / 100.0;
            result.put("price", current);
            result.put("changePct", changePct);
            result.put("prevClose", prevClose);
        } catch (Exception e) {
            log.warn("Failed to get Sina quote for code={}", code, e);
        }
        return result;
    }

    /**
     * 通过 Sina 期货接口获取商品期货实时行情（如沪银主连 AG0）。
     * 返回 {"price": 最新价, "changePct": 涨跌幅, "prevClose": 昨结算/昨收}
     */
    private Map<String, Double> fetchSinaFuturesQuote(String futuresCode) {
        Map<String, Double> result = new LinkedHashMap<String, Double>();
        try {
            String url = "https://hq.sinajs.cn/list=" + futuresCode;
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .header("Referer", "https://finance.sina.com.cn/")
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(8));
            if (body == null || body.isEmpty()) {
                return result;
            }
            int qStart = body.indexOf("\"");
            int qEnd = body.lastIndexOf("\"");
            if (qStart < 0 || qEnd <= qStart) {
                return result;
            }
            String content = body.substring(qStart + 1, qEnd);
            if (content.isEmpty()) {
                return result;
            }
            String[] parts = content.split(",");
            if (parts.length < 10) {
                return result;
            }
            // Sina 期货格式: 名称,持仓量,开盘,最高,最低,最新,买价,卖价,最新价,昨收,昨结算,...
            double current = Double.parseDouble(parts[5]);    // 最新价
            double prevClose = Double.parseDouble(parts[9]);  // 昨收/昨结算
            if (prevClose <= 0 || current <= 0) {
                return result;
            }
            double changePct = Math.round((current / prevClose - 1.0) * 10000.0) / 100.0;
            result.put("price", current);
            result.put("changePct", changePct);
            result.put("prevClose", prevClose);
        } catch (Exception e) {
            log.warn("Failed to get Sina futures quote for code={}", futuresCode, e);
        }
        return result;
    }

    /**
     * 根据基金名称识别底层期货品种代码，无匹配返回 null。
     * 通过名称关键词匹配 + 排除词过滤，自动识别商品型基金。
     */
    String resolveFuturesCode(String fundCode, String fundName) {
        String name = safeTrim(fundName).toUpperCase();
        if (name.isEmpty()) return null;

        // 排除词过滤：名称含 "矿业""资源""有色" 等说明是股票型基金
        for (String exclude : COMMODITY_EXCLUDE_KEYWORDS) {
            if (name.contains(exclude.toUpperCase())) {
                return null;
            }
        }

        // 关键词匹配：按长度降序排列，优先匹配更精确的词（如"原油"优先于"油"）
        for (String[] entry : COMMODITY_KEYWORDS) {
            if (name.contains(entry[0].toUpperCase())) {
                return entry[1];
            }
        }
        return null;
    }

    private JsonNode fetchCnEtfQuoteData(String code, String fields) {
        JsonNode data = fetchCnEtfQuoteDataBySecid("0." + code, fields);
        if (data == null) {
            data = fetchCnEtfQuoteDataBySecid("1." + code, fields);
        }
        return data;
    }

    private JsonNode fetchCnEtfQuoteDataBySecid(String secid, String fields) {
        String url = appProperties.getCnQuoteUrl() + "?secid=" + secid
                + "&fields=" + fields + "&ut=fa5fd1943c7b386f172d6893dbbd1";
        try {
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(8));
            if (body == null) {
                return null;
            }
            JsonNode root = objectMapper.readTree(body);
            JsonNode data = root.path("data");
            if (data.isMissingNode() || data.isNull()) {
                return null;
            }
            return data;
        } catch (Exception e) {
            log.warn("Failed to get CN ETF quote for secid={}", secid, e);
            return null;
        }
    }

    private String fetchCnEtfName(String secid) {
        JsonNode data = fetchCnEtfQuoteDataBySecid(secid, "f58");
        if (data == null) {
            return "";
        }
        return safeTrim(data.path("f58").asText(""));
    }

    /**
     * 获取CN ETF历史收盘价
     */
    public List<Double> getCnEtfHistory(String code) {
        List<Double> values = fetchEtfKline("0." + code);
        if (values.isEmpty()) {
            values = fetchEtfKline("1." + code);
        }
        return values;
    }

    private List<DailyValuePoint> fetchEtfKlineSeries(String secid) {
        String url = appProperties.getCnKlineUrl() + "?secid=" + secid
                + "&fields1=f1,f2,f3,f4,f5,f6&fields2=f51,f52,f53,f54,f55,f56,f57&klt=101&fqt=1&end=20500101&lmt=300"
                + "&ut=fa5fd1943c7b386f172d6893dbbd1";
        List<DailyValuePoint> values = new ArrayList<DailyValuePoint>();
        try {
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(10));
            if (body == null) return values;
            JsonNode root = objectMapper.readTree(body);
            JsonNode klines = root.path("data").path("klines");
            if (klines.isArray()) {
                for (JsonNode line : klines) {
                    String[] parts = line.asText("").split(",");
                    if (parts.length >= 3) {
                        LocalDate date = safeDate(parts[0]);
                        Double close = safeDouble(parts[2]);
                        if (date != null && close != null) {
                            values.add(new DailyValuePoint(date, close));
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to get ETF kline for secid={}", secid, e);
        }
        return values;
    }

    private List<Double> fetchEtfKline(String secid) {
        List<Double> values = new ArrayList<Double>();
        for (DailyValuePoint point : fetchEtfKlineSeries(secid)) {
            if (point.getValue() != null) {
                values.add(point.getValue());
            }
        }
        return values;
    }

    public Map<String, Object> getMarketSnapshot(String assetType, String code, String name) {
        String resolvedName = safeTrim(name);
        if (resolvedName.isEmpty()) {
            String lookedUp = resolveName(assetType, code);
            resolvedName = (lookedUp != null && !lookedUp.isEmpty()) ? lookedUp : code;
        }

        Map<String, Object> snapshot = new LinkedHashMap<String, Object>();
        snapshot.put("code", code);
        snapshot.put("name", resolvedName);
        snapshot.put("asset_type", assetType);
        snapshot.put("market", "CN");
        snapshot.put("currency", "CNY");
        snapshot.put("updated_at", LocalDateTime.now());

        if ("cn_etf".equals(assetType)) {
            Map<String, Double> spot = getCnEtfSpot(code);
            Double latestPrice = spot.get("price");
            Double dayChangePct = spot.get("changePct");
            snapshot.put("latest_price_or_nav", latestPrice);
            snapshot.put("day_change_pct", dayChangePct);

            List<Double> history = getCnEtfHistory(code);
            Map<String, Double> returns = calcPeriodReturns(history);
            snapshot.putAll(returns);
            snapshot.put("data_source", "eastmoney_etf");
            snapshot.put("value_type", "realtime_price");
            snapshot.put("change_type", "market_change");
            snapshot.put("display_value_label", "场内实时价");
            snapshot.put("display_change_label", "实时涨跌");
            snapshot.put("data_source_label", "东方财富 ETF 行情");
            snapshot.put("data_disclaimer", "中国 ETF 使用场内实时价格与涨跌幅。非交易时段显示最近一次可用行情。");
            snapshot.put("reference_date", null);
            snapshot.put("possibly_delayed", Boolean.FALSE);
            snapshot.put("pricing_usable_for_trade", latestPrice != null && latestPrice > 0d);
        } else {
            List<HistoryPoint> historySeries = getCnFundHistorySeries(code);
            List<Double> history = toHistoryValues(historySeries);
            HistoryPoint latestHistory = historySeries.isEmpty() ? null : historySeries.get(historySeries.size() - 1);
            CnFundEstimateRaw raw = getCnFundEstimateRaw(code);
            List<CnFundEstimateSampleEntity> intradaySamples = resolveIntradaySamples(code, raw);
            boolean hasIntradayTrend = intradaySamples != null && !intradaySamples.isEmpty();
            Double lastNav = resolveLastNav(raw, latestHistory);
            Double estimateNav = raw == null ? null : safeDouble(raw.getGsz());
            Double estimateChange = raw == null ? null : safeDouble(raw.getGszzl());
            boolean estimateChangeAvailable = estimateChange != null;
            // 有估值数据即可展示涨跌；盘中趋势采样仅影响走势曲线，不限制涨跌显示
            boolean estimateChangeUsable = estimateChangeAvailable;
            String lastNavDate = resolveLastNavDate(raw, latestHistory);
            Double lastNavChangePct = calcLatestHistoryChangePct(historySeries);

            // QDII 基金优先用 Sina 海外指数涨跌（fundgz 对 QDII 估值要么空要么严重过时），
            // 非 QDII 基金用 fundgz 估值。
            // QDII 且有指数映射 → 跳过 fundgz，走指数路径；
            // QDII 无指数映射或非 QDII → 有 fundgz 就用 fundgz。
            boolean _isQdii = isQDIIFund(code, resolvedName);
            String _qdiiIdx = _isQdii ? resolveQDIIIndexCodeWithFallback(code, resolvedName) : null;
            String qdiiIndexCode = _qdiiIdx;
            if (estimateNav != null && qdiiIndexCode == null) {
                snapshot.put("latest_price_or_nav", round4Nullable(estimateNav));
                snapshot.put("day_change_pct", estimateChangeUsable ? estimateChange : null);
                snapshot.put("data_source", "eastmoney_fund_estimate");
                snapshot.put("value_type", "estimate_nav");
                snapshot.put("change_type", estimateChangeUsable ? "estimate_change" : "none");
                snapshot.put("display_value_label", "预估净值");
                snapshot.put("display_change_label", estimateChangeUsable ? "预估涨跌" : "暂无当日涨跌");
                snapshot.put("data_source_label", hasIntradayTrend ? "天天基金盘中估值" : "天天基金单点估值");
                snapshot.put("data_disclaimer", estimateChangeUsable
                        ? "中国基金盘中展示的是第三方预估净值，仅供参考；正式净值以基金公司披露为准。"
                        : "当前展示的是第三方基金单点预估净值，仅供参考；因缺少足够的当日盘中样本，暂不展示今日涨跌参考。正式净值以基金公司披露为准。");
                snapshot.put("reference_date", safeTrim(raw.getGztime()));
                snapshot.put("possibly_delayed", Boolean.FALSE);
                snapshot.put("pricing_usable_for_trade", Boolean.TRUE);
            } else {
                // fundgz 无估值（LOF/部分QDII等）
                // 先用权威数据源（fundcode_search.js type="商品"）判断是否为商品型基金
                // 再用名称关键词匹配具体期货品种代码
                String futuresCode = isCommodityFund(code) ? resolveFuturesCode(code, resolvedName) : null;
                Map<String, Double> futuresSpot = futuresCode != null ? fetchSinaFuturesQuote(futuresCode) : null;
                Double futuresPrice = futuresSpot != null ? futuresSpot.get("price") : null;
                Double futuresChangePct = futuresSpot != null ? futuresSpot.get("changePct") : null;
                if (futuresPrice != null && futuresPrice > 0d) {
                    snapshot.put("latest_price_or_nav", round4Nullable(futuresPrice));
                    snapshot.put("day_change_pct", futuresChangePct);
                    snapshot.put("data_source", "sina_futures");
                    snapshot.put("value_type", "futures_price");
                    snapshot.put("change_type", futuresChangePct != null ? "market_change" : "none");
                    snapshot.put("display_value_label", "标的期货价");
                    snapshot.put("display_change_label", futuresChangePct != null ? "当日涨跌" : "暂无当日涨跌");
                    snapshot.put("data_source_label", "新浪期货行情");
                    snapshot.put("data_disclaimer", "该商品型基金展示底层期货标的当日行情，仅供参考；基金实际净值以基金公司披露为准。");
                    snapshot.put("reference_date", null);
                    snapshot.put("possibly_delayed", Boolean.FALSE);
                    snapshot.put("pricing_usable_for_trade", Boolean.TRUE);
                } else {
                // 无期货映射或期货无数据，尝试 push2 场内实时行情
                Map<String, Double> spot = getCnEtfSpot(code);
                Double spotPrice = spot.get("price");
                Double spotChangePct = spot.get("changePct");
                if (spotPrice != null && spotPrice > 0d) {
                    snapshot.put("latest_price_or_nav", round4Nullable(spotPrice));
                    snapshot.put("day_change_pct", spotChangePct);
                    snapshot.put("data_source", "eastmoney_push2_fund");
                    snapshot.put("value_type", "realtime_price");
                    snapshot.put("change_type", spotChangePct != null ? "market_change" : "none");
                    snapshot.put("display_value_label", "场内实时价");
                    snapshot.put("display_change_label", spotChangePct != null ? "实时涨跌" : "暂无当日涨跌");
                    snapshot.put("data_source_label", "东方财富场内行情");
                    snapshot.put("data_disclaimer", "该基金无第三方盘中估值，当前展示场内实时交易价格（如有），仅供参考。");
                    snapshot.put("reference_date", null);
                    snapshot.put("possibly_delayed", Boolean.FALSE);
                    snapshot.put("pricing_usable_for_trade", Boolean.TRUE);
                } else {
                    // push2 也无数据（收盘后等），尝试 Sina 场内行情（收盘后仍可用）
                    Map<String, Double> sinaSpot = fetchSinaCnFundQuote(code);
                    Double sinaPrice = sinaSpot.get("price");
                    Double sinaChangePct = sinaSpot.get("changePct");
                    if (sinaPrice != null && sinaPrice > 0d) {
                        snapshot.put("latest_price_or_nav", round4Nullable(sinaPrice));
                        snapshot.put("day_change_pct", sinaChangePct);
                        snapshot.put("data_source", "sina_fund_quote");
                        snapshot.put("value_type", "realtime_price");
                        snapshot.put("change_type", sinaChangePct != null ? "market_change" : "none");
                        snapshot.put("display_value_label", "场内实时价");
                        snapshot.put("display_change_label", sinaChangePct != null ? "当日涨跌" : "暂无当日涨跌");
                        snapshot.put("data_source_label", "新浪场内行情");
                        snapshot.put("data_disclaimer", "该基金无第三方盘中估值，当前展示场内交易价格（如有），仅供参考。");
                        snapshot.put("reference_date", null);
                        snapshot.put("possibly_delayed", Boolean.FALSE);
                        snapshot.put("pricing_usable_for_trade", Boolean.TRUE);
                    } else {
                        // Sina 也无数据，QDII 基金用对应海外市场指数涨跌估算当日变化
                        // 复用外层已计算的 qdiiIndexCode
                        // 但如果 fundgz 无数据且最近净值足够新鲜，直接用最近净值更准确
                        // （海外指数不含汇率影响，对部分 QDII 如印度基金偏差较大）
                        boolean useQdiiIndex = qdiiIndexCode != null;
                        if (useQdiiIndex && estimateNav == null && lastNavDate != null) {
                            long navAge = daysBetweenDates(lastNavDate, LocalDate.now(ZoneId.of("Asia/Shanghai")).toString());
                            if (navAge >= 0 && navAge <= 3) {
                                useQdiiIndex = false; // 最近净值足够新，跳过指数代理
                            }
                        }
                        Double qdiiIndexChange = useQdiiIndex ? fetchSinaGlobalIndexChange(qdiiIndexCode) : null;
                        if (qdiiIndexChange != null) {
                            snapshot.put("latest_price_or_nav", round4Nullable(lastNav));
                            snapshot.put("day_change_pct", qdiiIndexChange);
                            snapshot.put("data_source", "sina_global_index");
                            snapshot.put("value_type", "index_estimate");
                            snapshot.put("change_type", "market_change");
                            snapshot.put("display_value_label", "最新净值");
                            snapshot.put("display_change_label", "关联指数涨跌");
                            snapshot.put("data_source_label", "新浪全球指数");
                            snapshot.put("data_disclaimer", "该QDII基金无盘中估值，当前展示关联海外市场指数当日涨跌作为参考，基金实际净值以基金公司披露为准。");
                            snapshot.put("reference_date", lastNavDate);
                            snapshot.put("possibly_delayed", Boolean.TRUE);
                            snapshot.put("pricing_usable_for_trade", Boolean.FALSE);
                        } else {
                        // 无指数映射或指数无数据，尝试 K 线获取今日收盘价
                        Double[] klineClose = fetchLatestKlineClose(code);
                        if (klineClose != null) {
                            snapshot.put("latest_price_or_nav", round4Nullable(klineClose[0]));
                            snapshot.put("day_change_pct", klineClose[1]);
                            snapshot.put("data_source", "eastmoney_kline_fund");
                            snapshot.put("value_type", "official_nav");
                            snapshot.put("change_type", "market_change");
                            snapshot.put("display_value_label", "最新净值");
                            snapshot.put("display_change_label", "当日涨跌");
                            snapshot.put("data_source_label", "东方财富K线");
                            snapshot.put("data_disclaimer", "该基金无第三方盘中估值，当前展示最近可用收盘净值及涨跌，仅供参考。");
                            snapshot.put("reference_date", null);
                            snapshot.put("possibly_delayed", Boolean.TRUE);
                            snapshot.put("pricing_usable_for_trade", Boolean.FALSE);
                        } else if (lastNav != null) {
                            snapshot.put("latest_price_or_nav", round4Nullable(lastNav));
                            // 使用历史净值变化作为当日涨跌参考（LOF/QDII 场外无估值时）
                            snapshot.put("day_change_pct", lastNavChangePct);
                            snapshot.put("data_source", "eastmoney_fund");
                            snapshot.put("value_type", "official_nav");
                            snapshot.put("change_type", lastNavChangePct != null ? "market_change" : "none");
                            snapshot.put("display_value_label", "最新净值");
                            snapshot.put("display_change_label", lastNavChangePct != null ? "当日涨跌" : "暂无当日涨跌");
                            snapshot.put("data_source_label", "基金历史净值");
                            snapshot.put("data_disclaimer", lastNavChangePct != null
                                    ? "当前展示的是基金最近已披露净值及涨跌，仅供参考；正式净值以基金公司披露为准。"
                                    : "当前仅获取到基金最近一次已披露净值，未获取到盘中估值，因此不展示今日涨跌参考。");
                            snapshot.put("reference_date", lastNavDate);
                            snapshot.put("possibly_delayed", Boolean.FALSE);
                            snapshot.put("pricing_usable_for_trade", lastNavChangePct != null);
                        } else {
                            snapshot.put("latest_price_or_nav", null);
                            snapshot.put("day_change_pct", null);
                            snapshot.put("data_source", "fallback");
                            snapshot.put("value_type", "fallback_cost");
                            snapshot.put("change_type", "none");
                            snapshot.put("display_value_label", "兜底成本");
                            snapshot.put("display_change_label", "暂无当日涨跌");
                            snapshot.put("data_source_label", "系统兜底");
                            snapshot.put("data_disclaimer", "当前未获取到基金估值或官方净值，页面只能使用兜底显示值，不代表真实行情。");
                            snapshot.put("reference_date", null);
                            snapshot.put("possibly_delayed", Boolean.FALSE);
                            snapshot.put("pricing_usable_for_trade", Boolean.FALSE);
                        }
                        }
                    }
                }
                }
            }

            List<Double> returnSeries = buildHistoryReturnSeries(historySeries, raw);
            Map<String, Double> returns = calcPeriodReturns(returnSeries);
            snapshot.putAll(returns);
            snapshot.put("last_nav", round4Nullable(lastNav));
            snapshot.put("last_nav_date", lastNavDate);
            snapshot.put("last_nav_change_pct", round2Nullable(lastNavChangePct));
            snapshot.put("estimate_nav", round4Nullable(estimateNav));
            snapshot.put("estimate_time", raw == null ? null : safeTrim(raw.getGztime()));
        }

        return snapshot;
    }

    public static Map<String, Double> calcPeriodReturns(List<Double> values) {
        Map<String, Double> result = new LinkedHashMap<String, Double>();
        result.put("return_1w", calcReturn(values, 5));
        result.put("return_1m", calcReturn(values, 21));
        result.put("return_3m", calcReturn(values, 63));
        result.put("return_6m", calcReturn(values, 126));
        result.put("return_1y", calcReturn(values, 252));
        return result;
    }

    /**
     * 从 K 线数据获取最新收盘价和当日涨跌幅。
     * 用于 fundgz 和 push2 都无数据时的兜底（如 LOF/QDII 收盘后）。
     * 返回 [latestClose, dayChangePct]，获取失败返回 null。
     */
    private Double[] fetchLatestKlineClose(String code) {
        List<DailyValuePoint> values = fetchEtfKlineSeries("0." + code);
        if (values.isEmpty()) {
            values = fetchEtfKlineSeries("1." + code);
        }
        if (values.size() < 2) {
            return null;
        }
        DailyValuePoint latest = values.get(values.size() - 1);
        DailyValuePoint prev = values.get(values.size() - 2);
        if (latest.getValue() == null || prev.getValue() == null || prev.getValue() == 0d) {
            return null;
        }
        double close = latest.getValue();
        double changePct = Math.round((close / prev.getValue() - 1.0) * 10000.0) / 100.0;
        return new Double[]{close, changePct};
    }

    private List<CnFundEstimateSampleEntity> resolveIntradaySamples(String code, CnFundEstimateRaw raw) {
        LocalDate today = LocalDate.now(SHANGHAI_ZONE);
        LocalDate tradeDate = resolveTradeDateValue(raw);
        if (tradeDate == null) {
            CnFundEstimateSampleEntity latest = sampleService.getLatestSample(code);
            if (latest != null && today.equals(latest.getTradeDate())) {
                tradeDate = latest.getTradeDate();
            }
        }
        if (tradeDate == null || !today.equals(tradeDate)) {
            return new ArrayList<CnFundEstimateSampleEntity>();
        }
        List<CnFundEstimateSampleEntity> samples = sampleService.listIntradaySamples(code, tradeDate);
        CnFundEstimateSampleEntity liveEntity = sampleService.buildEntity(code, raw == null ? null : raw.getName(), raw);
        // Only treat as "intraday trend" when we have persisted sampling points.
        // If we have zero persisted samples, we must NOT show day change based on a single live estimate point.
        if (liveEntity != null && samples != null && !samples.isEmpty()) {
            if (isLaterThanLastSample(liveEntity, samples.get(samples.size() - 1))) {
                samples.add(liveEntity);
            }
        }
        return samples == null ? new ArrayList<CnFundEstimateSampleEntity>() : samples;
    }

    private boolean isLaterThanLastSample(CnFundEstimateSampleEntity candidate, CnFundEstimateSampleEntity last) {
        if (candidate == null) {
            return false;
        }
        if (last == null || last.getEstimateTime() == null) {
            return true;
        }
        return candidate.getEstimateTime() != null && candidate.getEstimateTime().isAfter(last.getEstimateTime());
    }

    private String resolveTrendName(String cleanedCode, CnFundEstimateRaw raw) {
        String name = raw == null ? "" : safeTrim(raw.getName());
        if (name.isEmpty()) {
            String fallback = lookupName(cleanedCode);
            name = fallback == null ? "" : fallback.trim();
        }
        return name;
    }

    private List<CnFundTrendPoint> buildHistoryTrendPoints(List<HistoryPoint> history, CnFundEstimateRaw raw, int pointLimit) {
        List<CnFundTrendPoint> points = new ArrayList<CnFundTrendPoint>();
        Double estimateNav = raw == null ? null : safeDouble(raw.getGsz());
        int maxPoints = pointLimit <= 0 ? Integer.MAX_VALUE : pointLimit;
        int historyLimit = estimateNav != null ? Math.max(maxPoints - 1, 0) : maxPoints;

        if (historyLimit > 0 && history != null && !history.isEmpty()) {
            int start = Math.max(0, history.size() - historyLimit);
            for (int i = start; i < history.size(); i++) {
                HistoryPoint curr = history.get(i);
                if (curr.getValue() == null) {
                    continue;
                }
                points.add(buildPoint(curr.getDateTime(), round4(curr.getValue()), false));
            }
        }

        if (estimateNav != null) {
            LocalDateTime estimateTime = sampleService.parseEstimateTime(raw == null ? null : raw.getGztime());
            if (estimateTime == null) {
                estimateTime = history != null && !history.isEmpty() ? history.get(history.size() - 1).getDateTime() : null;
            }
            if (estimateTime != null) {
                points.add(buildPoint(estimateTime, round4(estimateNav), true));
            }
        }
        return points;
    }

    private List<CnFundTrendPoint> buildIntradayTrendPoints(List<CnFundEstimateSampleEntity> samples) {
        List<CnFundTrendPoint> points = new ArrayList<CnFundTrendPoint>();
        if (samples == null) {
            return points;
        }
        for (CnFundEstimateSampleEntity sample : samples) {
            if (sample == null || sample.getEstimateTime() == null || sample.getEstimateNav() == null) {
                continue;
            }
            points.add(buildPoint(sample.getEstimateTime(), round4(sample.getEstimateNav()), true));
        }
        return points;
    }

    private CnFundTrendPoint buildPoint(LocalDateTime dateTime, Double value, boolean estimated) {
        CnFundTrendPoint point = new CnFundTrendPoint();
        if (dateTime != null) {
            point.setDate(dateTime.toLocalDate().toString());
            point.setTime(dateTime.toLocalTime().withSecond(0).withNano(0).toString());
            point.setTimestampMs(dateTime.atZone(SHANGHAI_ZONE).toInstant().toEpochMilli());
        }
        point.setValue(value);
        point.setEstimated(estimated);
        return point;
    }

    private LocalDate resolveTradeDateValue(CnFundEstimateRaw raw) {
        LocalDateTime estimateTime = sampleService.parseEstimateTime(raw == null ? null : raw.getGztime());
        return estimateTime == null ? null : estimateTime.toLocalDate();
    }

    private String resolveTradeDate(CnFundEstimateRaw raw, List<CnFundEstimateSampleEntity> samples, HistoryPoint latestHistory) {
        LocalDate tradeDate = resolveTradeDateValue(raw);
        if (tradeDate != null) {
            return tradeDate.toString();
        }
        if (samples != null && !samples.isEmpty() && samples.get(samples.size() - 1).getTradeDate() != null) {
            return samples.get(samples.size() - 1).getTradeDate().toString();
        }
        return latestHistory == null ? null : latestHistory.getDate();
    }

    /**
     * 计算两个日期字符串（yyyy-MM-dd）之间的日历天数差（from → to）。
     * 解析失败返回 -1。
     */
    long daysBetweenDates(String from, String to) {
        try {
            LocalDate d1 = LocalDate.parse(from);
            LocalDate d2 = LocalDate.parse(to);
            return java.time.temporal.ChronoUnit.DAYS.between(d1, d2);
        } catch (Exception e) {
            return -1;
        }
    }

    private String resolveLastNavDate(CnFundEstimateRaw raw, HistoryPoint latestHistory) {
        String fromRaw = safeTrim(raw == null ? null : raw.getJzrq());
        if (!fromRaw.isEmpty()) {
            return fromRaw;
        }
        return latestHistory == null ? null : latestHistory.getDate();
    }

    private Double resolveLastNav(CnFundEstimateRaw raw, HistoryPoint latestHistory) {
        Double rawLastNav = raw == null ? null : safeDouble(raw.getDwjz());
        if (rawLastNav != null) {
            return round4(rawLastNav);
        }
        return latestHistory == null || latestHistory.getValue() == null ? null : round4(latestHistory.getValue());
    }

    private Double calcLatestHistoryChangePct(List<HistoryPoint> historySeries) {
        if (historySeries == null || historySeries.size() < 2) {
            return null;
        }
        HistoryPoint latest = historySeries.get(historySeries.size() - 1);
        HistoryPoint previous = historySeries.get(historySeries.size() - 2);
        if (latest == null || previous == null || latest.getValue() == null || previous.getValue() == null || previous.getValue() == 0d) {
            return null;
        }
        return ((latest.getValue() / previous.getValue()) - 1.0) * 100.0;
    }

    private String resolveMarketStatus(String tradeDateText) {
        LocalDate today = LocalDate.now(SHANGHAI_ZONE);
        if (tradeDateText == null || tradeDateText.isEmpty()) {
            return isTradingNow(today) ? "trading" : "closed";
        }
        try {
            LocalDate tradeDate = LocalDate.parse(tradeDateText);
            if (!tradeDate.equals(today)) {
                return isWeekend(tradeDate) ? "holiday" : "closed";
            }
            return isTradingNow(today) ? "trading" : "closed";
        } catch (Exception ignored) {
            return "closed";
        }
    }

    private boolean isTradingNow(LocalDate today) {
        if (isWeekend(today)) {
            return false;
        }
        LocalTime current = ZonedDateTime.now(SHANGHAI_ZONE).toLocalTime();
        return (!current.isBefore(MORNING_OPEN) && !current.isAfter(MORNING_CLOSE))
                || (!current.isBefore(AFTERNOON_OPEN) && !current.isAfter(AFTERNOON_CLOSE));
    }

    private boolean isWeekend(LocalDate date) {
        DayOfWeek dayOfWeek = date.getDayOfWeek();
        return dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY;
    }

    private List<Double> buildHistoryReturnSeries(List<HistoryPoint> historySeries, CnFundEstimateRaw raw) {
        List<Double> values = toHistoryValues(historySeries);
        Double estimateNav = raw == null ? null : safeDouble(raw.getGsz());
        if (estimateNav != null) {
            values.add(round4(estimateNav));
        }
        return values;
    }

    private List<Double> toHistoryValues(List<HistoryPoint> historySeries) {
        List<Double> values = new ArrayList<Double>();
        if (historySeries == null) {
            return values;
        }
        for (HistoryPoint point : historySeries) {
            if (point != null && point.getValue() != null) {
                values.add(point.getValue());
            }
        }
        return values;
    }

    private static Double calcReturn(List<Double> values, int offset) {
        if (values == null || values.size() <= offset + 1) return null;
        Double latest = values.get(values.size() - 1);
        Double base = values.get(values.size() - 1 - offset);
        if (latest == null || base == null || base == 0.0) return null;
        return Math.round((latest / base - 1.0) * 10000.0) / 100.0;
    }

    private String normalizeCnFundCode(String code) {
        String cleaned = safeTrim(code).replaceAll("\\s+", "");
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("code is required");
        }
        if (!cleaned.matches("\\d{6}")) {
            throw new IllegalArgumentException("Invalid fund code");
        }
        return cleaned;
    }

    private static LocalDate safeDate(String value) {
        String text = safeTrim(value);
        if (text.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (Exception e) {
            return null;
        }
    }

    private static Double safeDouble(String value) {
        if (value == null || value.isEmpty() || "null".equalsIgnoreCase(value) || "--".equals(value) || "nan".equalsIgnoreCase(value)) {
            return null;
        }
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static Double round2Nullable(Double value) {
        return value == null ? null : round2(value);
    }

    private static Double round4(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    private static Double round4Nullable(Double value) {
        return value == null ? null : round4(value);
    }

    private static Double normalizePrice(Double value) {
        return value == null ? null : round2(value / 100.0);
    }

    private static Double normalizePercent(Double value) {
        return value == null ? null : round2(value / 100.0);
    }

    private static Double normalizeTurnover(Double value) {
        return value == null ? null : round2(value / 100000000.0);
    }

    private static String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }
}
