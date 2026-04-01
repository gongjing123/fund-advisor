package com.fundadvisor.position.service;

import com.fundadvisor.position.dto.PositionActionRequest;
import com.fundadvisor.position.dto.PositionTradeResponse;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.entity.PositionTradeEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.position.mapper.PositionTradeMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PositionTradeServiceTest {
    @Mock
    private PositionMapper positionMapper;
    @Mock
    private PositionTradeMapper positionTradeMapper;

    private PositionTradeService service;

    @BeforeEach
    void setUp() {
        service = new PositionTradeService(positionMapper, positionTradeMapper);
    }

    @Test
    void applyBuyShouldRecalculatePositionAndPersistTrade() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);
        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        PositionActionRequest request = request("BUY", 5d, 20d, tradeDate, "  strategy buy  ");

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.insert(any())).thenReturn(1);
        when(positionMapper.updateById(any())).thenReturn(1);

        PositionTradeResponse response = service.apply(user, 99L, request);

        assertThat(response.getAction()).isEqualTo("BUY");
        assertThat(response.getAmount()).isCloseTo(100d, within(0.0001d));
        assertThat(response.getTradeDate()).isEqualTo(tradeDate);
        assertThat(response.getNotes()).isEqualTo("strategy buy");

        assertThat(position.getUnits()).isCloseTo(15d, within(0.0001d));
        assertThat(position.getAvgCost()).isCloseTo(13.3333d, within(0.0001d));
        assertThat(position.getAmount()).isCloseTo(200d, within(0.0001d));
        assertThat(position.getLastBuyDate()).isEqualTo(tradeDate);

        ArgumentCaptor<PositionTradeEntity> tradeCaptor = ArgumentCaptor.forClass(PositionTradeEntity.class);
        verify(positionTradeMapper).insert(tradeCaptor.capture());
        PositionTradeEntity trade = tradeCaptor.getValue();
        assertThat(trade.getAction()).isEqualTo("BUY");
        assertThat(trade.getUnits()).isCloseTo(5d, within(0.0001d));
        assertThat(trade.getPrice()).isCloseTo(20d, within(0.0001d));
        assertThat(trade.getAmount()).isCloseTo(100d, within(0.0001d));
        assertThat(trade.getNotes()).isEqualTo("strategy buy");

        verify(positionMapper).updateById(position);
    }

    @Test
    void applySellShouldKeepAverageCostAndReduceUnits() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);
        PositionActionRequest request = request("SELL", 4d, 12d, LocalDate.of(2026, 3, 26), null);

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.insert(any())).thenReturn(1);
        when(positionMapper.updateById(any())).thenReturn(1);

        PositionTradeResponse response = service.apply(user, 99L, request);

        assertThat(response.getAction()).isEqualTo("SELL");
        assertThat(response.getAmount()).isCloseTo(48d, within(0.0001d));
        assertThat(position.getUnits()).isCloseTo(6d, within(0.0001d));
        assertThat(position.getAvgCost()).isCloseTo(10d, within(0.0001d));
        assertThat(position.getAmount()).isCloseTo(60d, within(0.0001d));
    }

    @Test
    void applyCloseShouldZeroOutPosition() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);
        PositionActionRequest request = request("CLOSE", null, 11d, LocalDate.of(2026, 3, 26), "close all");

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.insert(any())).thenReturn(1);
        when(positionMapper.updateById(any())).thenReturn(1);

        PositionTradeResponse response = service.apply(user, 99L, request);

        assertThat(response.getAction()).isEqualTo("CLOSE");
        assertThat(response.getUnits()).isCloseTo(10d, within(0.0001d));
        assertThat(response.getAmount()).isCloseTo(110d, within(0.0001d));
        assertThat(position.getUnits()).isCloseTo(0d, within(0.0001d));
        assertThat(position.getAvgCost()).isCloseTo(0d, within(0.0001d));
        assertThat(position.getAmount()).isCloseTo(0d, within(0.0001d));
    }

    @Test
    void applyShouldRejectSellAboveCurrentUnits() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);
        PositionActionRequest request = request("SELL", 12d, 10d, LocalDate.of(2026, 3, 26), null);

        when(positionMapper.selectOne(any())).thenReturn(position);

        assertThatThrownBy(() -> service.apply(user, 99L, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Sell units exceed current position");

        verify(positionTradeMapper, never()).insert(any());
        verify(positionMapper, never()).updateById(any());
    }

    private UserEntity user(Long id) {
        UserEntity user = new UserEntity();
        user.setId(id);
        return user;
    }

    private PositionEntity position(Long id, Long userId, Double units, Double avgCost, Double amount) {
        PositionEntity position = new PositionEntity();
        position.setId(id);
        position.setUserId(userId);
        position.setAssetType("cn_fund");
        position.setMarket("CN");
        position.setCode("000001");
        position.setName("Test Fund");
        position.setCurrency("CNY");
        position.setUnits(units);
        position.setAvgCost(avgCost);
        position.setAmount(amount);
        return position;
    }

    private PositionActionRequest request(String action, Double units, Double price, LocalDate tradeDate, String notes) {
        PositionActionRequest request = new PositionActionRequest();
        request.setAction(action);
        request.setUnits(units);
        request.setPrice(price);
        request.setTradeDate(tradeDate);
        request.setNotes(notes);
        return request;
    }
}
