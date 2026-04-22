package com.fundadvisor.position.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class PortfolioDailyPnlResponse {
    private LocalDate accurateFrom;
    private LocalDate accurateTo;
    private String rangeNote;
    private List<DailyPnlPoint> series = new ArrayList<DailyPnlPoint>();
    private List<DailyPnlRow> rows = new ArrayList<DailyPnlRow>();

    public LocalDate getAccurateFrom() {
        return accurateFrom;
    }

    public void setAccurateFrom(LocalDate accurateFrom) {
        this.accurateFrom = accurateFrom;
    }

    public LocalDate getAccurateTo() {
        return accurateTo;
    }

    public void setAccurateTo(LocalDate accurateTo) {
        this.accurateTo = accurateTo;
    }

    public String getRangeNote() {
        return rangeNote;
    }

    public void setRangeNote(String rangeNote) {
        this.rangeNote = rangeNote;
    }

    public List<DailyPnlPoint> getSeries() {
        return series;
    }

    public void setSeries(List<DailyPnlPoint> series) {
        this.series = series;
    }

    public List<DailyPnlRow> getRows() {
        return rows;
    }

    public void setRows(List<DailyPnlRow> rows) {
        this.rows = rows;
    }
}
