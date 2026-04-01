package com.fundadvisor.advice.dto;

import java.time.LocalDateTime;

public class AdviceTaskStatusResponse {
    private String taskId;
    private String status;
    private String progress;
    private String stage;
    private String latestText;
    private Long streamSeq;
    private Boolean streamDone;
    private Boolean streamTruncated;
    private LocalDateTime updatedAt;
    private DailyAdviceResult result;
    private String error;

    public String getTaskId() { return taskId; }
    public void setTaskId(String taskId) { this.taskId = taskId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getProgress() { return progress; }
    public void setProgress(String progress) { this.progress = progress; }
    public String getStage() { return stage; }
    public void setStage(String stage) { this.stage = stage; }
    public String getLatestText() { return latestText; }
    public void setLatestText(String latestText) { this.latestText = latestText; }
    public Long getStreamSeq() { return streamSeq; }
    public void setStreamSeq(Long streamSeq) { this.streamSeq = streamSeq; }
    public Boolean getStreamDone() { return streamDone; }
    public void setStreamDone(Boolean streamDone) { this.streamDone = streamDone; }
    public Boolean getStreamTruncated() { return streamTruncated; }
    public void setStreamTruncated(Boolean streamTruncated) { this.streamTruncated = streamTruncated; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public DailyAdviceResult getResult() { return result; }
    public void setResult(DailyAdviceResult result) { this.result = result; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
}
