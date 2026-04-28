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
import java.util.Collections;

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
    void applyBuyShouldCreatePendingTradeWithoutChangingPosition() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);
        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        PositionActionRequest request = request("BUY", 5d, 20d, tradeDate, "  strategy buy  ");

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.insert(any())).thenReturn(1);

        PositionTradeResponse response = service.apply(user, 99L, request);

        assertThat(response.getAction()).isEqualTo("BUY");
        assertThat(response.getAmount()).isCloseTo(100d, within(0.0001d));
        assertThat(response.getTradeDate()).isEqualTo(tradeDate);
        assertThat(response.getEffectiveDate()).isEqualTo(tradeDate.plusDays(1));
        assertThat(response.getStatus()).isEqualTo("PENDING");
        assertThat(response.getNotes()).isEqualTo("strategy buy");

        // T+1: position should NOT be updated on apply()
        assertThat(position.getUnits()).isCloseTo(10d, within(0.0001d));
        assertThat(position.getAvgCost()).isCloseTo(10d, within(0.0001d));
        assertThat(position.getAmount()).isCloseTo(100d, within(0.0001d));
        assertThat(position.getLastBuyDate()).isNull();

        ArgumentCaptor<PositionTradeEntity> tradeCaptor = ArgumentCaptor.forClass(PositionTradeEntity.class);
        verify(positionTradeMapper).insert(tradeCaptor.capture());
        PositionTradeEntity trade = tradeCaptor.getValue();
        assertThat(trade.getAction()).isEqualTo("BUY");
        assertThat(trade.getUnits()).isCloseTo(5d, within(0.0001d));
        assertThat(trade.getPrice()).isCloseTo(20d, within(0.0001d));
        assertThat(trade.getAmount()).isCloseTo(100d, within(0.0001d));
        assertThat(trade.getTradeDate()).isEqualTo(tradeDate);
        assertThat(trade.getEffectiveDate()).isEqualTo(tradeDate.plusDays(1));
        assertThat(trade.getStatus()).isEqualTo("PENDING");
        assertThat(trade.getNotes()).isEqualTo("strategy buy");

        verify(positionMapper, never()).updateById(any());
    }

    @Test
    void settleDueTradesShouldApplyPendingBuyToPositionAndMarkTradeEffective() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);

        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        LocalDate effectiveDate = tradeDate.plusDays(1);
        PositionTradeEntity trade = new PositionTradeEntity();
        trade.setId(10L);
        trade.setUserId(1L);
        trade.setPositionId(99L);
        trade.setAction("BUY");
        trade.setUnits(5d);
        trade.setPrice(20d);
        trade.setAmount(100d);
        trade.setTradeDate(tradeDate);
        trade.setEffectiveDate(effectiveDate);
        trade.setStatus("PENDING");

        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));
        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionMapper.updateById(any())).thenReturn(1);
        when(positionTradeMapper.updateById(any())).thenReturn(1);

        int settled = service.settleDueTrades(user, effectiveDate);

        assertThat(settled).isEqualTo(1);

        // BUY should adjust units and avg cost
        assertThat(position.getUnits()).isCloseTo(15d, within(0.0001d));
        assertThat(position.getAvgCost()).isCloseTo(13.3333d, within(0.0001d));
        assertThat(position.getAmount()).isCloseTo(200d, within(0.0001d));
        assertThat(position.getLastBuyDate()).isEqualTo(effectiveDate);

        ArgumentCaptor<PositionTradeEntity> updatedTradeCaptor = ArgumentCaptor.forClass(PositionTradeEntity.class);
        verify(positionTradeMapper).updateById(updatedTradeCaptor.capture());
        assertThat(updatedTradeCaptor.getValue().getStatus()).isEqualTo("EFFECTIVE");

        verify(positionMapper).updateById(position);
    }

    @Test
    void settleDueTradesShouldApplyPendingSellToPositionAndMarkTradeEffective() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);

        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        LocalDate effectiveDate = tradeDate.plusDays(1);
        PositionTradeEntity trade = new PositionTradeEntity();
        trade.setId(11L);
        trade.setUserId(1L);
        trade.setPositionId(99L);
        trade.setAction("SELL");
        trade.setUnits(4d);
        trade.setPrice(12d);
        trade.setAmount(48d);
        trade.setTradeDate(tradeDate);
        trade.setEffectiveDate(effectiveDate);
        trade.setStatus("PENDING");

        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));
        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionMapper.updateById(any())).thenReturn(1);
        when(positionTradeMapper.updateById(any())).thenReturn(1);

        int settled = service.settleDueTrades(user, effectiveDate);

        assertThat(settled).isEqualTo(1);
        assertThat(position.getUnits()).isCloseTo(6d, within(0.0001d));
        assertThat(position.getAvgCost()).isCloseTo(10d, within(0.0001d));
        assertThat(position.getAmount()).isCloseTo(60d, within(0.0001d));

        ArgumentCaptor<PositionTradeEntity> updatedTradeCaptor = ArgumentCaptor.forClass(PositionTradeEntity.class);
        verify(positionTradeMapper).updateById(updatedTradeCaptor.capture());
        assertThat(updatedTradeCaptor.getValue().getStatus()).isEqualTo("EFFECTIVE");

        verify(positionMapper).updateById(position);
    }

    @Test
    void settleDueTradesShouldApplyPendingCloseToPositionAndMarkTradeEffective() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);

        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        LocalDate effectiveDate = tradeDate.plusDays(1);
        PositionTradeEntity trade = new PositionTradeEntity();
        trade.setId(12L);
        trade.setUserId(1L);
        trade.setPositionId(99L);
        trade.setAction("CLOSE");
        trade.setUnits(10d);
        trade.setPrice(11d);
        trade.setAmount(110d);
        trade.setTradeDate(tradeDate);
        trade.setEffectiveDate(effectiveDate);
        trade.setStatus("PENDING");

        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));
        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionMapper.updateById(any())).thenReturn(1);
        when(positionTradeMapper.updateById(any())).thenReturn(1);

        int settled = service.settleDueTrades(user, effectiveDate);

        assertThat(settled).isEqualTo(1);
        assertThat(position.getUnits()).isCloseTo(0d, within(0.0001d));
        assertThat(position.getAvgCost()).isCloseTo(0d, within(0.0001d));
        assertThat(position.getAmount()).isCloseTo(0d, within(0.0001d));

        ArgumentCaptor<PositionTradeEntity> updatedTradeCaptor = ArgumentCaptor.forClass(PositionTradeEntity.class);
        verify(positionTradeMapper).updateById(updatedTradeCaptor.capture());
        assertThat(updatedTradeCaptor.getValue().getStatus()).isEqualTo("EFFECTIVE");

        verify(positionMapper).updateById(position);
    }

    @Test
    void settleDueTradesShouldCancelTradeWhenPositionMissing() {
        UserEntity user = user(1L);

        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        LocalDate effectiveDate = tradeDate.plusDays(1);
        PositionTradeEntity trade = new PositionTradeEntity();
        trade.setId(13L);
        trade.setUserId(1L);
        trade.setPositionId(404L);
        trade.setAction("BUY");
        trade.setUnits(1d);
        trade.setPrice(10d);
        trade.setAmount(10d);
        trade.setTradeDate(tradeDate);
        trade.setEffectiveDate(effectiveDate);
        trade.setStatus("PENDING");

        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));
        when(positionMapper.selectOne(any())).thenReturn(null);
        when(positionTradeMapper.updateById(any())).thenReturn(1);

        int settled = service.settleDueTrades(user, effectiveDate);

        assertThat(settled).isEqualTo(0);

        ArgumentCaptor<PositionTradeEntity> updatedTradeCaptor = ArgumentCaptor.forClass(PositionTradeEntity.class);
        verify(positionTradeMapper).updateById(updatedTradeCaptor.capture());
        assertThat(updatedTradeCaptor.getValue().getStatus()).isEqualTo("CANCELED");
    }

    @Test
    void applySellShouldCreatePendingTradeWithoutChangingPosition() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);
        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        PositionActionRequest request = request("SELL", 4d, 12d, tradeDate, null);

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.insert(any())).thenReturn(1);

        PositionTradeResponse response = service.apply(user, 99L, request);

        assertThat(response.getAction()).isEqualTo("SELL");
        assertThat(response.getAmount()).isCloseTo(48d, within(0.0001d));
        assertThat(response.getTradeDate()).isEqualTo(tradeDate);
        assertThat(response.getEffectiveDate()).isEqualTo(tradeDate.plusDays(1));
        assertThat(response.getStatus()).isEqualTo("PENDING");

        // T+1: position should NOT be updated on apply()
        assertThat(position.getUnits()).isCloseTo(10d, within(0.0001d));
        assertThat(position.getAvgCost()).isCloseTo(10d, within(0.0001d));
        assertThat(position.getAmount()).isCloseTo(100d, within(0.0001d));

        verify(positionMapper, never()).updateById(any());
    }

    @Test
    void applyCloseShouldNotRoundUpUnitsBeyondCurrentPosition() {
        UserEntity user = user(1L);
        // simulate DB values with more than 4 decimals (e.g. legacy import)
        PositionEntity position = position(99L, 1L, 10.00005d, 10d, 100d);
        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        PositionActionRequest request = request("CLOSE", null, 11d, tradeDate, null);

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.insert(any())).thenReturn(1);

        PositionTradeResponse response = service.apply(user, 99L, request);

        assertThat(response.getAction()).isEqualTo("CLOSE");
        assertThat(response.getUnits()).isCloseTo(10.0d, within(0.00001d));

        ArgumentCaptor<PositionTradeEntity> tradeCaptor = ArgumentCaptor.forClass(PositionTradeEntity.class);
        verify(positionTradeMapper).insert(tradeCaptor.capture());
        assertThat(tradeCaptor.getValue().getUnits()).isCloseTo(10.0d, within(0.00001d));
    }

    @Test
    void applyCloseShouldCreatePendingTradeWithoutChangingPosition() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);
        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        PositionActionRequest request = request("CLOSE", null, 11d, tradeDate, "close all");

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.insert(any())).thenReturn(1);

        PositionTradeResponse response = service.apply(user, 99L, request);

        assertThat(response.getAction()).isEqualTo("CLOSE");
        assertThat(response.getUnits()).isCloseTo(10d, within(0.0001d));
        assertThat(response.getAmount()).isCloseTo(110d, within(0.0001d));
        assertThat(response.getTradeDate()).isEqualTo(tradeDate);
        assertThat(response.getEffectiveDate()).isEqualTo(tradeDate.plusDays(1));
        assertThat(response.getStatus()).isEqualTo("PENDING");

        // T+1: position should NOT be updated on apply()
        assertThat(position.getUnits()).isCloseTo(10d, within(0.0001d));
        assertThat(position.getAvgCost()).isCloseTo(10d, within(0.0001d));
        assertThat(position.getAmount()).isCloseTo(100d, within(0.0001d));

        verify(positionMapper, never()).updateById(any());
    }

    @Test
    void settleDueTradesShouldCreateLastBuyDateForBuyTradesOnly() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);

        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        LocalDate effectiveDate = tradeDate.plusDays(1);
        PositionTradeEntity trade = new PositionTradeEntity();
        trade.setId(14L);
        trade.setUserId(1L);
        trade.setPositionId(99L);
        trade.setAction("SELL");
        trade.setUnits(1d);
        trade.setPrice(10d);
        trade.setAmount(10d);
        trade.setTradeDate(tradeDate);
        trade.setEffectiveDate(effectiveDate);
        trade.setStatus("PENDING");

        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));
        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionMapper.updateById(any())).thenReturn(1);
        when(positionTradeMapper.updateById(any())).thenReturn(1);

        int settled = service.settleDueTrades(user, effectiveDate);

        assertThat(settled).isEqualTo(1);
        assertThat(position.getLastBuyDate()).isNull();
    }

    @Test
    void settleDueTradesShouldSkipWhenUserMissing() {
        assertThat(service.settleDueTrades(null, LocalDate.now())).isEqualTo(0);
        UserEntity user = new UserEntity();
        assertThat(service.settleDueTrades(user, LocalDate.now())).isEqualTo(0);
    }

    @Test
    void settleDueTradesShouldDefaultSettleDateToTodayWhenNull() {
        UserEntity user = user(1L);

        PositionTradeEntity trade = new PositionTradeEntity();
        trade.setId(15L);
        trade.setUserId(1L);
        trade.setPositionId(99L);
        trade.setAction("BUY");
        trade.setUnits(1d);
        trade.setPrice(10d);
        trade.setAmount(10d);
        trade.setTradeDate(LocalDate.now().minusDays(1));
        trade.setEffectiveDate(LocalDate.now());
        trade.setStatus("PENDING");

        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));
        when(positionMapper.selectOne(any())).thenReturn(position(99L, 1L, 1d, 10d, 10d));
        when(positionMapper.updateById(any())).thenReturn(1);
        when(positionTradeMapper.updateById(any())).thenReturn(1);

        assertThat(service.settleDueTrades(user, null)).isEqualTo(1);
    }

    @Test
    void settleDueTradesShouldIgnoreNullOrIdlessTrades() {
        UserEntity user = user(1L);

        PositionTradeEntity trade1 = new PositionTradeEntity();
        trade1.setId(null);
        PositionTradeEntity trade2 = null;

        when(positionTradeMapper.selectList(any())).thenReturn(java.util.Arrays.asList(trade1, trade2));

        assertThat(service.settleDueTrades(user, LocalDate.now())).isEqualTo(0);

        verify(positionMapper, never()).selectOne(any());
        verify(positionMapper, never()).updateById(any());
        verify(positionTradeMapper, never()).updateById(any());
    }

    @Test
    void settleDueTradesShouldCancelWhenPositionMissingAndTradeHasNoEffectiveDate() {
        UserEntity user = user(1L);

        LocalDate settleDate = LocalDate.of(2026, 3, 27);
        PositionTradeEntity trade = new PositionTradeEntity();
        trade.setId(16L);
        trade.setUserId(1L);
        trade.setPositionId(404L);
        trade.setAction("BUY");
        trade.setUnits(1d);
        trade.setPrice(10d);
        trade.setAmount(10d);
        trade.setTradeDate(LocalDate.of(2026, 3, 26));
        trade.setEffectiveDate(null);
        trade.setStatus("PENDING");

        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));
        when(positionMapper.selectOne(any())).thenReturn(null);
        when(positionTradeMapper.updateById(any())).thenReturn(1);

        int settled = service.settleDueTrades(user, settleDate);

        assertThat(settled).isEqualTo(0);

        ArgumentCaptor<PositionTradeEntity> updatedTradeCaptor = ArgumentCaptor.forClass(PositionTradeEntity.class);
        verify(positionTradeMapper).updateById(updatedTradeCaptor.capture());
        assertThat(updatedTradeCaptor.getValue().getStatus()).isEqualTo("CANCELED");
    }

    @Test
    void applyShouldRejectSellWhenPositionHasNoUnits() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 0d, 0d, 0d);
        PositionActionRequest request = request("SELL", 1d, 10d, LocalDate.of(2026, 3, 26), null);

        when(positionMapper.selectOne(any())).thenReturn(position);

        assertThatThrownBy(() -> service.apply(user, 99L, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Position has no units to sell");

        verify(positionTradeMapper, never()).insert(any());
        verify(positionMapper, never()).updateById(any());
    }

    @Test
    void applyShouldRejectCloseWhenPositionHasNoUnits() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 0d, 0d, 0d);
        PositionActionRequest request = request("CLOSE", null, 10d, LocalDate.of(2026, 3, 26), null);

        when(positionMapper.selectOne(any())).thenReturn(position);

        assertThatThrownBy(() -> service.apply(user, 99L, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Position has no units to close");

        verify(positionTradeMapper, never()).insert(any());
        verify(positionMapper, never()).updateById(any());
    }

    @Test
    void applyShouldRejectUnsupportedAction() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);
        PositionActionRequest request = request("HOLD", 1d, 10d, LocalDate.of(2026, 3, 26), null);

        when(positionMapper.selectOne(any())).thenReturn(position);

        assertThatThrownBy(() -> service.apply(user, 99L, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported action");

        verify(positionTradeMapper, never()).insert(any());
        verify(positionMapper, never()).updateById(any());
    }

    @Test
    void applyShouldRejectNullOrNonPositivePrice() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);

        when(positionMapper.selectOne(any())).thenReturn(position);

        PositionActionRequest request1 = request("BUY", 1d, null, LocalDate.of(2026, 3, 26), null);
        assertThatThrownBy(() -> service.apply(user, 99L, request1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("price must be positive");

        PositionActionRequest request2 = request("BUY", 1d, 0d, LocalDate.of(2026, 3, 26), null);
        assertThatThrownBy(() -> service.apply(user, 99L, request2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("price must be positive");

        verify(positionTradeMapper, never()).insert(any());
        verify(positionMapper, never()).updateById(any());
    }

    @Test
    void applyShouldRejectNullOrNonPositiveUnitsForBuyAndSell() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);

        when(positionMapper.selectOne(any())).thenReturn(position);

        PositionActionRequest request1 = request("BUY", null, 10d, LocalDate.of(2026, 3, 26), null);
        assertThatThrownBy(() -> service.apply(user, 99L, request1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("units must be positive");

        PositionActionRequest request2 = request("SELL", 0d, 10d, LocalDate.of(2026, 3, 26), null);
        assertThatThrownBy(() -> service.apply(user, 99L, request2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("units must be positive");

        verify(positionTradeMapper, never()).insert(any());
        verify(positionMapper, never()).updateById(any());
    }

    @Test
    void applyShouldTrimNotes() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);
        LocalDate tradeDate = LocalDate.of(2026, 3, 26);
        PositionActionRequest request = request("BUY", 1d, 10d, tradeDate, "   abc   ");

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.insert(any())).thenReturn(1);

        PositionTradeResponse response = service.apply(user, 99L, request);

        assertThat(response.getNotes()).isEqualTo("abc");
    }

    @Test
    void applyShouldSetTradeDateToTodayWhenNull() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);

        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionTradeMapper.insert(any())).thenReturn(1);

        PositionActionRequest request = request("BUY", 1d, 10d, null, null);
        PositionTradeResponse response = service.apply(user, 99L, request);

        assertThat(response.getTradeDate()).isEqualTo(LocalDate.now());
        assertThat(response.getEffectiveDate()).isEqualTo(LocalDate.now().plusDays(1));
        assertThat(response.getStatus()).isEqualTo("PENDING");
    }

    @Test
    void settleDueTradesShouldSkipWhenNoDueTrades() {
        UserEntity user = user(1L);
        when(positionTradeMapper.selectList(any())).thenReturn(Collections.emptyList());

        assertThat(service.settleDueTrades(user, LocalDate.now())).isEqualTo(0);

        verify(positionMapper, never()).updateById(any());
        verify(positionTradeMapper, never()).updateById(any());
    }

    @Test
    void applyShouldThrowNotFoundWhenPositionMissing() {
        UserEntity user = user(1L);
        when(positionMapper.selectOne(any())).thenReturn(null);

        PositionActionRequest request = request("BUY", 1d, 10d, LocalDate.of(2026, 3, 26), null);

        assertThatThrownBy(() -> service.apply(user, 99L, request))
                .isInstanceOf(com.fundadvisor.common.exception.NotFoundException.class)
                .hasMessage("Position not found");

        verify(positionTradeMapper, never()).insert(any());
        verify(positionMapper, never()).updateById(any());
    }

    @Test
    void settleDueTradesShouldMarkTradeEffectiveEvenIfEffectiveDateIsNull() {
        UserEntity user = user(1L);
        PositionEntity position = position(99L, 1L, 10d, 10d, 100d);

        LocalDate settleDate = LocalDate.of(2026, 3, 27);
        PositionTradeEntity trade = new PositionTradeEntity();
        trade.setId(17L);
        trade.setUserId(1L);
        trade.setPositionId(99L);
        trade.setAction("BUY");
        trade.setUnits(1d);
        trade.setPrice(10d);
        trade.setAmount(10d);
        trade.setTradeDate(LocalDate.of(2026, 3, 26));
        trade.setEffectiveDate(null);
        trade.setStatus("PENDING");

        when(positionTradeMapper.selectList(any())).thenReturn(Collections.singletonList(trade));
        when(positionMapper.selectOne(any())).thenReturn(position);
        when(positionMapper.updateById(any())).thenReturn(1);
        when(positionTradeMapper.updateById(any())).thenReturn(1);

        int settled = service.settleDueTrades(user, settleDate);

        assertThat(settled).isEqualTo(1);

        ArgumentCaptor<PositionTradeEntity> updatedTradeCaptor = ArgumentCaptor.forClass(PositionTradeEntity.class);
        verify(positionTradeMapper).updateById(updatedTradeCaptor.capture());
        assertThat(updatedTradeCaptor.getValue().getStatus()).isEqualTo("EFFECTIVE");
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
