package com.fundadvisor.advice.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("advice_tasks")
public class AdviceTaskEntity {
    @TableId(value = "task_id", type = IdType.INPUT)
    private String taskId;

    @TableField("user_id")
    private Long userId;

    private String status;

    private String progress;

    private String stage;

    @TableField("latest_text")
    private String latestText;

    @TableField("stream_seq")
    private Long streamSeq;

    @TableField("stream_done")
    private Boolean streamDone;

    @TableField("stream_truncated")
    private Boolean streamTruncated;

    @TableField("result_json")
    private String resultJson;

    @TableField("error_message")
    private String errorMessage;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    public String getTaskId() { return taskId; }
    public void setTaskId(String taskId) { this.taskId = taskId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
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
    public String getResultJson() { return resultJson; }
    public void setResultJson(String resultJson) { this.resultJson = resultJson; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
