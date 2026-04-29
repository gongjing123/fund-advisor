package com.fundadvisor.position.service;

import com.fundadvisor.market.dto.DailyValuePoint;
import com.fundadvisor.market.service.CnMarketService;
import com.fundadvisor.market.service.UsMarketService;
import com.fundadvisor.position.dto.PortfolioDailyPnlResponse;
import com.fundadvisor.position.dto.PositionDailyPnlResponse;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.entity.PositionTradeEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.position.mapper.PositionTradeMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PositionDailyPnlServiceTest {
    @Mock
    private PositionMapper positionMapper;
    @Mock
    private PositionTradeMapper positionTradeMapper;

    private StubCnMarketService cnMarketService;
    private StubUsMarketService usMarketService;
    private PositionDailyPnlService service;

    @BeforeEach
    void setUp() {
        cnMarketService = new StubCnMarketService();
        usMarketService = new StubUsMarketService();
        service = new PositionDailyPnlService(positionMapper, positionTradeMapper, cnMarketService, usMarketService);
    }

    @Test
    void getPositionDailyPnlShouldApplyBuyFromEffectiveDate() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, "000001", 10d, 10d);
        PositionTradeEntity trade = trade(10L, 1L, 99L, "BUY", 10d, 100d, LocalDate.of(2026, 1, 2));
        cnMarketService.putFundSeries("000001", series(
                point(2026, 1, 1, 10d),
                point(2026, 1, 2, 11d),
                point(2026, 1, 3, 12d)
        ));

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));

        PositionDailyPnlResponse response = service.getPositionDailyPnl(user, 99L);

        assertThat(response.getAccurateFrom()).isEqualTo(LocalDate.of(2026, 1, 2));
        assertThat(response.getAccurateTo()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(response.getRangeNote()).isNull();
        assertThat(response.getSeries()).hasSize(2);
        assertThat(response.getSeries().get(0).getDate()).isEqualTo(LocalDate.of(2026, 1, 2));
        assertThat(response.getSeries().get(0).getValue()).isEqualTo(10d);
        assertThat(response.getSeries().get(1).getDate()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(response.getSeries().get(1).getValue()).isEqualTo(10d);
        assertThat(response.getRows()).hasSize(2);
        assertThat(response.getRows().get(1).getDate()).isEqualTo(LocalDate.of(2026, 1, 2));
        assertThat(response.getRows().get(1).getUnits()).isEqualTo(10d);
        assertThat(response.getRows().get(1).getPreviousValue()).isEqualTo(100d);
        assertThat(response.getRows().get(1).getCurrentValue()).isEqualTo(110d);
    }

    @Test
    void getPositionDailyPnlShouldReduceUnitsFromSellEffectiveDate() {
        UserEntity user = user(1L);
        PositionEntity position = position(100L, 1L, "000002", 6d, 10d);
        PositionTradeEntity trade = trade(11L, 1L, 100L, "SELL", 4d, 48d, LocalDate.of(2026, 1, 3));
        cnMarketService.putFundSeries("000002", series(
                point(2026, 1, 1, 10d),
                point(2026, 1, 2, 11d),
                point(2026, 1, 3, 12d),
                point(2026, 1, 4, 13d)
        ));

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));

        PositionDailyPnlResponse response = service.getPositionDailyPnl(user, 100L);

        assertThat(response.getAccurateFrom()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(response.getAccurateTo()).isEqualTo(LocalDate.of(2026, 1, 4));
        assertThat(response.getRangeNote()).contains("未展示");
        assertThat(response.getSeries()).hasSize(2);
        assertThat(response.getSeries().get(0).getDate()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(response.getSeries().get(0).getValue()).isEqualTo(6d);
        assertThat(response.getSeries().get(1).getDate()).isEqualTo(LocalDate.of(2026, 1, 4));
        assertThat(response.getSeries().get(1).getValue()).isEqualTo(6d);
        assertThat(response.getRows()).hasSize(2);
        assertThat(response.getRows().get(1).getDate()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(response.getRows().get(1).getUnits()).isEqualTo(6d);
        assertThat(response.getRows().get(1).getPreviousValue()).isEqualTo(66d);
        assertThat(response.getRows().get(1).getCurrentValue()).isEqualTo(72d);
    }

    @Test
    void getPositionDailyPnlShouldTruncateToProvableRangeWhenCurrentStateCannotBeReversed() {
        UserEntity user = user(1L);
        PositionEntity position = position(101L, 1L, "000003", 1d, 10d);
        PositionTradeEntity trade = trade(12L, 1L, 101L, "BUY", 2d, 20d, LocalDate.of(2026, 1, 3));
        cnMarketService.putFundSeries("000003", series(
                point(2026, 1, 1, 10d),
                point(2026, 1, 2, 11d),
                point(2026, 1, 3, 12d),
                point(2026, 1, 4, 14d)
        ));

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));

        PositionDailyPnlResponse response = service.getPositionDailyPnl(user, 101L);

        assertThat(response.getAccurateFrom()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(response.getAccurateTo()).isEqualTo(LocalDate.of(2026, 1, 4));
        assertThat(response.getRangeNote()).contains("未展示");
        assertThat(response.getSeries()).hasSize(2);
        assertThat(response.getSeries().get(0).getDate()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(response.getSeries().get(0).getValue()).isEqualTo(1d);
        assertThat(response.getSeries().get(1).getDate()).isEqualTo(LocalDate.of(2026, 1, 4));
        assertThat(response.getSeries().get(1).getValue()).isEqualTo(2d);
        assertThat(response.getRows().get(1).getUnits()).isEqualTo(1d);
    }

    @Test
    void getPortfolioDailyPnlShouldUseIntersectionOfAccurateRanges() {
        UserEntity user = user(1L);
        PositionEntity positionA = position(201L, 1L, "000010", 10d, 10d);
        PositionEntity positionB = position(202L, 1L, "000020", 5d, 20d);
        PositionTradeEntity tradeA = trade(21L, 1L, 201L, "BUY", 10d, 100d, LocalDate.of(2026, 1, 2));
        PositionTradeEntity tradeB = trade(22L, 1L, 202L, "BUY", 5d, 100d, LocalDate.of(2026, 1, 3));
        cnMarketService.putFundSeries("000010", series(
                point(2026, 1, 1, 10d),
                point(2026, 1, 2, 11d),
                point(2026, 1, 3, 12d),
                point(2026, 1, 4, 13d)
        ));
        cnMarketService.putFundSeries("000020", series(
                point(2026, 1, 1, 20d),
                point(2026, 1, 2, 20d),
                point(2026, 1, 3, 22d),
                point(2026, 1, 4, 24d)
        ));

        when(positionMapper.selectList(any())).thenReturn(Arrays.asList(positionA, positionB));
        when(positionMapper.selectOne(any())).thenReturn(positionA, positionB);
        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(tradeA), Collections.singletonList(tradeB));

        PortfolioDailyPnlResponse response = service.getPortfolioDailyPnl(user);

        assertThat(response.getAccurateFrom()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(response.getAccurateTo()).isEqualTo(LocalDate.of(2026, 1, 4));
        assertThat(response.getRangeNote()).isEqualTo("组合仅展示全部当前持仓都可精确重建的交集区间。");
        assertThat(response.getSeries()).hasSize(2);
        assertThat(response.getSeries().get(0).getDate()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(response.getSeries().get(0).getValue()).isEqualTo(20d);
        assertThat(response.getSeries().get(1).getDate()).isEqualTo(LocalDate.of(2026, 1, 4));
        assertThat(response.getSeries().get(1).getValue()).isEqualTo(20d);
        assertThat(response.getRows()).hasSize(2);
        assertThat(response.getRows().get(0).getDate()).isEqualTo(LocalDate.of(2026, 1, 4));
        assertThat(response.getRows().get(0).getDailyPnl()).isEqualTo(20d);
        assertThat(response.getRows().get(1).getDate()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(response.getRows().get(1).getDailyPnl()).isEqualTo(20d);
    }

    private UserEntity user(Long id) {
        UserEntity user = new UserEntity();
        user.setId(id);
        return user;
    }

    private PositionEntity position(Long id, Long userId, String code, Double units, Double avgCost) {
        PositionEntity position = new PositionEntity();
        position.setId(id);
        position.setUserId(userId);
        position.setAssetType("cn_fund");
        position.setMarket("CN");
        position.setCode(code);
        position.setName(code);
        position.setCurrency("CNY");
        position.setUnits(units);
        position.setAvgCost(avgCost);
        position.setAmount(units * avgCost);
        return position;
    }

    private PositionTradeEntity trade(Long id,
                                      Long userId,
                                      Long positionId,
                                      String action,
                                      Double units,
                                      Double amount,
                                      LocalDate effectiveDate) {
        PositionTradeEntity trade = new PositionTradeEntity();
        trade.setId(id);
        trade.setUserId(userId);
        trade.setPositionId(positionId);
        trade.setAction(action);
        trade.setUnits(units);
        trade.setAmount(amount);
        trade.setPrice(units == null || units == 0d ? 0d : amount / units);
        trade.setEffectiveDate(effectiveDate);
        trade.setStatus("EFFECTIVE");
        return trade;
    }

    private List<DailyValuePoint> series(DailyValuePoint... points) {
        return Arrays.asList(points);
    }

    private DailyValuePoint point(int year, int month, int day, double value) {
        return new DailyValuePoint(LocalDate.of(year, month, day), value);
    }

    private static class StubCnMarketService extends CnMarketService {
        private final Map<String, List<DailyValuePoint>> fundSeriesByCode = new LinkedHashMap<String, List<DailyValuePoint>>();

        StubCnMarketService() {
            super(null, null, null);
        }

        void putFundSeries(String code, List<DailyValuePoint> points) {
            fundSeriesByCode.put(code, points);
        }

        @Override
        public List<DailyValuePoint> getCnFundDailyValueSeries(String code) {
            return fundSeriesByCode.getOrDefault(code, Collections.<DailyValuePoint>emptyList());
        }
    }

    private static class StubUsMarketService extends UsMarketService {
        StubUsMarketService() {
            super(null, null);
        }
    }
}
