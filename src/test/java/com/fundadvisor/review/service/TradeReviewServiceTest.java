package com.fundadvisor.review.service;

import com.fundadvisor.market.dto.SnapshotItem;
import com.fundadvisor.market.service.MarketSnapshotService;
import com.fundadvisor.position.entity.PositionTradeEntity;
import com.fundadvisor.position.mapper.PositionTradeMapper;
import com.fundadvisor.review.dto.YesterdayTradeReviewResponse;
import com.fundadvisor.sim.entity.SimAccountEntity;
import com.fundadvisor.sim.entity.SimTradeEntity;
import com.fundadvisor.sim.mapper.SimAccountMapper;
import com.fundadvisor.sim.mapper.SimTradeMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TradeReviewServiceTest {
    @Test
    void reviewYesterdayShouldCompareHumanAndAiScores() {
        PositionTradeMapper positionTradeMapper = mock(PositionTradeMapper.class);
        SimTradeMapper simTradeMapper = mock(SimTradeMapper.class);
        SimAccountMapper simAccountMapper = mock(SimAccountMapper.class);
        MarketSnapshotService marketSnapshotService = mock(MarketSnapshotService.class);
        TradeReviewService service = new TradeReviewService(positionTradeMapper, simTradeMapper, simAccountMapper, marketSnapshotService);
        UserEntity user = new UserEntity();
        user.setId(1L);

        PositionTradeEntity human = new PositionTradeEntity();
        human.setCode("000001");
        human.setName("人类基金");
        human.setMarket("CN");
        human.setAssetType("cn_fund");
        human.setAction("BUY");
        human.setPrice(1.0d);
        human.setTradeDate(LocalDate.now().minusDays(1));

        SimTradeEntity ai = new SimTradeEntity();
        ai.setCode("000001");
        ai.setName("AI基金");
        ai.setMarket("CN");
        ai.setAssetType("cn_fund");
        ai.setAction("BUY");
        ai.setPrice(1.1d);
        ai.setTradeDate(LocalDate.now().minusDays(1));

        SimAccountEntity account = new SimAccountEntity();
        account.setId(10L);
        account.setUserId(1L);

        SnapshotItem snapshot = new SnapshotItem();
        snapshot.setLatestPriceOrNav(1.2d);

        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(human));
        when(simAccountMapper.selectOne(any())).thenReturn(account);
        when(simTradeMapper.selectList(any())).thenReturn(Collections.singletonList(ai));
        when(marketSnapshotService.buildSnapshotForPosition(any())).thenReturn(snapshot);

        YesterdayTradeReviewResponse response = service.reviewYesterday(user);

        assertThat(response.getWinner()).isEqualTo("human");
        assertThat(response.getItemComparisons()).hasSize(1);
        assertThat(response.getItemComparisons().get(0).getWinner()).isEqualTo("human");
    }

    @Test
    void reviewYesterdayShouldSeparateHumanOnlyAndAiOnlyItems() {
        PositionTradeMapper positionTradeMapper = mock(PositionTradeMapper.class);
        SimTradeMapper simTradeMapper = mock(SimTradeMapper.class);
        SimAccountMapper simAccountMapper = mock(SimAccountMapper.class);
        MarketSnapshotService marketSnapshotService = mock(MarketSnapshotService.class);
        TradeReviewService service = new TradeReviewService(positionTradeMapper, simTradeMapper, simAccountMapper, marketSnapshotService);
        UserEntity user = new UserEntity();
        user.setId(1L);

        PositionTradeEntity human = new PositionTradeEntity();
        human.setCode("000001");
        human.setName("人类基金");
        human.setMarket("CN");
        human.setAssetType("cn_fund");
        human.setAction("BUY");
        human.setPrice(1.0d);

        SimTradeEntity ai = new SimTradeEntity();
        ai.setCode("000002");
        ai.setName("AI基金");
        ai.setMarket("CN");
        ai.setAssetType("cn_fund");
        ai.setAction("SELL");
        ai.setPrice(1.1d);

        SimAccountEntity account = new SimAccountEntity();
        account.setId(10L);
        account.setUserId(1L);

        SnapshotItem snapshot = new SnapshotItem();
        snapshot.setLatestPriceOrNav(1.2d);

        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(human));
        when(simAccountMapper.selectOne(any())).thenReturn(account);
        when(simTradeMapper.selectList(any())).thenReturn(Collections.singletonList(ai));
        when(marketSnapshotService.buildSnapshotForPosition(any())).thenReturn(snapshot);

        YesterdayTradeReviewResponse response = service.reviewYesterday(user);

        assertThat(response.getItemComparisons()).isEmpty();
        assertThat(response.getHumanOnlyItems()).hasSize(1);
        assertThat(response.getHumanOnlyItems().get(0).getWinner()).isEqualTo("human_only");
        assertThat(response.getAiOnlyItems()).hasSize(1);
        assertThat(response.getAiOnlyItems().get(0).getWinner()).isEqualTo("ai_only");
    }

    @Test
    void reviewYesterdayShouldUseLatestTradeWhenSameCodeHasMultipleTrades() {
        PositionTradeMapper positionTradeMapper = mock(PositionTradeMapper.class);
        SimTradeMapper simTradeMapper = mock(SimTradeMapper.class);
        SimAccountMapper simAccountMapper = mock(SimAccountMapper.class);
        MarketSnapshotService marketSnapshotService = mock(MarketSnapshotService.class);
        TradeReviewService service = new TradeReviewService(positionTradeMapper, simTradeMapper, simAccountMapper, marketSnapshotService);
        UserEntity user = new UserEntity();
        user.setId(1L);

        PositionTradeEntity humanBuy = new PositionTradeEntity();
        humanBuy.setCode("000001");
        humanBuy.setName("人类基金");
        humanBuy.setMarket("CN");
        humanBuy.setAssetType("cn_fund");
        humanBuy.setAction("BUY");
        humanBuy.setPrice(1.0d);

        PositionTradeEntity humanSell = new PositionTradeEntity();
        humanSell.setCode("000001");
        humanSell.setName("人类基金");
        humanSell.setMarket("CN");
        humanSell.setAssetType("cn_fund");
        humanSell.setAction("SELL");
        humanSell.setPrice(1.3d);

        SimTradeEntity ai = new SimTradeEntity();
        ai.setCode("000001");
        ai.setName("AI基金");
        ai.setMarket("CN");
        ai.setAssetType("cn_fund");
        ai.setAction("BUY");
        ai.setPrice(1.1d);

        SimAccountEntity account = new SimAccountEntity();
        account.setId(10L);
        account.setUserId(1L);

        SnapshotItem snapshot = new SnapshotItem();
        snapshot.setLatestPriceOrNav(1.2d);

        when(positionTradeMapper.selectList(any())).thenReturn(Arrays.asList(humanBuy, humanSell));
        when(simAccountMapper.selectOne(any())).thenReturn(account);
        when(simTradeMapper.selectList(any())).thenReturn(Collections.singletonList(ai));
        when(marketSnapshotService.buildSnapshotForPosition(any())).thenReturn(snapshot);

        YesterdayTradeReviewResponse response = service.reviewYesterday(user);

        assertThat(response.getItemComparisons()).hasSize(1);
        assertThat(response.getItemComparisons().get(0).getHumanAction()).contains("SELL");
        assertThat(response.getItemComparisons().get(0).getHumanAction()).contains("×2");
    }
}
