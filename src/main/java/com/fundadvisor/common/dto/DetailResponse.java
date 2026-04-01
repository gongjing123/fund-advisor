package com.fundadvisor.common.dto;

public class DetailResponse {
    private String detail;

    public DetailResponse() {
    }

    public DetailResponse(String detail) {
        this.detail = detail;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }
}
