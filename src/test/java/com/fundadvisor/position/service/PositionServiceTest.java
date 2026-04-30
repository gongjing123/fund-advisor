package com.fundadvisor.position.service;

import com.fundadvisor.market.service.CnMarketService;
import com.fundadvisor.market.service.MarketSnapshotService;
import com.fundadvisor.market.service.UsMarketService;
import com.fundadvisor.position.dto.PositionRequest;
import com.fundadvisor.position.dto.PositionResolveResponse;
import com.fundadvisor.position.dto.PositionResponse;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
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
class PositionServiceTest {
    @Mock
    private PositionMapper positionMapper;
    @Mock
    private CnMarketService cnMarketService;
    @Mock
    private UsMarketService usMarketService;
    @Mock
    private MarketSnapshotService marketSnapshotService;

    private PositionService service;

    @BeforeEach
    void setUp() {
        service = new PositionService(positionMapper, cnMarketService, usMarketService, marketSnapshotService);
    }

    @Test
    void createShouldUseResolvedNameInsteadOfRequestName() {
        UserEntity user = user(1L);
        PositionRequest request = request("cn_fund", "270042", "错误旧名称");
        request.setNotes("  long term  ");
        request.setLastBuyDate(LocalDate.of(2026, 3, 27));

        when(cnMarketService.resolveName("cn_fund", "270042")).thenReturn("广发创新升级混合");
        when(positionMapper.insert(any())).thenReturn(1);

        PositionResponse response = service.create(user, request);

        assertThat(response.getName()).isEqualTo("广发创新升级混合");
        assertThat(response.getAssetType()).isEqualTo("cn_fund");
        assertThat(response.getMarket()).isEqualTo("CN");
        assertThat(response.getCurrency()).isEqualTo("CNY");
        assertThat(response.getRecordedAmount()).isCloseTo(240d, within(0.0001d));
        assertThat(response.getNotes()).isEqualTo("long term");
        assertThat(response.getLastBuyDate()).isEqualTo(LocalDate.of(2026, 3, 27));

        ArgumentCaptor<PositionEntity> captor = ArgumentCaptor.forClass(PositionEntity.class);
        verify(positionMapper).insert(captor.capture());
        PositionEntity saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(1L);
        assertThat(saved.getCode()).isEqualTo("270042");
        assertThat(saved.getName()).isEqualTo("广发创新升级混合");
        assertThat(saved.getAmount()).isCloseTo(240d, within(0.0001d));
        assertThat(saved.getNotes()).isEqualTo("long term");
    }

    @Test
    void updateShouldOverwriteExistingNameWithLatestResolvedName() {
        UserEntity user = user(1L);
        PositionEntity entity = new PositionEntity();
        entity.setId(99L);
        entity.setUserId(1L);
        entity.setAssetType("cn_fund");
        entity.setMarket("CN");
        entity.setCode("270042");
        entity.setName("历史错误名称");
        entity.setCurrency("CNY");
        entity.setUnits(10d);
        entity.setAvgCost(1.2d);
        entity.setAmount(12d);

        PositionRequest request = request("cn_fund", "270042", "前端旧名称");
        request.setUnits(120d);
        request.setAvgCost(1.5d);

        when(positionMapper.selectOne(any())).thenReturn(entity);
        when(cnMarketService.resolveName("cn_fund", "270042")).thenReturn("广发创新升级混合A");
        when(positionMapper.updateById(any())).thenReturn(1);

        PositionResponse response = service.update(user, 99L, request);

        assertThat(response.getName()).isEqualTo("广发创新升级混合A");
        assertThat(entity.getName()).isEqualTo("广发创新升级混合A");
        assertThat(entity.getUnits()).isCloseTo(120d, within(0.0001d));
        assertThat(entity.getAvgCost()).isCloseTo(1.5d, within(0.0001d));
        assertThat(entity.getAmount()).isCloseTo(180d, within(0.0001d));
        verify(positionMapper).updateById(entity);
    }

    @Test
    void createShouldRejectUnresolvedCodeEvenIfRequestProvidesName() {
        UserEntity user = user(1L);
        PositionRequest request = request("cn_fund", "270042", "手动输入名称");

        when(cnMarketService.resolveName("cn_fund", "270042")).thenReturn(" ");

        assertThatThrownBy(() -> service.create(user, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("请输入名称，或使用可识别的中国基金/ETF 代码");

        verify(positionMapper, never()).insert(any());
    }

    @Test
    void resolveShouldClassifyCnEtfWhenBothSourcesIndicateEtf() {
        when(cnMarketService.resolveCnEtfNameStrict("159941")).thenReturn("纳指ETF");
        when(cnMarketService.resolveName("cn_fund", "159941")).thenReturn("纳指ETF");

        PositionResolveResponse response = service.resolve(null, "159941");

        assertThat(response.isFound()).isTrue();
        assertThat(response.getAssetType()).isEqualTo("cn_etf");
        assertThat(response.getName()).isEqualTo("纳指ETF");
        assertThat(response.getMessage()).isEqualTo("已识别中国 ETF");
    }

    @Test
    void resolveShouldPreferCnFundWhenEtfEndpointReturnsNonEtfName() {
        when(cnMarketService.resolveCnEtfNameStrict("270042")).thenReturn("23金松01");
        when(cnMarketService.resolveName("cn_fund", "270042")).thenReturn("广发纳斯达克100ETF联接人民币(QDII)A");

        PositionResolveResponse response = service.resolve(null, "270042");

        assertThat(response.isFound()).isTrue();
        assertThat(response.getAssetType()).isEqualTo("cn_fund");
        assertThat(response.getName()).isEqualTo("广发纳斯达克100ETF联接人民币(QDII)A");
        assertThat(response.getMessage()).isEqualTo("已识别中国基金");
    }

    private UserEntity user(Long id) {
        UserEntity user = new UserEntity();
        user.setId(id);
        return user;
    }

    private PositionRequest request(String assetType, String code, String name) {
        PositionRequest request = new PositionRequest();
        request.setAssetType(assetType);
        request.setCode(code);
        request.setName(name);
        request.setUnits(100d);
        request.setAvgCost(2.4d);
        return request;
    }
}
