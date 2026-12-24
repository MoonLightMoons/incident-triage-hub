package com.g01.incident.controller;

import com.g01.incident.common.PageResponse;
import com.g01.incident.common.Result;
import com.g01.incident.common.util.Texts;
import com.g01.incident.dto.AssetChange;
import com.g01.incident.dto.NewAsset;
import com.g01.incident.security.RequireRole;
import com.g01.incident.service.CatalogService;
import com.g01.incident.vo.Asset;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static com.g01.incident.common.enums.UserRole.ADMIN;

/** 资产主数据接口（契约 #09-#12）：条件分页、详情、新建、修改。 */
@RestController
@RequestMapping("/api")
@Validated
public class AssetController {
    private final CatalogService catalog;

    public AssetController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/assets")
    public Result<PageResponse<Asset>> assets(@RequestParam(required=false) String keyword,
            @RequestParam(required=false) String category, @RequestParam(required=false) @Min(0) @Max(1) Integer status,
            @RequestParam(defaultValue="1") @Positive int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return Result.ok(catalog.list(Texts.trim(keyword), Texts.trim(category), status, page, size));
    }

    @GetMapping("/assets/{id}")
    public Result<Asset> asset(@PathVariable @Positive long id) {
        return Result.ok(catalog.asset(id, false));
    }

    @PostMapping("/assets")
    @RequireRole(ADMIN)
    public Result<Asset> create(@Valid @RequestBody NewAsset body) {
        return Result.ok(catalog.create(body));
    }

    @PutMapping("/assets/{id}")
    @RequireRole(ADMIN)
    public Result<Asset> update(@PathVariable @Positive long id, @Valid @RequestBody AssetChange body) {
        return Result.ok(catalog.update(id, body));
    }
}
