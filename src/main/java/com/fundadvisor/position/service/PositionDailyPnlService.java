package com.fundadvisor.position.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fundadvisor.market.dto.DailyValuePoint;
import com.fundadvisor.market.service.CnMarketService;
import com.fundadvisor.market.service.UsMarketService;
import com.fundadvisor.position.dto.DailyPnlPoint;
import com.fundadvisor.position.dto.DailyPnlRow;
import com.fundadvisor.position.dto.PortfolioDailyPnlResponse;
import com.fundadvisor.position.dto.PositionDailyPnlResponse;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.entity.PositionTradeEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.position.mapper.PositionTradeMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PositionDailyPnlService {
    private static final double UNIT_EPS = 0.000001d;
    private static final double COST_EPS = 0.05d;

    private final PositionMapper positionMapper;
    private final PositionTradeMapper positionTradeMapper;
    private final CnMarketService cnMarketService;
    private final UsMarketService usMarketService;

    private static final class ReverseState {
        private final double units;
        private final double avgCost;

        private ReverseState(double units, double avgCost) {
            this.units = units;
            this.avgCost = avgCost;
        }
    }

    private static final class ReconstructionBoundary {
        private final LocalDate startDate;
        private final double unitsAtStart;
        private final int replayTradeIndex;
        private final boolean earlierRangeHidden;

        private ReconstructionBoundary(LocalDate startDate,
                                       double unitsAtStart,
                                       int replayTradeIndex,
                                       boolean earlierRangeHidden) {
            this.startDate = startDate;
            this.unitsAtStart = unitsAtStart;
            this.replayTradeIndex = replayTradeIndex;
            this.earlierRangeHidden = earlierRangeHidden;
        }
    }

    public PositionDailyPnlService(PositionMapper positionMapper,
                                   PositionTradeMapper positionTradeMapper,
                                   CnMarketService cnMarketService,
                                   UsMarketService usMarketService) {
        this.positionMapper = positionMapper;
        this.positionTradeMapper = positionTradeMapper;
        this.cnMarketService = cnMarketService;
        this.usMarketService = usMarketService;
    }

    public PositionDailyPnlResponse getPositionDailyPnl(UserEntity user, Long positionId) {
        if (user == null || user.getId() == null) {
            throw new IllegalArgumentException("user is required");
        }

        PositionEntity position = positionMapper.selectOne(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getId, positionId)
                .eq(PositionEntity::getUserId, user.getId())
                .last("limit 1"));
        if (position == null) {
            throw new IllegalArgumentException("Position not found");
        }

        PositionDailyPnlResponse response = basePositionResponse(position);
        List<DailyValuePoint> priceSeries = sortDailyValueSeries(loadDailyValueSeries(position));
        if (priceSeries.isEmpty()) {
            response.setSeries(Collections.<DailyPnlPoint>emptyList());
            response.setRows(Collections.<DailyPnlRow>emptyList());
            response.setRangeNote("暂未获取到该标的的历史净值/价格序列，无法重建日度收益明细。");
            return response;
        }

        List<PositionTradeEntity> trades = positionTradeMapper.selectList(new LambdaQueryWrapper<PositionTradeEntity>()
                .eq(PositionTradeEntity::getUserId, user.getId())
                .eq(PositionTradeEntity::getPositionId, positionId)
                .eq(PositionTradeEntity::getStatus, "EFFECTIVE")
                .orderByAsc(PositionTradeEntity::getEffectiveDate)
                .orderByAsc(PositionTradeEntity::getId));
        if (trades == null || trades.isEmpty()) {
            response.setSeries(Collections.<DailyPnlPoint>emptyList());
            response.setRows(Collections.<DailyPnlRow>emptyList());
            response.setRangeNote("暂未找到已生效的交易记录，无法按历史交易精确重建日度收益明细。");
            return response;
        }

        ReconstructionBoundary boundary = resolveBoundary(position, trades);
        if (boundary == null || boundary.startDate == null) {
            response.setSeries(Collections.<DailyPnlPoint>emptyList());
            response.setRows(Collections.<DailyPnlRow>emptyList());
            response.setRangeNote("根据当前持仓与交易记录，暂未找到可精确重建的日度收益区间。");
            return response;
        }

        List<DailyPnlPoint> series = new ArrayList<DailyPnlPoint>();
        List<DailyPnlRow> rows = new ArrayList<DailyPnlRow>();
        double units = boundary.unitsAtStart;
        int tradeIndex = boundary.replayTradeIndex;
        Double prevPrice = null;
        LocalDate accurateFrom = null;
        LocalDate accurateTo = null;

        for (DailyValuePoint point : priceSeries) {
            if (point == null || point.getDate() == null || point.getValue() == null) {
                continue;
            }
            LocalDate date = point.getDate();
            double price = point.getValue();

            if (!date.isBefore(boundary.startDate)) {
                while (tradeIndex < trades.size()) {
                    PositionTradeEntity trade = trades.get(tradeIndex);
                    LocalDate effectiveDate = trade == null ? null : trade.getEffectiveDate();
                    if (effectiveDate == null || effectiveDate.isAfter(date)) {
                        break;
                    }
                    units = applyTradeToUnits(units, trade);
                    tradeIndex++;
                }
                if (prevPrice != null) {
                    double currentValue = units * price;
                    double previousValue = units * prevPrice;
                    double dailyPnl = round2(currentValue - previousValue);

                    DailyPnlPoint seriesPoint = new DailyPnlPoint();
                    seriesPoint.setDate(date);
                    seriesPoint.setValue(dailyPnl);
                    series.add(seriesPoint);

                    DailyPnlRow row = new DailyPnlRow();
                    row.setDate(date);
                    row.setDailyPnl(dailyPnl);
                    row.setUnits(round4(units));
                    row.setCurrentValue(round2(currentValue));
                    row.setPreviousValue(round2(previousValue));
                    rows.add(row);

                    if (accurateFrom == null) {
                        accurateFrom = date;
                    }
                    accurateTo = date;
                }
            }
            prevPrice = price;
        }

        sortRowsDesc(rows);
        response.setSeries(series);
        response.setRows(rows);
        response.setAccurateFrom(accurateFrom);
        response.setAccurateTo(accurateTo);
        response.setRangeNote(buildPositionRangeNote(boundary, accurateFrom));

        if (accurateFrom == null || accurateTo == null) {
            response.setSeries(Collections.<DailyPnlPoint>emptyList());
            response.setRows(Collections.<DailyPnlRow>emptyList());
            response.setRangeNote("根据当前持仓、交易记录与历史净值/价格序列，暂未找到可精确重建的日度收益区间。");
        }
        return response;
    }

    public PortfolioDailyPnlResponse getPortfolioDailyPnl(UserEntity user) {
        if (user == null || user.getId() == null) {
            throw new IllegalArgumentException("user is required");
        }

        List<PositionEntity> positions = positionMapper.selectList(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getUserId, user.getId()));
        List<PositionEntity> currentPositions = new ArrayList<PositionEntity>();
        if (positions != null) {
            for (PositionEntity position : positions) {
                if (position != null && valueOrZero(position.getUnits()) > UNIT_EPS) {
                    currentPositions.add(position);
                }
            }
        }

        if (currentPositions.isEmpty()) {
            PortfolioDailyPnlResponse empty = new PortfolioDailyPnlResponse();
            empty.setSeries(Collections.<DailyPnlPoint>emptyList());
            empty.setRows(Collections.<DailyPnlRow>emptyList());
            empty.setRangeNote("当前没有持仓，暂无组合收益明细。");
            return empty;
        }

        List<PositionDailyPnlResponse> items = new ArrayList<PositionDailyPnlResponse>();
        LocalDate accurateFrom = null;
        LocalDate accurateTo = null;
        boolean hasExcludedPositions = false;
        for (PositionEntity position : currentPositions) {
            PositionDailyPnlResponse item = getPositionDailyPnl(user, position.getId());
            if (item.getAccurateFrom() == null || item.getAccurateTo() == null
                    || item.getSeries() == null || item.getSeries().isEmpty()) {
                hasExcludedPositions = true;
                continue;
            }
            items.add(item);
            if (accurateFrom == null || item.getAccurateFrom().isAfter(accurateFrom)) {
                accurateFrom = item.getAccurateFrom();
            }
            if (accurateTo == null || item.getAccurateTo().isBefore(accurateTo)) {
                accurateTo = item.getAccurateTo();
            }
        }

        if (items.isEmpty() || accurateFrom == null || accurateTo == null || accurateFrom.isAfter(accurateTo)) {
            PortfolioDailyPnlResponse empty = new PortfolioDailyPnlResponse();
            empty.setSeries(Collections.<DailyPnlPoint>emptyList());
            empty.setRows(Collections.<DailyPnlRow>emptyList());
            if (hasExcludedPositions) {
                empty.setRangeNote("当前组合中存在暂无法精确重建日度收益区间的持仓，因此不展示组合收益明细。");
            } else {
                empty.setRangeNote("当前组合持仓的精确区间没有形成交集，暂无组合收益明细。");
            }
            return empty;
        }

        Map<LocalDate, Double> dailyPnlByDate = new LinkedHashMap<LocalDate, Double>();
        for (PositionDailyPnlResponse item : items) {
            for (DailyPnlPoint point : item.getSeries()) {
                if (point == null || point.getDate() == null || point.getValue() == null) {
                    continue;
                }
                LocalDate date = point.getDate();
                if (date.isBefore(accurateFrom) || date.isAfter(accurateTo)) {
                    continue;
                }
                dailyPnlByDate.put(date, dailyPnlByDate.getOrDefault(date, 0d) + point.getValue());
            }
        }

        List<DailyPnlPoint> series = new ArrayList<DailyPnlPoint>();
        List<DailyPnlRow> rows = new ArrayList<DailyPnlRow>();
        for (Map.Entry<LocalDate, Double> entry : dailyPnlByDate.entrySet()) {
            DailyPnlPoint point = new DailyPnlPoint();
            point.setDate(entry.getKey());
            point.setValue(round2(entry.getValue()));
            series.add(point);

            DailyPnlRow row = new DailyPnlRow();
            row.setDate(entry.getKey());
            row.setDailyPnl(round2(entry.getValue()));
            rows.add(row);
        }
        sortSeriesAsc(series);
        sortRowsDesc(rows);

        PortfolioDailyPnlResponse response = new PortfolioDailyPnlResponse();
        response.setAccurateFrom(accurateFrom);
        response.setAccurateTo(accurateTo);
        response.setSeries(series);
        response.setRows(rows);
        if (items.size() > 1) {
            response.setRangeNote("组合仅展示可精确重建持仓的交集区间。");
        }
        return response;
    }

    private PositionDailyPnlResponse basePositionResponse(PositionEntity position) {
        PositionDailyPnlResponse response = new PositionDailyPnlResponse();
        response.setPositionId(position.getId());
        response.setCode(position.getCode());
        response.setName(position.getName());
        response.setAssetType(position.getAssetType());
        response.setMarket(position.getMarket());
        response.setCurrency(position.getCurrency());
        return response;
    }

    private ReconstructionBoundary resolveBoundary(PositionEntity position, List<PositionTradeEntity> trades) {
        if (trades == null || trades.isEmpty()) {
            return null;
        }
        ReverseState state = new ReverseState(round4(valueOrZero(position.getUnits())), round4(valueOrZero(position.getAvgCost())));
        for (int i = trades.size() - 1; i >= 0; i--) {
            PositionTradeEntity trade = trades.get(i);
            ReverseState afterState = state;
            ReverseState beforeState = undoTrade(state, trade);
            if (beforeState == null) {
                LocalDate boundaryDate = trade == null ? null : trade.getEffectiveDate();
                return boundaryDate == null
                        ? null
                        : new ReconstructionBoundary(boundaryDate, afterState.units, i + 1, true);
            }
            state = beforeState;
        }
        LocalDate firstTradeDate = trades.get(0).getEffectiveDate();
        return firstTradeDate == null ? null : new ReconstructionBoundary(firstTradeDate, state.units, 0, state.units > UNIT_EPS);
    }

    private ReverseState undoTrade(ReverseState state, PositionTradeEntity trade) {
        if (state == null || trade == null) {
            return null;
        }
        String action = normalizeAction(trade.getAction());
        double tradeUnits = valueOrZero(trade.getUnits());
        if (tradeUnits <= UNIT_EPS) {
            return null;
        }
        if ("BUY".equals(action)) {
            double beforeUnits = state.units - tradeUnits;
            if (beforeUnits < -UNIT_EPS) {
                return null;
            }
            if (Math.abs(beforeUnits) <= UNIT_EPS) {
                beforeUnits = 0d;
            }
            double tradeAmount = resolveTradeAmount(trade);
            double costAfter = state.units * state.avgCost;
            double costBefore = costAfter - tradeAmount;
            if (costBefore < -COST_EPS) {
                return null;
            }
            if (Math.abs(costBefore) <= COST_EPS) {
                costBefore = 0d;
            }
            if (beforeUnits <= UNIT_EPS) {
                return new ReverseState(0d, 0d);
            }
            double beforeAvgCost = costBefore / beforeUnits;
            if (beforeAvgCost < -UNIT_EPS) {
                return null;
            }
            return new ReverseState(round4(beforeUnits), round4(beforeAvgCost));
        }
        if (state.units <= UNIT_EPS) {
            return null;
        }
        double beforeUnits = state.units + tradeUnits;
        return new ReverseState(round4(beforeUnits), round4(state.avgCost));
    }

    private double applyTradeToUnits(double currentUnits, PositionTradeEntity trade) {
        String action = normalizeAction(trade == null ? null : trade.getAction());
        double tradeUnits = valueOrZero(trade == null ? null : trade.getUnits());
        if ("BUY".equals(action)) {
            return round4(currentUnits + tradeUnits);
        }
        double nextUnits = currentUnits - tradeUnits;
        if (nextUnits < 0d && Math.abs(nextUnits) <= UNIT_EPS) {
            nextUnits = 0d;
        }
        if (nextUnits < -UNIT_EPS) {
            throw new IllegalArgumentException("Trade history cannot be replayed accurately");
        }
        return round4(nextUnits < 0d ? 0d : nextUnits);
    }

    private int firstTradeIndexAfterDate(List<PositionTradeEntity> trades, LocalDate date) {
        if (trades == null || date == null) {
            return 0;
        }
        for (int i = 0; i < trades.size(); i++) {
            PositionTradeEntity trade = trades.get(i);
            LocalDate effectiveDate = trade == null ? null : trade.getEffectiveDate();
            if (effectiveDate != null && effectiveDate.isAfter(date)) {
                return i;
            }
        }
        return trades.size();
    }

    private List<DailyValuePoint> loadDailyValueSeries(PositionEntity position) {
        String assetType = safeTrim(position == null ? null : position.getAssetType()).toLowerCase();
        String market = safeTrim(position == null ? null : position.getMarket()).toUpperCase();
        String code = safeTrim(position == null ? null : position.getCode());
        if (assetType.isEmpty() || market.isEmpty() || code.isEmpty()) {
            return Collections.<DailyValuePoint>emptyList();
        }
        if ("CN".equals(market) && "cn_fund".equals(assetType)) {
            return cnMarketService.getCnFundDailyValueSeries(code);
        }
        if ("CN".equals(market) && "cn_etf".equals(assetType)) {
            return cnMarketService.getCnEtfDailyValueSeries(code);
        }
        if ("US".equals(market) && "us_etf".equals(assetType)) {
            return usMarketService.getUsEtfDailyValueSeries(code);
        }
        return Collections.<DailyValuePoint>emptyList();
    }

    private List<DailyValuePoint> sortDailyValueSeries(List<DailyValuePoint> raw) {
        if (raw == null || raw.isEmpty()) {
            return Collections.<DailyValuePoint>emptyList();
        }
        Map<LocalDate, Double> valuesByDate = new LinkedHashMap<LocalDate, Double>();
        for (DailyValuePoint point : raw) {
            if (point == null || point.getDate() == null || point.getValue() == null) {
                continue;
            }
            valuesByDate.put(point.getDate(), point.getValue());
        }
        List<DailyValuePoint> points = new ArrayList<DailyValuePoint>();
        for (Map.Entry<LocalDate, Double> entry : valuesByDate.entrySet()) {
            points.add(new DailyValuePoint(entry.getKey(), entry.getValue()));
        }
        Collections.sort(points, new Comparator<DailyValuePoint>() {
            @Override
            public int compare(DailyValuePoint a, DailyValuePoint b) {
                if (a == null || a.getDate() == null) return -1;
                if (b == null || b.getDate() == null) return 1;
                return a.getDate().compareTo(b.getDate());
            }
        });
        return points;
    }

    private void sortSeriesAsc(List<DailyPnlPoint> series) {
        Collections.sort(series, new Comparator<DailyPnlPoint>() {
            @Override
            public int compare(DailyPnlPoint a, DailyPnlPoint b) {
                if (a == null || a.getDate() == null) return -1;
                if (b == null || b.getDate() == null) return 1;
                return a.getDate().compareTo(b.getDate());
            }
        });
    }

    private void sortRowsDesc(List<DailyPnlRow> rows) {
        Collections.sort(rows, new Comparator<DailyPnlRow>() {
            @Override
            public int compare(DailyPnlRow a, DailyPnlRow b) {
                if (a == null || a.getDate() == null) return 1;
                if (b == null || b.getDate() == null) return -1;
                return b.getDate().compareTo(a.getDate());
            }
        });
    }

    private String buildPositionRangeNote(ReconstructionBoundary boundary, LocalDate accurateFrom) {
        if (boundary == null || accurateFrom == null) {
            return null;
        }
        if (boundary.earlierRangeHidden) {
            return "仅展示自" + accurateFrom + "起可由当前持仓与交易记录精确重建的区间，更早日期因存在清仓归零、手工调整或缺少可逆状态未展示。";
        }
        if (accurateFrom.isAfter(boundary.startDate)) {
            return "受历史净值/价格序列范围限制，仅展示自" + accurateFrom + "起的日度收益明细。";
        }
        return null;
    }

    private double resolveTradeAmount(PositionTradeEntity trade) {
        double amount = valueOrZero(trade == null ? null : trade.getAmount());
        if (amount > 0d) {
            return amount;
        }
        return round2(valueOrZero(trade == null ? null : trade.getUnits()) * valueOrZero(trade == null ? null : trade.getPrice()));
    }

    private String normalizeAction(String action) {
        return safeTrim(action).toUpperCase();
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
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
}
