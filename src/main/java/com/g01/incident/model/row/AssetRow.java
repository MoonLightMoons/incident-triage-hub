package com.g01.incident.model.row;

/**
 * 资产只读行（成员 A 负责的表，成员 B 只读引用）。
 *
 * <p>上报时需要两件事：确认资产仍处于启用状态（并在事务内加共享锁，防止并发停用），
 * 以及取 {@code criticality} 交给评估端口计算基础分。
 */
public class AssetRow {

    private Long id;
    private String assetCode;
    private String assetName;
    private String category;
    private Integer criticality;
    private Integer slaResponseMin;
    private Integer status;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getAssetCode() {
        return assetCode;
    }

    public void setAssetCode(String assetCode) {
        this.assetCode = assetCode;
    }

    public String getAssetName() {
        return assetName;
    }

    public void setAssetName(String assetName) {
        this.assetName = assetName;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public Integer getCriticality() {
        return criticality;
    }

    public void setCriticality(Integer criticality) {
        this.criticality = criticality;
    }

    public Integer getSlaResponseMin() {
        return slaResponseMin;
    }

    public void setSlaResponseMin(Integer slaResponseMin) {
        this.slaResponseMin = slaResponseMin;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }
}
