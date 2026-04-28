package com.fundadvisor.position.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fundadvisor.common.exception.NotFoundException;
import com.fundadvisor.position.dto.PositionActionRequest;
import com.fundadvisor.position.dto.PositionTradeResponse;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.entity.PositionTradeEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.position.mapper.PositionTradeMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class PositionTradeService {
    private final PositionMapper positionMapper;
    private final PositionTradeMapper positionTradeMapper;

    public PositionTradeService(PositionMapper positionMapper, PositionTradeMapper positionTradeMapper) {
        this.positionMapper = positionMapper;
        this.positionTradeMapper = positionTradeMapper;
    }

    @Transactional
    public PositionTradeResponse apply(UserEntity user, Long positionId, PositionActionRequest request) {
        PositionEntity position = positionMapper.selectOne(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getId, positionId)
                .eq(PositionEntity::getUserId, user.getId())
                .last("limit 1"));
        if (position == null) {
            throw new NotFoundException("Position not found");
        }

        String action = normalizeAction(request.getAction());
        Double price = requirePositive(request.getPrice(), "price must be positive");
        Double currentUnits = valueOrZero(position.getUnits());
        Double tradeUnits = resolveTradeUnits(action, currentUnits, request.getUnits());
        if (currentUnits <= 0d && !"BUY".equals(action)) {
            throw new IllegalArgumentException("Position has no units to sell");
        }
        if (("SELL".equals(action) || "CLOSE".equals(action)) && tradeUnits > currentUnits + 1e-9) {
            throw new IllegalArgumentException("Sell units exceed current position");
        }

        Double amount = round2(tradeUnits * price);
        PositionTradeEntity trade = new PositionTradeEntity();
        trade.setUserId(user.getId());
        trade.setPositionId(position.getId());
        trade.setAction(action);
        trade.setAssetType(position.getAssetType());
        trade.setMarket(position.getMarket());
        trade.setCode(position.getCode());
        trade.setName(position.getName());
        trade.setCurrency(position.getCurrency());
        trade.setUnits(tradeUnits);
        trade.setPrice(price);
        trade.setAmount(amount);
        trade.setTradeDate(request.getTradeDate() == null ? LocalDate.now() : request.getTradeDate());
        trade.setEffectiveDate(trade.getTradeDate() == null ? LocalDate.now().plusDays(1) : trade.getTradeDate().plusDays(1));
        trade.setStatus("PENDING");
        trade.setNotes(trimToNull(request.getNotes()));
        positionTradeMapper.insert(trade);

        // T+1 settlement: do NOT apply to position immediately
        return toResponse(trade);
    }

    public List<PositionTradeResponse> list(UserEntity user, Long positionId) {
        PositionEntity position = positionMapper.selectOne(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getId, positionId)
                .eq(PositionEntity::getUserId, user.getId())
                .last("limit 1"));
        if (position == null) {
            throw new NotFoundException("Position not found");
        }
        List<PositionTradeResponse> items = new ArrayList<PositionTradeResponse>();
        for (PositionTradeEntity entity : positionTradeMapper.selectList(new LambdaQueryWrapper<PositionTradeEntity>()
                .eq(PositionTradeEntity::getUserId, user.getId())
                .eq(PositionTradeEntity::getPositionId, positionId)
                .orderByDesc(PositionTradeEntity::getTradeDate)
                .orderByDesc(PositionTradeEntity::getCreatedAt))) {
            items.add(toResponse(entity));
        }
        return items;
    }

    @Transactional
    public int settleDueTrades(UserEntity user, LocalDate settleDate) {
        if (user == null || user.getId() == null) {
            return 0;
        }
        LocalDate date = settleDate == null ? LocalDate.now() : settleDate;
        List<PositionTradeEntity> dueTrades = positionTradeMapper.selectList(new LambdaQueryWrapper<PositionTradeEntity>()
                .eq(PositionTradeEntity::getUserId, user.getId())
                .eq(PositionTradeEntity::getStatus, "PENDING")
                .le(PositionTradeEntity::getEffectiveDate, date)
                .orderByAsc(PositionTradeEntity::getEffectiveDate)
                .orderByAsc(PositionTradeEntity::getCreatedAt));
        int settled = 0;
        for (PositionTradeEntity trade : dueTrades) {
            if (trade == null || trade.getId() == null) {
                continue;
            }
            PositionEntity position = positionMapper.selectOne(new LambdaQueryWrapper<PositionEntity>()
                    .eq(PositionEntity::getId, trade.getPositionId())
                    .eq(PositionEntity::getUserId, user.getId())
                    .last("limit 1"));
            if (position == null) {
                trade.setStatus("CANCELED");
                positionTradeMapper.updateById(trade);
                continue;
            }
            LocalDate effectiveDate = trade.getEffectiveDate() == null ? date : trade.getEffectiveDate();
            applyToPosition(position,
                    normalizeAction(trade.getAction()),
                    trade.getUnits(),
                    trade.getPrice(),
                    trade.getAmount(),
                    effectiveDate);
            positionMapper.updateById(position);
            trade.setStatus("EFFECTIVE");
            positionTradeMapper.updateById(trade);
            settled++;
        }
        return settled;
    }

    private void applyToPosition(PositionEntity position,
                                 String action,
                                 Double tradeUnits,
                                 Double price,
                                 Double amount,
                                 LocalDate tradeDate) {
        double currentUnits = valueOrZero(position.getUnits());
        double currentAvgCost = valueOrZero(position.getAvgCost());
        double newUnits;
        double newAvgCost = currentAvgCost;

        if ("BUY".equals(action)) {
            newUnits = currentUnits + tradeUnits;
            double currentCostAmount = currentUnits * currentAvgCost;
            newAvgCost = newUnits <= 0d ? 0d : round4((currentCostAmount + amount) / newUnits);
            position.setLastBuyDate(tradeDate);
        } else {
            newUnits = currentUnits - tradeUnits;
            if (newUnits < 0d) {
                throw new IllegalArgumentException("Sell units exceed current position");
            }
            if (newUnits == 0d) {
                newAvgCost = 0d;
            }
        }

        position.setUnits(round4(newUnits));
        position.setAvgCost(newAvgCost == 0d ? 0d : round4(newAvgCost));
        position.setAmount(newUnits <= 0d ? 0d : round2(newUnits * position.getAvgCost()));
    }

    private String normalizeAction(String action) {
        String normalized = action == null ? "" : action.trim().toUpperCase(Locale.US);
        if (!"BUY".equals(normalized) && !"SELL".equals(normalized) && !"CLOSE".equals(normalized)) {
            throw new IllegalArgumentException("Unsupported action");
        }
        return normalized;
    }

    private Double resolveTradeUnits(String action, Double currentUnits, Double requestedUnits) {
        if ("CLOSE".equals(action)) {
            if (currentUnits == null || currentUnits <= 0d) {
                throw new IllegalArgumentException("Position has no units to close");
            }
            return floor4(currentUnits);
        }
        return requirePositive(requestedUnits, "units must be positive");
    }

    private Double requirePositive(Double value, String message) {
        if (value == null || value <= 0d) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }

    private PositionTradeResponse toResponse(PositionTradeEntity entity) {
        PositionTradeResponse response = new PositionTradeResponse();
        response.setId(entity.getId());
        response.setPositionId(entity.getPositionId());
        response.setAction(entity.getAction());
        response.setAssetType(entity.getAssetType());
        response.setMarket(entity.getMarket());
        response.setCode(entity.getCode());
        response.setName(entity.getName());
        response.setCurrency(entity.getCurrency());
        response.setUnits(entity.getUnits());
        response.setPrice(entity.getPrice());
        response.setAmount(entity.getAmount());
        response.setTradeDate(entity.getTradeDate());
        response.setEffectiveDate(entity.getEffectiveDate());
        response.setStatus(entity.getStatus());
        response.setNotes(entity.getNotes());
        response.setCreatedAt(entity.getCreatedAt());
        response.setUpdatedAt(entity.getUpdatedAt());
        return response;
    }

    private String trimToNull(String value) {
        String text = value == null ? "" : value.trim();
        return text.isEmpty() ? null : text;
    }

    private double valueOrZero(Double value) {
        return value == null ? 0d : value.doubleValue();
    }

    private double round2(double value) {
        return Math.round(value * 100.0d) / 100.0d;
    }

    private double round4(double value) {
        return Math.round(value * 10000.0d) / 10000.0d;
    }

    private double floor4(double value) {
        if (value <= 0d) {
            return 0d;
        }
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.DOWN).doubleValue();
    }
}
