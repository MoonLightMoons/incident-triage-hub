package com.g01.incident.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.g01.incident.foundation.Models.Asset;
import com.g01.incident.foundation.Models.NewAsset;
import org.apache.ibatis.annotations.Param;

public interface AssetMapper {
    IPage<Asset> search(IPage<Asset> page, @Param("keyword") String keyword,
                        @Param("category") String category, @Param("status") Integer status);
    Asset find(@Param("id") long id, @Param("lock") boolean lock);
    Asset findByCode(@Param("code") String code);
    void create(NewAsset asset);
    void change(Asset asset);
}
