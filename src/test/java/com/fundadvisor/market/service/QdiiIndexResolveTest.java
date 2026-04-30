package com.fundadvisor.market.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证 QDII 基金指数解析逻辑。
 * 模拟 fundcode_search.js 数据，测试 006105（印度）和 013309（恒生科技）。
 */
class QdiiIndexResolveTest {

    private CnMarketService service;

    @BeforeEach
    void setUp() throws Exception {
        service = new CnMarketService(null, null, null);

        // 模拟 fundcode_search.js 数据: code → [name, type]
        Map<String, String[]> mockCache = new LinkedHashMap<>();
        mockCache.put("006105", new String[]{"宏利印度股票(QDII)A", "QDII-普通股票"});
        mockCache.put("013309", new String[]{"易方达恒生科技ETF联接(QDII)C", "QDII-普通股票"});
        mockCache.put("018853", new String[]{"广发道琼斯美国石油(QDII)A", "QDII-普通股票"});

        // 通过反射设置 fundTypeCache
        Field cacheField = CnMarketService.class.getDeclaredField("fundTypeCache");
        cacheField.setAccessible(true);
        cacheField.set(service, mockCache);
    }

    // ── matchQDIIIndexByKeywords 测试 ──

    @Test
    void indiaFundKeywords() {
        assertEquals("b_SENSEX", service.resolveQDIIIndexCode("宏利印度股票(QDII)A"));
    }

    @Test
    void indiaFundWithoutQDII() {
        assertEquals("b_SENSEX", service.resolveQDIIIndexCode("宏利印度股票A"));
    }

    @Test
    void hangSengTechKeywords() {
        assertNull(service.resolveQDIIIndexCode("易方达恒生科技ETF联接(QDII)C"),
                "恒生科技应返回 null（用 fundgz）");
    }

    @Test
    void hangSengIndexKeywords() {
        assertEquals("b_HSI", service.resolveQDIIIndexCode("华夏恒生指数(QDII)A"));
    }

    @Test
    void usFundKeywords() {
        assertEquals("b_SPX", service.resolveQDIIIndexCode("博时标普500ETF联接(QDII)A"));
    }

    @Test
    void oilFundKeywords() {
        assertEquals("b_SPSIOP", service.resolveQDIIIndexCode("广发道琼斯美国石油(QDII)A"));
    }

    @Test
    void germanyFundKeywords() {
        assertEquals("b_DAX", service.resolveQDIIIndexCode("华安德国DAX30ETF联接(QDII)A"));
    }

    @Test
    void japanFundKeywords() {
        assertEquals("b_NKY", service.resolveQDIIIndexCode("易方达日经225ETF联接(QDII)C"));
    }

    @Test
    void emptyNameReturnsNull() {
        assertNull(service.resolveQDIIIndexCode(""));
    }

    @Test
    void nullNameReturnsNull() {
        assertNull(service.resolveQDIIIndexCode(null));
    }

    // ── resolveQDIIIndexCodeWithFallback 测试（含 fundcode_search.js 回退） ──

    @Test
    void fallback_indiaWithCodeOnly() {
        // resolvedName 只是基金代码，不含关键词 → 回退到 fundcode_search.js 名称
        assertEquals("b_SENSEX", service.resolveQDIIIndexCodeWithFallback("006105", "006105"),
                "当 resolvedName 只有代码时，应回退到 searchjs 名称并匹配印度");
    }

    @Test
    void fallback_indiaWithEmptyName() {
        assertEquals("b_SENSEX", service.resolveQDIIIndexCodeWithFallback("006105", ""),
                "当 resolvedName 为空时，应回退到 searchjs 名称并匹配印度");
    }

    @Test
    void fallback_hangSengTechWithCodeOnly() {
        assertNull(service.resolveQDIIIndexCodeWithFallback("013309", "013309"),
                "恒生科技即使回退到 searchjs 也应返回 null");
    }

    @Test
    void fallback_hangSengTechWithEmptyName() {
        assertNull(service.resolveQDIIIndexCodeWithFallback("013309", ""),
                "恒生科技空名称回退也应返回 null");
    }

    @Test
    void fallback_oilWithCodeOnly() {
        assertEquals("b_SPSIOP", service.resolveQDIIIndexCodeWithFallback("018853", "018853"),
                "石油基金应回退匹配 b_SPSIOP");
    }

    @Test
    void fallback_directNameMatchStillWorks() {
        // 如果传入的名称已经含关键词，直接匹配
        assertEquals("b_SENSEX", service.resolveQDIIIndexCodeWithFallback("006105", "宏利印度股票(QDII)A"));
    }

    // ── isQDIIFund 测试 ──

    @Test
    void isQdii_byName() {
        assertTrue(service.isQDIIFund("006105", "宏利印度股票(QDII)A"));
    }

    @Test
    void isQdii_byType() {
        // name 不含 QDII，但 type 是 QDII
        assertTrue(service.isQDIIFund("006105", "宏利印度股票A"));
    }

    @Test
    void isQdii_emptyNameButTypeQdii() {
        // name 为空，但 type 是 QDII
        assertTrue(service.isQDIIFund("006105", ""));
    }

    @Test
    void isQdii_codeOnlyButTypeQdii() {
        // name 只是代码，但 type 是 QDII
        assertTrue(service.isQDIIFund("006105", "006105"));
    }

    // ── daysBetweenDates 测试 ──

    @Test
    void daysBetweenDates_sameDay() {
        assertEquals(0, service.daysBetweenDates("2026-04-28", "2026-04-28"));
    }

    @Test
    void daysBetweenDates_twoDays() {
        assertEquals(2, service.daysBetweenDates("2026-04-28", "2026-04-30"));
    }

    @Test
    void daysBetweenDates_fourDays() {
        assertEquals(4, service.daysBetweenDates("2026-04-28", "2026-05-02"));
    }

    @Test
    void daysBetweenDates_invalidFormat() {
        assertEquals(-1, service.daysBetweenDates("not-a-date", "2026-04-30"));
    }

    @Test
    void daysBetweenDates_nullInput() {
        assertEquals(-1, service.daysBetweenDates(null, "2026-04-30"));
    }
}
