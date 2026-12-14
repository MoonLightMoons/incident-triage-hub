package com.g01.incident.model.dto;

import java.time.OffsetDateTime;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * 工单列表检索条件（契约 #16）。由 {@code @ModelAttribute} 从查询参数绑定。
 *
 * <p>约束（服务层统一校验）：
 * <ul>
 *   <li>{@code page} 从 1 开始；{@code size} 取 1–100，默认 20；</li>
 *   <li>{@code createdFrom} 与 {@code createdTo} 必须同时提供或同时省略，且左闭右开；</li>
 *   <li>可见范围由 SQL 层先行注入，再叠加这里的过滤条件与分页。</li>
 * </ul>
 */
public class IncidentListQuery {

    private long page = 1L;
    private long size = 20L;
    private String incidentNo;
    private String title;
    private String status;
    private String finalSeverity;
    private Long assetId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime createdFrom;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime createdTo;

    public long getPage() {
        return page;
    }

    public void setPage(long page) {
        this.page = page;
    }

    public long getSize() {
        return size;
    }

    public void setSize(long size) {
        this.size = size;
    }

    public String getIncidentNo() {
        return incidentNo;
    }

    public void setIncidentNo(String incidentNo) {
        this.incidentNo = incidentNo;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getFinalSeverity() {
        return finalSeverity;
    }

    public void setFinalSeverity(String finalSeverity) {
        this.finalSeverity = finalSeverity;
    }

    public Long getAssetId() {
        return assetId;
    }

    public void setAssetId(Long assetId) {
        this.assetId = assetId;
    }

    public OffsetDateTime getCreatedFrom() {
        return createdFrom;
    }

    public void setCreatedFrom(OffsetDateTime createdFrom) {
        this.createdFrom = createdFrom;
    }

    public OffsetDateTime getCreatedTo() {
        return createdTo;
    }

    public void setCreatedTo(OffsetDateTime createdTo) {
        this.createdTo = createdTo;
    }
}
