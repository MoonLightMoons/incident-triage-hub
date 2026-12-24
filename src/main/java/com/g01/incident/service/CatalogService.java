package com.g01.incident.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.g01.incident.common.PageResponse;
import com.g01.incident.common.enums.SeverityCode;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.dto.AssetChange;
import com.g01.incident.dto.Band;
import com.g01.incident.dto.NewAsset;
import com.g01.incident.dto.RuleChange;
import com.g01.incident.vo.Asset;
import com.g01.incident.vo.Rule;
import com.g01.incident.mapper.AssetMapper;
import com.g01.incident.mapper.SeverityRuleMapper;
import com.g01.incident.security.UserContext;
import com.g01.incident.service.assessment.PreviewAssessmentCache;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static com.g01.incident.common.ErrorCode.*;
import static com.g01.incident.common.enums.UserRole.ADMIN;

@Service
public class CatalogService {
    private final AssetMapper assets;
    private final SeverityRuleMapper severityRules;
    private final AdminAudit audit;
    private final PreviewAssessmentCache previewCache;

    public CatalogService(AssetMapper assets, SeverityRuleMapper severityRules,
                          AdminAudit audit, PreviewAssessmentCache previewCache) {
        this.assets = assets;
        this.severityRules = severityRules;
        this.audit = audit;
        this.previewCache = previewCache;
    }

    @Transactional(readOnly=true)
    public PageResponse<Asset> list(String keyword, String category, Integer status, int page, int size) {
        if (UserContext.currentRole() != ADMIN) status = 1;
        String search = keyword == null ? "" : keyword;
        if ("".equals(category)) category = null;
        var rows = assets.search(new Page<>(page, size), search, category, status);
        return PageResponse.of(rows.getRecords(), page, size, rows.getTotal());
    }

    public Asset asset(long id, boolean lock) {
        return Optional.ofNullable(assets.find(id, lock))
                .filter(a -> a.status() == 1 || UserContext.currentRole() == ADMIN)
                .orElseThrow(() -> new BusinessException(RESOURCE_NOT_FOUND));
    }

    @Transactional
    public Asset create(NewAsset input) {
        assets.create(input);
        Asset created = assets.findByCode(input.assetCode());
        audit.asset(null, created);
        return created;
    }

    private static <T> T choose(T value, T original) {
        return value == null ? original : value;
    }

    @Transactional
    public Asset update(long id, AssetChange input) {
        if (input.assetName() == null && input.category() == null && input.criticality() == null
                && input.ownerName() == null && input.slaResponseMin() == null && input.status() == null) throw new BusinessException(PARAM_INVALID);
        Asset old = asset(id, true);
        Asset next = new Asset(id, old.assetCode(), choose(input.assetName(), old.assetName()),
                choose(input.category(), old.category()), choose(input.criticality(), old.criticality()),
                choose(input.ownerName(), old.ownerName()), choose(input.slaResponseMin(), old.slaResponseMin()),
                choose(input.status(), old.status()));
        if (!old.equals(next)) {
            assets.change(next);
            audit.asset(old, next);
            clearPreviewAfterCommit();
        }
        return next;
    }

    public List<Rule> rules(boolean lock) {
        return severityRules.ordered(lock);
    }

    static EnumMap<SeverityCode,Band> validateBands(List<Band> bands) {
        var map = new EnumMap<SeverityCode,Band>(SeverityCode.class);
        if (bands == null) return map;
        for (Band band : bands) {
            if (map.put(band.severityCode(), band) != null) throw new BusinessException(PARAM_INVALID);
        }
        int upper = 100;
        for (SeverityCode code : SeverityCode.values()) {
            Band band = map.get(code);
            if (band == null || band.scoreMax() != upper || band.scoreMin() > upper) {
                throw new BusinessException(PARAM_INVALID);
            }
            upper = band.scoreMin() - 1;
        }
        if (upper != -1) throw new BusinessException(PARAM_INVALID);
        return map;
    }

    @Transactional
    public List<Rule> updateRules(long id, RuleChange input) {
        if (input.severityName() == null && input.slaResolveHours() == null
                && input.aiPromptHint() == null && input.scoreBands() == null) throw new BusinessException(PARAM_INVALID);
        List<Rule> current = rules(true);
        if (current.stream().noneMatch(rule -> rule.id() == id)) throw new BusinessException(RESOURCE_NOT_FOUND);
        if (current.size() != 4) throw new BusinessException(SYSTEM_ERROR);
        var bands = validateBands(input.scoreBands());
        for (Rule old : current) {
            Band band = bands.get(old.severityCode());
            boolean selected = old.id() == id;
            Rule next = new Rule(old.id(), old.severityCode(),
                    selected ? choose(input.severityName(), old.severityName()) : old.severityName(),
                    band == null ? old.scoreMin() : band.scoreMin(),
                    band == null ? old.scoreMax() : band.scoreMax(),
                    selected ? choose(input.slaResolveHours(), old.slaResolveHours()) : old.slaResolveHours(),
                    selected ? choose(input.aiPromptHint(), old.aiPromptHint()) : old.aiPromptHint());
            if (old.equals(next)) continue;
            severityRules.change(next);
            audit.rule(old, next);
        }
        clearPreviewAfterCommit();
        return rules(false);
    }

    private void clearPreviewAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    previewCache.clear();
                }
            });
        } else {
            previewCache.clear();
        }
    }
}
