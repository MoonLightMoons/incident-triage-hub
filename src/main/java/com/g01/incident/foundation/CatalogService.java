package com.g01.incident.foundation;

import com.g01.incident.common.PageResponse;
import com.g01.incident.common.enums.SeverityCode;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.foundation.Models.*;
import com.g01.incident.security.UserContext;
import com.g01.incident.service.assessment.PreviewAssessmentCache;
import java.util.EnumMap;
import java.util.List;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static com.g01.incident.common.ErrorCode.*;
import static com.g01.incident.common.enums.UserRole.ADMIN;

@Service
public class CatalogService {
    private static final String VIEW = """
            SELECT id,asset_code,asset_name,category,criticality,owner_name,sla_response_min,status FROM biz_asset
            """;
    private static final DataClassRowMapper<Asset> ASSETS = new DataClassRowMapper<>(Asset.class);
    private final JdbcTemplate db;
    private final AdminAudit audit;
    private final PreviewAssessmentCache previewCache;

    public CatalogService(JdbcTemplate db, AdminAudit audit, PreviewAssessmentCache previewCache) {
        this.db = db;
        this.audit = audit;
        this.previewCache = previewCache;
    }

    @Transactional(readOnly=true)
    public PageResponse<Asset> list(String keyword, String category, Integer status, int page, int size) {
        if (UserContext.currentRole() != ADMIN) status = 1;
        String search = keyword == null ? "" : keyword;
        if ("".equals(category)) category = null;
        String where = """
                WHERE (LOCATE(?,asset_code)>0 OR LOCATE(?,asset_name)>0)
                  AND category=COALESCE(?,category) AND status=COALESCE(?,status)
                """;
        long total = db.queryForObject("SELECT COUNT(*) FROM biz_asset " + where,
                Long.class, search, search, category, status);
        var items = db.query(VIEW + where + " ORDER BY id DESC LIMIT ? OFFSET ?", ASSETS,
                search, search, category, status, size, (page - 1L) * size);
        return PageResponse.of(items, page, size, total);
    }

    public Asset asset(long id, boolean lock) {
        return db.query(VIEW + "WHERE id=?" + (lock ? " FOR UPDATE" : ""), ASSETS, id).stream()
                .filter(a -> a.status() == 1 || UserContext.currentRole() == ADMIN)
                .findFirst().orElseThrow(() -> new BusinessException(RESOURCE_NOT_FOUND));
    }

    @Transactional
    public Asset create(NewAsset input) {
        db.update("""
                INSERT INTO biz_asset(asset_code,asset_name,category,criticality,owner_name,
                    sla_response_min,status,created_at,updated_at)
                VALUES (?,?,?,?,?,?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, input.assetCode(), input.assetName(), input.category(), input.criticality(),
                input.ownerName(), input.slaResponseMin(), input.status());
        Asset created = db.queryForObject(VIEW + "WHERE asset_code=?", ASSETS, input.assetCode());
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
            db.update("""
                    UPDATE biz_asset SET asset_name=?,category=?,criticality=?,owner_name=?,sla_response_min=?,
                    status=?,updated_at=UTC_TIMESTAMP(6) WHERE id=?
                    """, next.assetName(), next.category(), next.criticality(), next.ownerName(),
                    next.slaResponseMin(), next.status(), id);
            audit.asset(old, next);
            clearPreviewAfterCommit();
        }
        return next;
    }

    public List<Rule> rules(boolean lock) {
        return db.query("""
                SELECT id,severity_code,severity_name,score_min,score_max,sla_resolve_hours,ai_prompt_hint
                FROM biz_severity_rule ORDER BY severity_code
                """ + (lock ? " FOR UPDATE" : ""), new DataClassRowMapper<>(Rule.class));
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
            db.update("""
                    UPDATE biz_severity_rule SET severity_name=?,score_min=?,score_max=?,sla_resolve_hours=?,
                    ai_prompt_hint=?,updated_at=UTC_TIMESTAMP(6) WHERE id=?
                    """, next.severityName(), next.scoreMin(), next.scoreMax(), next.slaResolveHours(),
                    next.aiPromptHint(), next.id());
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
