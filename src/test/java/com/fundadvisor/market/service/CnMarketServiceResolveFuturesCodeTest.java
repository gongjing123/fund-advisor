package com.fundadvisor.market.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 测试 CnMarketService.resolveFuturesCode 基金名称 → 期货品种自动识别，
 * 以及 resolveQDIIIndexCode QDII 基金名称 → 海外指数代码映射。
 */
class CnMarketServiceResolveFuturesCodeTest {

    // 直接实例化测试（resolveFuturesCode 不依赖外部资源）
    private final CnMarketService service = new CnMarketService(null, null, null);

    @Test
    void testSilverFund() {
        assertEquals("nf_AG0", service.resolveFuturesCode("161226", "白银基金LOF"));
        assertEquals("nf_AG0", service.resolveFuturesCode("000000", "前海开源白银期货A"));
    }

    @Test
    void testGoldFund() {
        assertEquals("nf_AU0", service.resolveFuturesCode("160216", "国泰黄金ETF联接A"));
        assertEquals("nf_AU0", service.resolveFuturesCode("518880", "华安黄金ETF"));
        assertEquals("nf_AU0", service.resolveFuturesCode("159934", "黄金ETF"));
    }

    @Test
    void testMetalFutures() {
        // 注意：排除词"有色"会过滤掉"信诚有色金属LOF"（这是股票型基金，不是商品期货基金）
        assertNull(service.resolveFuturesCode("161219", "信诚有色金属LOF"));
        // 纯铝基金名称可以匹配
        assertEquals("nf_AL0", service.resolveFuturesCode("000000", "铝ETF"));
    }

    @Test
    void testEnergyFutures() {
        assertEquals("nf_SC0", service.resolveFuturesCode("000000", "南方原油ETF联接A"));
        assertEquals("nf_SC0", service.resolveFuturesCode("000000", "易方达原油ETF"));
    }

    @Test
    void testAgricultureFutures() {
        assertEquals("nf_M0", service.resolveFuturesCode("000000", "豆粕ETF"));
        assertEquals("nf_P0", service.resolveFuturesCode("000000", "棕榈油ETF"));
        assertEquals("nf_C0", service.resolveFuturesCode("000000", "玉米ETF"));
        assertEquals("nf_SR0", service.resolveFuturesCode("000000", "白糖ETF"));
        assertEquals("nf_CF0", service.resolveFuturesCode("000000", "棉花ETF"));
    }

    @Test
    void testIndustrialFutures() {
        assertEquals("nf_I0", service.resolveFuturesCode("000000", "铁矿石ETF"));
        assertEquals("nf_RB0", service.resolveFuturesCode("000000", "螺纹钢ETF"));
        assertEquals("nf_TA0", service.resolveFuturesCode("000000", "PTAETF"));
        assertEquals("nf_MA0", service.resolveFuturesCode("000000", "甲醇ETF"));
        assertEquals("nf_FG0", service.resolveFuturesCode("000000", "玻璃ETF"));
        assertEquals("nf_SA0", service.resolveFuturesCode("000000", "纯碱ETF"));
    }

    @Test
    void testExcludeKeywords() {
        // 含排除词 → 应返回 null（这些是股票型基金）
        assertNull(service.resolveFuturesCode("000000", "白银矿业股票"));
        assertNull(service.resolveFuturesCode("000000", "有色金属资源基金"));
        assertNull(service.resolveFuturesCode("000000", "新能源锂电池基金"));
        assertNull(service.resolveFuturesCode("000000", "稀土永磁基金"));
        assertNull(service.resolveFuturesCode("000000", "煤炭能源基金"));
    }

    @Test
    void testNonCommodityFund() {
        // 普通基金 → 返回 null
        assertNull(service.resolveFuturesCode("110011", "易方达中小盘混合"));
        assertNull(service.resolveFuturesCode("000001", "华夏成长混合"));
        assertNull(service.resolveFuturesCode("510300", "华泰柏瑞沪深300ETF"));
    }

    @Test
    void testEdgeCases() {
        assertNull(service.resolveFuturesCode(null, null));
        assertNull(service.resolveFuturesCode("161226", null));
        assertNull(service.resolveFuturesCode("161226", ""));
        assertNull(service.resolveFuturesCode("161226", "  "));
    }

    @Test
    void testCaseInsensitive() {
        assertEquals("nf_TA0", service.resolveFuturesCode("000000", "pta基金"));
        assertEquals("nf_TA0", service.resolveFuturesCode("000000", "PTA基金"));
    }

    // ========== resolveQDIIIndexCode 测试 ==========

    @Test
    void testQDIIIndia() {
        assertEquals("b_SENSEX", service.resolveQDIIIndexCode("宏利印度股票(QDII)A"));
        assertEquals("b_SENSEX", service.resolveQDIIIndexCode("工银印度基金"));
    }

    @Test
    void testQDIIUS() {
        assertEquals("b_SPX", service.resolveQDIIIndexCode("博时标普500ETF联接A"));
        assertEquals("b_SPX", service.resolveQDIIIndexCode("易方达标普医疗保健"));
    }

    @Test
    void testQDIIOilGas() {
        // 标普油气基金应匹配 b_SPSIOP 而非 b_SPX
        assertEquals("b_SPSIOP", service.resolveQDIIIndexCode("标普油气"));
        assertEquals("b_SPSIOP", service.resolveQDIIIndexCode("广发道琼斯美国石油(QDII)A"));
        assertEquals("b_SPSIOP", service.resolveQDIIIndexCode("华宝油气(QDII)A"));
    }

    @Test
    void testQDIIJapan() {
        assertEquals("b_NKY", service.resolveQDIIIndexCode("华夏野村日经225ETF"));
        assertEquals("b_NKY", service.resolveQDIIIndexCode("华安日经225ETF"));
    }

    @Test
    void testQDIIOtherMarkets() {
        assertEquals("b_VNINDEX", service.resolveQDIIIndexCode("天弘越南市场股票A"));
        assertEquals("b_KOSPI", service.resolveQDIIIndexCode("华泰柏瑞韩国综合指数ETF"));
        assertEquals("b_DAX", service.resolveQDIIIndexCode("德国DAXETF"));
        assertEquals("b_FTSE", service.resolveQDIIIndexCode("华安英国100ETF"));
    }

    @Test
    void testQDIINoMatch() {
        assertNull(service.resolveQDIIIndexCode(""));
        assertNull(service.resolveQDIIIndexCode(null));
        assertNull(service.resolveQDIIIndexCode("易方达中小盘混合"));
    }

    // ========== resolveSectorIndexCode 测试 ==========

    @Test
    void testSectorCommodity() {
        assertEquals("nf_AG0", service.resolveSectorIndexCode("白银"));
        assertEquals("nf_AU0", service.resolveSectorIndexCode("黄金ETF"));
        assertEquals("nf_SC0", service.resolveSectorIndexCode("原油"));
        assertEquals("nf_SC0", service.resolveSectorIndexCode("能源"));
        assertEquals("nf_AL0", service.resolveSectorIndexCode("有色金属"));
        assertEquals("nf_CU0", service.resolveSectorIndexCode("铜"));
        assertEquals("nf_M0", service.resolveSectorIndexCode("豆粕"));
        assertEquals("nf_I0", service.resolveSectorIndexCode("铁矿石"));
        assertEquals("nf_RB0", service.resolveSectorIndexCode("螺纹钢"));
    }

    @Test
    void testSectorGlobalIndex() {
        assertEquals("b_SPSIOP", service.resolveSectorIndexCode("标普油气"));
        assertEquals("b_SPSIOP", service.resolveSectorIndexCode("油气"));
        assertEquals("b_SENSEX", service.resolveSectorIndexCode("印度"));
        assertEquals("b_HSI", service.resolveSectorIndexCode("恒生科技"));
        assertEquals("b_HSI", service.resolveSectorIndexCode("恒生指数"));
        assertEquals("b_HSI", service.resolveSectorIndexCode("港股"));
        assertEquals("b_SPX", service.resolveSectorIndexCode("标普500"));
        assertEquals("b_SPX", service.resolveSectorIndexCode("美股"));
        assertEquals("b_NKY", service.resolveSectorIndexCode("日经225"));
        assertEquals("b_KOSPI", service.resolveSectorIndexCode("韩国"));
        assertEquals("b_VNINDEX", service.resolveSectorIndexCode("越南"));
        assertEquals("b_DAX", service.resolveSectorIndexCode("德国DAX"));
        assertEquals("b_FTSE", service.resolveSectorIndexCode("英国"));
    }

    @Test
    void testSectorNoMatch() {
        assertNull(service.resolveSectorIndexCode(""));
        assertNull(service.resolveSectorIndexCode(null));
        assertNull(service.resolveSectorIndexCode("半导体"));
        assertNull(service.resolveSectorIndexCode("沪深300"));
    }
}
