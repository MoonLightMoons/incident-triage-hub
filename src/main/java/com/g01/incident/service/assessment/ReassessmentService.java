package com.g01.incident.service.assessment;

import com.g01.incident.common.ErrorCode;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.mapper.IncidentMapper;
import com.g01.incident.model.entity.Incident;
import com.g01.incident.model.vo.AssessmentVO;
import com.g01.incident.security.UserContext;
import com.g01.incident.service.IncidentAccessGuard;
import com.g01.incident.service.port.AssessmentPort;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ReassessmentService {
    private static final Set<String> ACTIVE = Set.of("PENDING_TRIAGE","TRIAGED","IN_PROGRESS","PENDING_VERIFY");
    private final IncidentMapper incidents;
    private final IncidentAccessGuard guard;
    private final AssessmentPort assessments;
    private final TransactionTemplate writes;
    private final JdbcTemplate db;
    private final Clock clock;

    public ReassessmentService(IncidentMapper incidents, IncidentAccessGuard guard, AssessmentPort assessments,
                               TransactionTemplate writes, JdbcTemplate db, Clock clock) {
        this.incidents = incidents;
        this.guard = guard;
        this.assessments = assessments;
        this.writes = writes;
        this.db = db;
        this.clock = clock;
    }

    public AssessmentVO reassess(long id) {
        var user = UserContext.require();
        Incident before = incidents.selectById(id);
        check(before, user);
        var outcome = assessments.reassess(before.getAssetId(), before.getTitle(), before.getDescription());
        return writes.execute(tx -> {
            // 模型等待期间可能发生改密、停用或角色变化。锁定当前账号直到评估写入完成。
            var roles = db.queryForList("""
                    SELECT role FROM sys_user WHERE id=? AND status=1 AND token_version=? FOR SHARE
                    """, String.class, user.userId(), user.tokenVersion());
            if (roles.isEmpty()) throw new BusinessException(ErrorCode.AUTH_FAILED);
            if (!roles.getFirst().equals(user.role().name())) throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);
            Incident current = incidents.selectForUpdate(id);
            check(current, user);
            if (!before.getVersion().equals(current.getVersion()) || !before.getStatus().equals(current.getStatus())
                    || !Objects.equals(before.getAssigneeId(), current.getAssigneeId())) {
                throw new BusinessException(ErrorCode.VERSION_CONFLICT);
            }
            return assessments.record(id, outcome, LocalDateTime.now(clock));
        });
    }

    private void check(Incident item, UserContext.LoginUser user) {
        if (item == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        if (user.role() == UserRole.REPORTER) throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);
        guard.assertViewable(item, user.role(), user.userId());
        if (!ACTIVE.contains(item.getStatus())) throw new BusinessException(ErrorCode.STATUS_CONFLICT);
    }
}
