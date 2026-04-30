package com.fundadvisor.position.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fundadvisor.common.exception.NotFoundException;
import com.fundadvisor.market.service.CnMarketService;
import com.fundadvisor.market.service.MarketSnapshotService;
import com.fundadvisor.market.service.UsMarketService;
import com.fundadvisor.position.dto.PositionRequest;
import com.fundadvisor.position.dto.PositionResolveResponse;
import com.fundadvisor.position.dto.PositionResponse;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class PositionService {

    private static final class PositionIdentity {
        private final String assetType;
        private final String code;
        private final String name;
        private final boolean found;

        private PositionIdentity(String assetType, String code, String name, boolean found) {
            this.assetType = assetType;
            this.code = code;
            this.name = name;
            this.found = found;
        }
    }

    private final PositionMapper positionMapper;
    private final CnMarketService cnMarketService;
    private final UsMarketService usMarketService;
    private final MarketSnapshotService marketSnapshotService;

    public PositionService(PositionMapper positionMapper,
                           CnMarketService cnMarketService,
                           UsMarketService usMarketService,
                           MarketSnapshotService marketSnapshotService) {
        this.positionMapper = positionMapper;
        this.cnMarketService = cnMarketService;
        this.usMarketService = usMarketService;
        this.marketSnapshotService = marketSnapshotService;
    }

    public List<PositionResponse> list(UserEntity user) {
        List<PositionResponse> items = new ArrayList<PositionResponse>();
        for (PositionEntity entity : positionMapper.selectList(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getUserId, user.getId())
                .orderByDesc(PositionEntity::getUpdatedAt))) {
            PositionResponse response = toResponse(entity);
            // 填充关联板块及板块实时涨跌
            String sectorBoard = marketSnapshotService.inferSectorBoard(entity, null);
            response.setSectorBoard(sectorBoard);
            try {
                response.setSectorBoardChangePct(cnMarketService.fetchSectorChangePct(sectorBoard));
            } catch (Exception ignored) {
                response.setSectorBoardChangePct(null);
            }
            items.add(response);
        }
        return items;
    }

    public PositionResolveResponse resolve(String assetType, String code) {
        String cleanedAssetType = safeTrim(assetType);
        PositionIdentity identity = cleanedAssetType.isEmpty()
                ? detectPositionIdentity(code)
                : resolveWithAssetType(cleanedAssetType, code);

        PositionResolveResponse response = new PositionResolveResponse();
        response.setCode(identity.code);
        response.setName(identity.found ? identity.name : "");
        response.setFound(identity.found);

        if (!identity.assetType.isEmpty()) {
            response.setAssetType(identity.assetType);
            response.setMarket(marketForAssetType(identity.assetType));
            response.setCurrency(currencyForAssetType(identity.assetType));
        }

        if (identity.found) {
            response.setMessage(resolveSuccessMessage(identity.assetType));
        } else {
            response.setMessage(cleanedAssetType.isEmpty()
                    ? "未能自动识别，请确认代码后重试"
                    : "未能自动识别，请手动补充名称");
        }
        return response;
    }

    public PositionResponse create(UserEntity user, PositionRequest request) {
        PositionEntity entity = new PositionEntity();
        entity.setUserId(user.getId());
        apply(entity, request);
        positionMapper.insert(entity);
        return toResponse(entity);
    }

    public PositionResponse update(UserEntity user, Long id, PositionRequest request) {
        PositionEntity entity = positionMapper.selectOne(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getId, id)
                .eq(PositionEntity::getUserId, user.getId())
                .last("limit 1"));
        if (entity == null) {
            throw new NotFoundException("Position not found");
        }
        apply(entity, request);
        positionMapper.updateById(entity);
        return toResponse(entity);
    }

    public void delete(UserEntity user, Long id) {
        PositionEntity entity = positionMapper.selectOne(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getId, id)
                .eq(PositionEntity::getUserId, user.getId())
                .last("limit 1"));
        if (entity == null) {
            throw new NotFoundException("Position not found");
        }
        positionMapper.deleteById(entity.getId());
    }

    private void apply(PositionEntity entity, PositionRequest request) {
        PositionIdentity identity = resolveIdentityForSave(request.getAssetType(), request.getCode());
        String assetType = identity.assetType;
        String code = identity.code;
        String name = identity.name;
        String notes = safeTrim(request.getNotes());

        if (name.isEmpty()) {
            if ("us_etf".equals(assetType)) {
                throw new IllegalArgumentException("无法识别该美股 ETF 代码");
            }
            throw new IllegalArgumentException("请输入名称，或使用可识别的中国基金/ETF 代码");
        }

        entity.setAssetType(assetType);
        entity.setCode(code);
        entity.setName(name);
        entity.setUnits(request.getUnits());
        entity.setAvgCost(request.getAvgCost());
        entity.setAmount(request.getRecordedAmount() == null ? round2(request.getUnits() * request.getAvgCost()) : request.getRecordedAmount());
        entity.setLastBuyDate(request.getLastBuyDate());
        entity.setNotes(notes.isEmpty() ? null : notes);
        entity.setMarket(marketForAssetType(assetType));
        entity.setCurrency(currencyForAssetType(assetType));
    }

    private PositionIdentity resolveIdentityForSave(String assetType, String code) {
        String cleanedAssetType = safeTrim(assetType);
        if (!cleanedAssetType.isEmpty()) {
            return resolveWithAssetType(cleanedAssetType, code);
        }
        PositionIdentity detected = detectPositionIdentity(code);
        if (!detected.found || detected.assetType.isEmpty()) {
            throw new IllegalArgumentException("未能自动识别资产类型，请确认代码后重试");
        }
        return detected;
    }

    private PositionIdentity detectPositionIdentity(String code) {
        String cleanedCode = normalizeRawCode(code);
        if (cleanedCode.isEmpty()) {
            throw new IllegalArgumentException("code is required");
        }
        if (isUsTicker(cleanedCode)) {
            String normalizedCode = cleanedCode.toUpperCase();
            String resolvedName = resolveAutoName("us_etf", normalizedCode);
            return new PositionIdentity(resolvedName.isEmpty() ? "" : "us_etf", normalizedCode, resolvedName, !resolvedName.isEmpty());
        }
        if (isCnCode(cleanedCode)) {
            String fundName = resolveAutoName("cn_fund", cleanedCode);
            String etfName = safeTrim(cnMarketService.resolveCnEtfNameStrict(cleanedCode));
            if (!fundName.isEmpty()) {
                if (shouldTreatAsCnEtf(fundName, etfName)) {
                    return new PositionIdentity("cn_etf", cleanedCode, etfName, true);
                }
                return new PositionIdentity("cn_fund", cleanedCode, fundName, true);
            }
            if (isLikelyCnEtfName(etfName)) {
                return new PositionIdentity("cn_etf", cleanedCode, etfName, true);
            }
            return new PositionIdentity("", cleanedCode, "", false);
        }
        throw new IllegalArgumentException("请输入 6 位基金/ETF 代码或美股 ETF 代码");
    }

    private PositionIdentity resolveWithAssetType(String assetType, String code) {
        validateAssetType(assetType);
        String normalizedCode = normalizeCode(assetType, code);
        String resolvedName = resolveAutoName(assetType, normalizedCode);
        return new PositionIdentity(assetType, normalizedCode, resolvedName, !resolvedName.isEmpty());
    }

    private void validateAssetType(String assetType) {
        if (!"us_etf".equals(assetType) && !"cn_etf".equals(assetType) && !"cn_fund".equals(assetType)) {
            throw new IllegalArgumentException("Unsupported asset_type");
        }
    }

    private String resolveAutoName(String assetType, String code) {
        try {
            if ("us_etf".equals(assetType)) {
                String resolved = usMarketService.resolveName(code);
                return resolved == null ? "" : resolved.trim();
            }
            String resolved = cnMarketService.resolveName(assetType, code);
            return resolved == null ? "" : resolved.trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    private String resolveSuccessMessage(String assetType) {
        if ("us_etf".equals(assetType)) {
            return "已识别美股 ETF";
        }
        if ("cn_etf".equals(assetType)) {
            return "已识别中国 ETF";
        }
        return "已识别中国基金";
    }

    private String marketForAssetType(String assetType) {
        return "us_etf".equals(assetType) ? "US" : "CN";
    }

    private String currencyForAssetType(String assetType) {
        return "us_etf".equals(assetType) ? "USD" : "CNY";
    }

    private PositionResponse toResponse(PositionEntity entity) {
        PositionResponse response = new PositionResponse();
        response.setId(entity.getId());
        response.setAssetType(entity.getAssetType());
        response.setMarket(entity.getMarket());
        response.setCode(entity.getCode());
        response.setName(entity.getName());
        response.setCurrency(entity.getCurrency());
        response.setUnits(entity.getUnits());
        response.setAvgCost(entity.getAvgCost());
        response.setRecordedAmount(entity.getAmount());
        response.setLastBuyDate(entity.getLastBuyDate());
        response.setNotes(entity.getNotes());
        response.setCreatedAt(entity.getCreatedAt());
        response.setUpdatedAt(entity.getUpdatedAt());
        return response;
    }

    private String normalizeCode(String assetType, String code) {
        String cleaned = normalizeRawCode(code);
        return "us_etf".equals(assetType) ? cleaned.toUpperCase() : cleaned;
    }

    private String normalizeRawCode(String code) {
        return safeTrim(code).replaceAll("\\s+", "");
    }

    private boolean isCnCode(String code) {
        return code.matches("\\d{6}");
    }

    private boolean isUsTicker(String code) {
        return code.matches("[A-Za-z][A-Za-z0-9._-]{0,31}");
    }

    private boolean isLikelyCnEtfName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        return name.contains("ETF");
    }

    private boolean shouldTreatAsCnEtf(String fundName, String etfName) {
        if (!isLikelyCnEtfName(etfName)) {
            return false;
        }
        String normalizedFundName = safeTrim(fundName);
        if (normalizedFundName.isEmpty()) {
            return true;
        }
        if (normalizedFundName.contains("联接")) {
            return false;
        }
        return normalizedFundName.contains("ETF");
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    private double round2(double value) {
        return Math.round(value * 100.0d) / 100.0d;
    }
}
