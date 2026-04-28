package com.fundadvisor.sim.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundadvisor.integration.llm.LlmService;
import com.fundadvisor.market.dto.SnapshotItem;
import com.fundadvisor.market.service.MarketSnapshotService;
import com.fundadvisor.news.service.NewsService;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.sim.dto.SimDecisionAction;
import com.fundadvisor.sim.dto.SimDecisionResult;
import com.fundadvisor.sim.dto.SimDashboardResponse;
import com.fundadvisor.sim.dto.SimInitResponse;
import com.fundadvisor.sim.dto.SimResetResponse;
import com.fundadvisor.sim.dto.SimRunConfirmRequest;
import com.fundadvisor.sim.dto.SimRunPreviewResponse;
import com.fundadvisor.sim.dto.SimRunStartResponse;
import com.fundadvisor.sim.entity.SimAccountEntity;
import com.fundadvisor.sim.entity.SimPositionEntity;
import com.fundadvisor.sim.entity.SimRunEntity;
import com.fundadvisor.sim.entity.SimTradeEntity;
import com.fundadvisor.sim.mapper.SimAccountMapper;
import com.fundadvisor.sim.mapper.SimPositionMapper;
import com.fundadvisor.sim.mapper.SimRunMapper;
import com.fundadvisor.sim.mapper.SimTradeMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.atLeastOnce;

@ExtendWith(MockitoExtension.class)
class SimServiceTest {
    @Mock
    private PositionMapper positionMapper;
    @Mock
    private SimAccountMapper simAccountMapper;
    @Mock
    private SimPositionMapper simPositionMapper;
    @Mock
    private SimRunMapper simRunMapper;
    @Mock
    private SimTradeMapper simTradeMapper;
    @Mock
    private MarketSnapshotService marketSnapshotService;
    @Mock
    private NewsService newsService;
    @Mock
    private LlmService llmService;
    @Mock
    private TransactionTemplate transactionTemplate;

    private SimService service;

    @BeforeEach
    void setUp() {
        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation -> invocation.getArgument(0, org.springframework.transaction.support.TransactionCallback.class).doInTransaction(null));

        Map<String, Object> defaultLlm = new LinkedHashMap<String, Object>();
        defaultLlm.put("actions", Collections.<Map<String, Object>>emptyList());
        lenient().when(llmService.generateJson(org.mockito.ArgumentMatchers.anyString(), any(LlmService.LlmStreamListener.class)))
                .thenReturn(defaultLlm);

        service = new SimService(
                positionMapper,
                simAccountMapper,
                simPositionMapper,
                simRunMapper,
                simTradeMapper,
                marketSnapshotService,
                newsService,
                llmService,
                new ObjectMapper().findAndRegisterModules(),
                Runnable::run,
                transactionTemplate
        ) {
            @Override
            protected LocalDate currentDate() {
                return LocalDate.of(2026, 3, 27);
            }

            @Override
            protected java.time.LocalTime currentTime() {
                return java.time.LocalTime.of(15, 0);
            }
        };
    }

    @Test
    void initShouldScaleRealPositionsIntoTenThousandPrincipal() {
        UserEntity user = user(1L);
        PositionEntity first = realPosition("000001", 6000d, 12d, 500d);
        PositionEntity second = realPosition("110011", 4000d, 8d, 500d);

        when(positionMapper.selectList(any())).thenReturn(Arrays.asList(first, second));
        when(simAccountMapper.selectOne(any())).thenReturn(null);
        when(simAccountMapper.insert(any())).thenAnswer(invocation -> {
            SimAccountEntity account = invocation.getArgument(0);
            account.setId(88L);
            return 1;
        });

        SimInitResponse response = service.init(user);

        assertThat(response.getAccountId()).isEqualTo(88L);
        assertThat(response.getInitialPrincipal()).isCloseTo(10000d, within(0.0001d));
        assertThat(response.getCashBalance()).isCloseTo(0d, within(0.0001d));
        assertThat(response.getPositionCount()).isEqualTo(2);

        ArgumentCaptor<SimPositionEntity> captor = ArgumentCaptor.forClass(SimPositionEntity.class);
        verify(simPositionMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).hasSize(2);
        assertThat(captor.getAllValues().get(0).getAmount()).isCloseTo(6000d, within(0.0001d));
        assertThat(captor.getAllValues().get(0).getUnits()).isCloseTo(500d, within(0.0001d));
        assertThat(captor.getAllValues().get(1).getAmount()).isCloseTo(4000d, within(0.0001d));
        assertThat(captor.getAllValues().get(1).getUnits()).isCloseTo(500d, within(0.0001d));
    }

    @Test
    void initShouldMirrorRealHoldingsAndKeepCashWhenRealHoldingsAreBelowTenThousand() {
        UserEntity user = user(1L);
        PositionEntity first = realPosition("000001", 3000d, 12d, 250d);
        PositionEntity second = realPosition("110011", 2000d, 8d, 250d);

        when(positionMapper.selectList(any())).thenReturn(Arrays.asList(first, second));
        when(simAccountMapper.selectOne(any())).thenReturn(null);
        when(simAccountMapper.insert(any())).thenAnswer(invocation -> {
            SimAccountEntity account = invocation.getArgument(0);
            account.setId(66L);
            return 1;
        });

        SimInitResponse response = service.init(user);

        assertThat(response.getAccountId()).isEqualTo(66L);
        assertThat(response.getInitialPrincipal()).isCloseTo(5000d, within(0.0001d));
        assertThat(response.getCashBalance()).isCloseTo(5000d, within(0.0001d));
        assertThat(response.getPositionCount()).isEqualTo(2);

        ArgumentCaptor<SimPositionEntity> captor = ArgumentCaptor.forClass(SimPositionEntity.class);
        verify(simPositionMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).hasSize(2);
        assertThat(captor.getAllValues().get(0).getAmount()).isCloseTo(3000d, within(0.0001d));
        assertThat(captor.getAllValues().get(0).getUnits()).isCloseTo(250d, within(0.0001d));
        assertThat(captor.getAllValues().get(1).getAmount()).isCloseTo(2000d, within(0.0001d));
        assertThat(captor.getAllValues().get(1).getUnits()).isCloseTo(250d, within(0.0001d));
    }

    @Test
    void initShouldKeepAlmostAllCashWhenRealHoldingsAreTiny() {
        UserEntity user = user(1L);
        PositionEntity first = realPosition("A", 1d, 1d, 1d);
        PositionEntity second = realPosition("B", 1d, 1d, 1d);
        PositionEntity third = realPosition("C", 1d, 1d, 1d);

        when(positionMapper.selectList(any())).thenReturn(Arrays.asList(first, second, third));
        when(simAccountMapper.selectOne(any())).thenReturn(null);
        when(simAccountMapper.insert(any())).thenAnswer(invocation -> {
            SimAccountEntity account = invocation.getArgument(0);
            account.setId(99L);
            return 1;
        });

        SimInitResponse response = service.init(user);

        assertThat(response.getInitialPrincipal()).isCloseTo(3d, within(0.0001d));
        assertThat(response.getCashBalance()).isCloseTo(9997d, within(0.0001d));
    }

    @Test
    void executeDecisionShouldBuyWithCashAndCreateTrade() {
        SimAccountEntity account = account(10L, 1L, 1000d);
        SimRunEntity run = run(20L, 10L, 1L, LocalDate.of(2026, 3, 26));
        SimDecisionResult result = new SimDecisionResult();
        SimDecisionAction action = new SimDecisionAction();
        action.setCode("000001");
        action.setName("Test Fund");
        action.setAssetType("cn_fund");
        action.setMarket("CN");
        action.setAction("BUY");
        action.setAmount(500d);
        result.setActions(Collections.singletonList(action));

        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", 2d);

        when(simPositionMapper.selectList(any())).thenReturn(Collections.emptyList());

        SimDecisionResult executed = service.executeDecision(account, run, result, Collections.singletonList(snapshot));

        // T+1: executeDecision only records PENDING trades; it does not mutate cash/positions immediately.
        assertThat(account.getCashBalance()).isCloseTo(1000d, within(0.0001d));
        assertThat(executed.getActions()).hasSize(1);
        assertThat(executed.getActions().get(0).getStatus()).isEqualTo("submitted");
        assertThat(executed.getActions().get(0).getExecutedAmount()).isCloseTo(500d, within(0.0001d));
        assertThat(executed.getActions().get(0).getExecutedUnits()).isCloseTo(250d, within(0.0001d));

        verify(simTradeMapper).insert(any(SimTradeEntity.class));
        verify(simPositionMapper, never()).insert(any(SimPositionEntity.class));
        verify(simPositionMapper, never()).updateById(any(SimPositionEntity.class));
        verify(simAccountMapper, never()).updateById(account);
    }

    @Test
    void executeDecisionShouldNotRoundUpBuyUnitsBeyondCashLimit() {
        SimAccountEntity account = account(10L, 1L, 1d);
        SimRunEntity run = run(20L, 10L, 1L, LocalDate.of(2026, 3, 26));
        SimDecisionResult result = new SimDecisionResult();
        SimDecisionAction action = new SimDecisionAction();
        action.setCode("000001");
        action.setName("Test Fund");
        action.setAssetType("cn_fund");
        action.setMarket("CN");
        action.setAction("BUY");
        action.setAmount(1d);
        result.setActions(Collections.singletonList(action));

        double trickyPrice = 1d / 3.0000505d;
        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", trickyPrice);

        when(simPositionMapper.selectList(any())).thenReturn(Collections.emptyList());

        SimDecisionResult executed = service.executeDecision(account, run, result, Collections.singletonList(snapshot));

        assertThat(executed.getActions()).hasSize(1);
        assertThat(executed.getActions().get(0).getStatus()).isEqualTo("submitted");
        assertThat(executed.getActions().get(0).getExecutedAmount()).isCloseTo(1d, within(0.0001d));
        assertThat(executed.getActions().get(0).getExecutedUnits()).isCloseTo(3d, within(0.00001d));

        ArgumentCaptor<SimTradeEntity> captor = ArgumentCaptor.forClass(SimTradeEntity.class);
        verify(simTradeMapper).insert(captor.capture());
        assertThat(captor.getValue().getUnits()).isCloseTo(3d, within(0.00001d));
    }

    @Test
    void executeDecisionShouldSkipWhenPricingIsNotUsableForTrade() {
        SimAccountEntity account = account(10L, 1L, 1000d);
        SimRunEntity run = run(20L, 10L, 1L, LocalDate.of(2026, 3, 26));
        SimDecisionResult result = new SimDecisionResult();
        SimDecisionAction action = new SimDecisionAction();
        action.setCode("000001");
        action.setName("Test Fund");
        action.setAssetType("cn_fund");
        action.setMarket("CN");
        action.setAction("BUY");
        action.setAmount(500d);
        result.setActions(Collections.singletonList(action));

        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", 2d);
        snapshot.setDisplayValueLabel("上一净值");
        snapshot.setPricingUsableForTrade(Boolean.FALSE);

        when(simPositionMapper.selectList(any())).thenReturn(Collections.emptyList());

        SimDecisionResult executed = service.executeDecision(account, run, result, Collections.singletonList(snapshot));

        assertThat(account.getCashBalance()).isCloseTo(1000d, within(0.0001d));
        assertThat(executed.getActions()).hasSize(1);
        assertThat(executed.getActions().get(0).getStatus()).isEqualTo("skipped");
        assertThat(executed.getActions().get(0).getReason()).contains("上一净值");
        verify(simTradeMapper, org.mockito.Mockito.never()).insert(any(SimTradeEntity.class));
    }

    @Test
    void executeDecisionShouldCloseExistingPositionAndCreateTrade() {
        SimAccountEntity account = account(10L, 1L, 100d);
        SimRunEntity run = run(20L, 10L, 1L, LocalDate.of(2026, 3, 26));
        SimPositionEntity existing = simPosition("000001", 100d, 3d, 300d);

        SimDecisionResult result = new SimDecisionResult();
        SimDecisionAction action = new SimDecisionAction();
        action.setCode("000001");
        action.setName("Test Fund");
        action.setAssetType("cn_fund");
        action.setMarket("CN");
        action.setAction("CLOSE");
        action.setAmount(999d);
        result.setActions(Collections.singletonList(action));

        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", 4d);

        when(simPositionMapper.selectList(any())).thenReturn(Collections.singletonList(existing));

        SimDecisionResult executed = service.executeDecision(account, run, result, Collections.singletonList(snapshot));

        // T+1: executeDecision only records PENDING trades; it does not mutate cash/positions immediately.
        assertThat(account.getCashBalance()).isCloseTo(100d, within(0.0001d));
        assertThat(existing.getUnits()).isCloseTo(100d, within(0.0001d));
        assertThat(existing.getAvgCost()).isCloseTo(3d, within(0.0001d));
        assertThat(existing.getAmount()).isCloseTo(300d, within(0.0001d));
        assertThat(executed.getActions().get(0).getStatus()).isEqualTo("submitted");
        assertThat(executed.getActions().get(0).getExecutedUnits()).isCloseTo(100d, within(0.0001d));
        assertThat(executed.getActions().get(0).getExecutedAmount()).isCloseTo(400d, within(0.0001d));

        verify(simTradeMapper).insert(any(SimTradeEntity.class));
        verify(simPositionMapper, never()).updateById(existing);
        verify(simAccountMapper, never()).updateById(account);
    }

    @Test
    void previewShouldGenerateDecisionWithoutMutatingAccountOrTrades() {
        UserEntity user = user(1L);
        SimAccountEntity account = account(10L, 1L, 1200d);
        SimPositionEntity position = simPosition("000001", 100d, 10d, 1000d);
        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", 10d);
        snapshot.setPositionAmount(1000d);
        snapshot.setDayChangePct(-2d);

        when(simAccountMapper.selectOne(any())).thenReturn(account);
        when(simPositionMapper.selectList(any())).thenReturn(Collections.singletonList(position));
        when(marketSnapshotService.buildSnapshotForPosition(any(PositionEntity.class))).thenReturn(snapshot);
        when(newsService.buildNewsResponse(any())).thenReturn(null);

        SimRunPreviewResponse preview = service.startRun(user);

        assertThat(preview.getStatus()).isEqualTo("preview_ready");
        assertThat(preview.getPreviewId()).isNotBlank();
        assertThat(preview.getResult()).isNotNull();
        assertThat(preview.getResult().getActions()).isNotEmpty();
        verify(simRunMapper, never()).insert(any(SimRunEntity.class));
        verify(simTradeMapper, never()).insert(any(SimTradeEntity.class));
        verify(simAccountMapper, never()).updateById(any(SimAccountEntity.class));
    }

    @Test
    void startRunShouldFallbackToRulesWhenLlmFails() {
        UserEntity user = user(1L);
        SimAccountEntity account = account(10L, 1L, 1200d);
        SimPositionEntity position = simPosition("000001", 100d, 10d, 1000d);
        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", 10d);
        snapshot.setPositionAmount(1000d);
        snapshot.setDayChangePct(-2d);

        when(simAccountMapper.selectOne(any())).thenReturn(account);
        when(simPositionMapper.selectList(any())).thenReturn(Collections.singletonList(position));
        when(marketSnapshotService.buildSnapshotForPosition(any(PositionEntity.class))).thenReturn(snapshot);
        when(newsService.buildNewsResponse(any())).thenReturn(null);

        when(llmService.generateJson(org.mockito.ArgumentMatchers.anyString(), any(LlmService.LlmStreamListener.class)))
                .thenThrow(new RuntimeException("LLM error"));

        SimRunPreviewResponse preview = service.startRun(user);

        assertThat(preview.getStatus()).isEqualTo("preview_ready");
        assertThat(preview.getResult()).isNotNull();
        assertThat(preview.getResult().getActions()).isNotEmpty();
        assertThat(preview.getResult().getProvider()).isEqualTo("rules");
        assertThat(preview.getResult().getProviderDetail()).contains("模型调用失败");

        verify(llmService).generateJson(org.mockito.ArgumentMatchers.anyString(), any(LlmService.LlmStreamListener.class));
    }

    @Test
    void confirmShouldExecutePreviewAndCreateRun() {
        UserEntity user = user(1L);
        SimAccountEntity account = account(10L, 1L, 1200d);
        SimPositionEntity position = simPosition("000001", 100d, 10d, 1000d);
        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", 10d);
        snapshot.setPositionAmount(1000d);
        snapshot.setDayChangePct(-2d);

        when(simAccountMapper.selectOne(any())).thenReturn(account);
        when(simPositionMapper.selectList(any())).thenReturn(Collections.singletonList(position));
        when(marketSnapshotService.buildSnapshotForPosition(any(PositionEntity.class))).thenReturn(snapshot);
        when(newsService.buildNewsResponse(any())).thenReturn(null);
        when(simRunMapper.insert(any())).thenAnswer(invocation -> {
            SimRunEntity run = invocation.getArgument(0);
            run.setId(88L);
            return 1;
        });
        when(simRunMapper.selectById(88L)).thenAnswer(invocation -> {
            SimRunEntity run = new SimRunEntity();
            run.setId(88L);
            run.setUserId(1L);
            run.setAccountId(10L);
            run.setRunDate(LocalDate.of(2026, 3, 27));
            return run;
        });

        SimRunPreviewResponse preview = service.startRun(user);
        SimRunConfirmRequest confirmRequest = new SimRunConfirmRequest();
        confirmRequest.setPreviewId(preview.getPreviewId());

        SimRunStartResponse response = service.confirmRun(user, confirmRequest);

        assertThat(response.getStatus()).isEqualTo("started");
        assertThat(response.getRunId()).isEqualTo(88L);
        verify(simRunMapper).insert(any(SimRunEntity.class));
        verify(simTradeMapper).insert(any(SimTradeEntity.class));
        verify(simAccountMapper, org.mockito.Mockito.atLeastOnce()).updateById(account);
        assertThat(account.getLastRunDate()).isEqualTo(LocalDate.of(2026, 3, 27));
    }

    @Test
    void sameDayShouldAllowMultiplePreviewsButRejectSecondConfirmAfterSuccess() {
        UserEntity user = user(1L);
        SimAccountEntity account = account(10L, 1L, 1200d);
        SimPositionEntity position = simPosition("000001", 100d, 10d, 1000d);
        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", 10d);
        snapshot.setPositionAmount(1000d);
        snapshot.setDayChangePct(-2d);

        when(simAccountMapper.selectOne(any())).thenReturn(account);
        when(simPositionMapper.selectList(any())).thenReturn(Collections.singletonList(position));
        when(marketSnapshotService.buildSnapshotForPosition(any(PositionEntity.class))).thenReturn(snapshot);
        when(newsService.buildNewsResponse(any())).thenReturn(null);
        when(simRunMapper.insert(any())).thenAnswer(invocation -> {
            SimRunEntity run = invocation.getArgument(0);
            run.setId(99L);
            return 1;
        });
        when(simRunMapper.selectById(99L)).thenAnswer(invocation -> {
            SimRunEntity run = new SimRunEntity();
            run.setId(99L);
            run.setUserId(1L);
            run.setAccountId(10L);
            run.setRunDate(LocalDate.of(2026, 3, 27));
            return run;
        });

        SimRunPreviewResponse firstPreview = service.startRun(user);
        SimRunPreviewResponse secondPreview = service.startRun(user);

        assertThat(firstPreview.getPreviewId()).isNotEqualTo(secondPreview.getPreviewId());

        SimRunConfirmRequest confirmRequest = new SimRunConfirmRequest();
        confirmRequest.setPreviewId(firstPreview.getPreviewId());
        service.confirmRun(user, confirmRequest);

        SimRunConfirmRequest secondConfirm = new SimRunConfirmRequest();
        secondConfirm.setPreviewId(secondPreview.getPreviewId());
        assertThatThrownBy(() -> service.confirmRun(user, secondConfirm))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("今天已经执行过");
    }

    @Test
    void resetShouldDeleteAccountDataAndReturnClearedTrue() {
        UserEntity user = user(1L);
        SimAccountEntity account = account(10L, 1L, 1200d);

        when(simAccountMapper.selectOne(any())).thenReturn(account);

        SimResetResponse response = service.reset(user);

        assertThat(response.getStatus()).isEqualTo("reset");
        assertThat(response.isCleared()).isTrue();
        verify(simTradeMapper).delete(any());
        verify(simRunMapper).delete(any());
        verify(simPositionMapper).delete(any());
        verify(simAccountMapper).deleteById(10L);
    }

    @Test
    void resetShouldBeIdempotentWhenAccountDoesNotExist() {
        UserEntity user = user(1L);

        when(simAccountMapper.selectOne(any())).thenReturn(null);

        SimResetResponse response = service.reset(user);

        assertThat(response.getStatus()).isEqualTo("reset");
        assertThat(response.isCleared()).isFalse();
        verify(simTradeMapper, never()).delete(any());
        verify(simRunMapper, never()).delete(any());
        verify(simPositionMapper, never()).delete(any());
        verify(simAccountMapper, never()).deleteById(org.mockito.ArgumentMatchers.<java.io.Serializable>any());
    }

    @Test
    void resetShouldInvalidateExistingPreview() {
        UserEntity user = user(1L);
        SimAccountEntity account = account(10L, 1L, 1200d);
        SimPositionEntity position = simPosition("000001", 100d, 10d, 1000d);
        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", 10d);
        snapshot.setPositionAmount(1000d);
        snapshot.setDayChangePct(-2d);

        when(simAccountMapper.selectOne(any())).thenReturn(account);
        when(simPositionMapper.selectList(any())).thenReturn(Collections.singletonList(position));
        when(marketSnapshotService.buildSnapshotForPosition(any(PositionEntity.class))).thenReturn(snapshot);
        when(newsService.buildNewsResponse(any())).thenReturn(null);

        SimRunPreviewResponse preview = service.startRun(user);

        SimResetResponse response = service.reset(user);
        assertThat(response.isCleared()).isTrue();

        SimRunConfirmRequest confirmRequest = new SimRunConfirmRequest();
        confirmRequest.setPreviewId(preview.getPreviewId());
        assertThatThrownBy(() -> service.confirmRun(user, confirmRequest))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("预览已失效");
        verify(simTradeMapper).delete(any());
        verify(simRunMapper).delete(any());
        verify(simPositionMapper).delete(any());
        verify(simAccountMapper).deleteById(10L);
        verify(simAccountMapper, atLeastOnce()).selectOne(any());
    }

    @Test
    void getDashboardShouldExcludeCashFromAccountProfit() {
        UserEntity user = user(1L);
        SimAccountEntity account = account(10L, 1L, 2000d);
        account.setInitialPrincipal(8000d);
        account.setStartingAsset(10000d);
        SimPositionEntity position = simPosition("000001", 100d, 80d, 8000d);
        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", 70d);
        snapshot.setPositionAmount(7000d);

        when(simAccountMapper.selectOne(any())).thenReturn(account);
        when(simRunMapper.selectList(any())).thenReturn(Collections.<SimRunEntity>emptyList());
        when(simRunMapper.selectOne(any())).thenReturn(null);
        when(simTradeMapper.selectList(any())).thenReturn(Collections.<SimTradeEntity>emptyList());
        when(positionMapper.selectList(any())).thenReturn(Collections.<PositionEntity>emptyList());
        when(simPositionMapper.selectList(any())).thenReturn(Collections.singletonList(position));
        when(marketSnapshotService.buildSnapshotForPosition(any(PositionEntity.class))).thenReturn(snapshot);

        SimDashboardResponse dashboard = service.getDashboard(user);

        assertThat(dashboard.getMarketValue()).isCloseTo(7000d, within(0.0001d));
        assertThat(dashboard.getLatestAsset()).isCloseTo(9000d, within(0.0001d));
        assertThat(dashboard.getHoldingProfit()).isCloseTo(-1000d, within(0.0001d));
        assertThat(dashboard.getHoldingReturnPct()).isCloseTo(-12.5d, within(0.0001d));
        assertThat(dashboard.getAccountProfit()).isCloseTo(-1000d, within(0.0001d));
        assertThat(dashboard.getAccountReturnPct()).isCloseTo(-12.5d, within(0.0001d));
    }

    @Test
    void getDashboardShouldUseShortCacheForRepeatedReads() {
        UserEntity user = user(1L);
        SimAccountEntity account = account(10L, 1L, 1200d);
        SimPositionEntity position = simPosition("000001", 100d, 10d, 1000d);
        SnapshotItem snapshot = snapshot("000001", "Test Fund", "cn_fund", "CN", "CNY", 10d);
        snapshot.setPositionAmount(1000d);

        when(simAccountMapper.selectOne(any())).thenReturn(account);
        when(simRunMapper.selectList(any())).thenReturn(Collections.<SimRunEntity>emptyList());
        when(simRunMapper.selectOne(any())).thenReturn(null);
        when(simTradeMapper.selectList(any())).thenReturn(Collections.<SimTradeEntity>emptyList());
        when(positionMapper.selectList(any())).thenReturn(Collections.<PositionEntity>emptyList());
        when(simPositionMapper.selectList(any())).thenReturn(Collections.singletonList(position));
        when(marketSnapshotService.buildSnapshotForPosition(any(PositionEntity.class))).thenReturn(snapshot);

        service.getDashboard(user);
        service.getDashboard(user);

        verify(marketSnapshotService, org.mockito.Mockito.times(1)).buildSnapshotForPosition(any(PositionEntity.class));
    }

    private UserEntity user(Long id) {
        UserEntity user = new UserEntity();
        user.setId(id);
        return user;
    }

    private PositionEntity realPosition(String code, Double amount, Double avgCost, Double units) {
        PositionEntity position = new PositionEntity();
        position.setUserId(1L);
        position.setAssetType("cn_fund");
        position.setMarket("CN");
        position.setCode(code);
        position.setName("Fund-" + code);
        position.setCurrency("CNY");
        position.setAmount(amount);
        position.setAvgCost(avgCost);
        position.setUnits(units);
        return position;
    }

    private SimAccountEntity account(Long id, Long userId, Double cash) {
        SimAccountEntity account = new SimAccountEntity();
        account.setId(id);
        account.setUserId(userId);
        account.setInitialPrincipal(10000d);
        account.setStartingAsset(2200d);
        account.setCashBalance(cash);
        account.setStatus("active");
        return account;
    }

    private SimRunEntity run(Long id, Long accountId, Long userId, LocalDate runDate) {
        SimRunEntity run = new SimRunEntity();
        run.setId(id);
        run.setAccountId(accountId);
        run.setUserId(userId);
        run.setRunDate(runDate);
        return run;
    }

    private SimPositionEntity simPosition(String code, Double units, Double avgCost, Double amount) {
        SimPositionEntity position = new SimPositionEntity();
        position.setId(101L);
        position.setAccountId(10L);
        position.setAssetType("cn_fund");
        position.setMarket("CN");
        position.setCode(code);
        position.setName("Fund-" + code);
        position.setCurrency("CNY");
        position.setUnits(units);
        position.setAvgCost(avgCost);
        position.setAmount(amount);
        return position;
    }

    private SnapshotItem snapshot(String code, String name, String assetType, String market, String currency, Double latestPrice) {
        SnapshotItem snapshot = new SnapshotItem();
        snapshot.setCode(code);
        snapshot.setName(name);
        snapshot.setAssetType(assetType);
        snapshot.setMarket(market);
        snapshot.setCurrency(currency);
        snapshot.setLatestPriceOrNav(latestPrice);
        snapshot.setPricingUsableForTrade(Boolean.TRUE);
        return snapshot;
    }
}
