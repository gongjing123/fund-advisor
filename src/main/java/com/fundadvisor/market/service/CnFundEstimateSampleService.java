package com.fundadvisor.market.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fundadvisor.market.dto.CnFundEstimateRaw;
import com.fundadvisor.market.entity.CnFundEstimateSampleEntity;
import com.fundadvisor.market.mapper.CnFundEstimateSampleMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class CnFundEstimateSampleService {
    private static final ZoneId SHANGHAI_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter ESTIMATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String DEFAULT_SOURCE = "eastmoney_fundgz";

    private final CnFundEstimateSampleMapper sampleMapper;

    public CnFundEstimateSampleService(CnFundEstimateSampleMapper sampleMapper) {
        this.sampleMapper = sampleMapper;
    }

    public List<CnFundEstimateSampleEntity> listIntradaySamples(String fundCode, LocalDate tradeDate) {
        if (tradeDate == null) {
            return new ArrayList<CnFundEstimateSampleEntity>();
        }
        return sampleMapper.selectList(new LambdaQueryWrapper<CnFundEstimateSampleEntity>()
                .eq(CnFundEstimateSampleEntity::getFundCode, fundCode)
                .eq(CnFundEstimateSampleEntity::getTradeDate, tradeDate)
                .orderByAsc(CnFundEstimateSampleEntity::getEstimateTime));
    }

    public List<CnFundEstimateSampleEntity> listLatestSamplesForTradeDate(LocalDate tradeDate) {
        if (tradeDate == null) {
            return new ArrayList<CnFundEstimateSampleEntity>();
        }
        List<CnFundEstimateSampleEntity> ordered = sampleMapper.selectList(new LambdaQueryWrapper<CnFundEstimateSampleEntity>()
                .eq(CnFundEstimateSampleEntity::getTradeDate, tradeDate)
                .orderByDesc(CnFundEstimateSampleEntity::getEstimateTime));
        List<CnFundEstimateSampleEntity> latest = new ArrayList<CnFundEstimateSampleEntity>();
        Set<String> seen = new LinkedHashSet<String>();
        for (CnFundEstimateSampleEntity entity : ordered) {
            if (entity == null || entity.getFundCode() == null) {
                continue;
            }
            if (seen.add(entity.getFundCode())) {
                latest.add(entity);
            }
        }
        return latest;
    }

    public CnFundEstimateSampleEntity getLatestSample(String fundCode) {
        return sampleMapper.selectOne(new LambdaQueryWrapper<CnFundEstimateSampleEntity>()
                .eq(CnFundEstimateSampleEntity::getFundCode, fundCode)
                .orderByDesc(CnFundEstimateSampleEntity::getEstimateTime)
                .last("limit 1"));
    }

    public boolean saveSampleIfAbsent(String fundCode, String fundName, CnFundEstimateRaw raw) {
        CnFundEstimateSampleEntity entity = buildEntity(fundCode, fundName, raw);
        if (entity == null) {
            return false;
        }
        CnFundEstimateSampleEntity existing = sampleMapper.selectOne(new LambdaQueryWrapper<CnFundEstimateSampleEntity>()
                .eq(CnFundEstimateSampleEntity::getFundCode, entity.getFundCode())
                .eq(CnFundEstimateSampleEntity::getEstimateTime, entity.getEstimateTime())
                .last("limit 1"));
        if (existing != null) {
            return false;
        }
        sampleMapper.insert(entity);
        return true;
    }

    public int deleteBeforeTradeDate(LocalDate cutoffDate) {
        if (cutoffDate == null) {
            return 0;
        }
        return sampleMapper.delete(new LambdaQueryWrapper<CnFundEstimateSampleEntity>()
                .lt(CnFundEstimateSampleEntity::getTradeDate, cutoffDate));
    }

    public Set<String> normalizeDistinctCodes(List<String> rawCodes) {
        Set<String> values = new LinkedHashSet<String>();
        if (rawCodes == null) {
            return values;
        }
        for (String raw : rawCodes) {
            String cleaned = normalizeCode(raw);
            if (!cleaned.isEmpty()) {
                values.add(cleaned);
            }
        }
        return values;
    }

    public CnFundEstimateSampleEntity buildEntity(String fundCode, String fundName, CnFundEstimateRaw raw) {
        String code = normalizeCode(fundCode);
        if (code.isEmpty() || raw == null) {
            return null;
        }
        LocalDateTime estimateTime = parseEstimateTime(raw.getGztime());
        if (estimateTime == null) {
            return null;
        }
        LocalDate tradeDate = estimateTime.toLocalDate();
        LocalDate today = LocalDate.now(SHANGHAI_ZONE);
        if (!tradeDate.equals(today)) {
            return null;
        }
        Double estimateNav = parseDouble(raw.getGsz());
        if (estimateNav == null) {
            return null;
        }

        CnFundEstimateSampleEntity entity = new CnFundEstimateSampleEntity();
        entity.setFundCode(code);
        entity.setFundName(safeTrim(fundName).isEmpty() ? safeTrim(raw.getName()) : safeTrim(fundName));
        entity.setTradeDate(tradeDate);
        entity.setEstimateTime(estimateTime);
        entity.setEstimateNav(estimateNav);
        entity.setEstimateChangePct(parseDouble(raw.getGszzl()));
        entity.setLastNav(parseDouble(raw.getDwjz()));
        entity.setLastNavDate(parseDate(raw.getJzrq()));
        entity.setSource(DEFAULT_SOURCE);
        return entity;
    }

    public LocalDateTime parseEstimateTime(String estimateTime) {
        String cleaned = safeTrim(estimateTime);
        if (cleaned.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(cleaned, ESTIMATE_TIME_FORMATTER);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    public LocalDate parseDate(String value) {
        String cleaned = safeTrim(value);
        if (cleaned.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(cleaned);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    public int touchSampleName(String fundCode, String fundName) {
        String code = normalizeCode(fundCode);
        String name = safeTrim(fundName);
        if (code.isEmpty() || name.isEmpty()) {
            return 0;
        }
        return sampleMapper.update(null, new LambdaUpdateWrapper<CnFundEstimateSampleEntity>()
                .eq(CnFundEstimateSampleEntity::getFundCode, code)
                .isNull(CnFundEstimateSampleEntity::getFundName)
                .set(CnFundEstimateSampleEntity::getFundName, name));
    }

    private String normalizeCode(String fundCode) {
        String cleaned = safeTrim(fundCode).replaceAll("\\s+", "");
        if (!cleaned.matches("\\d{6}")) {
            return "";
        }
        return cleaned;
    }

    private Double parseDouble(String value) {
        if (value == null || value.isEmpty() || "null".equalsIgnoreCase(value) || "--".equals(value) || "nan".equalsIgnoreCase(value)) {
            return null;
        }
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }
}
